package io.androidmcp.core.shizuku

import android.content.pm.PackageManager
import android.util.Base64
import io.androidmcp.core.log.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuRemoteProcess
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class ShizukuManager {

    companion object {
        const val REQUEST_CODE = 10086
    }

    private val _binderAlive = MutableStateFlow(false)
    val binderAlive = _binderAlive.asStateFlow()

    private val _permissionGranted = MutableStateFlow(false)
    val permissionGranted = _permissionGranted.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _binderAlive.value = false
        _permissionGranted.value = false
    }
    private val requestPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        _permissionGranted.value = grantResult == PackageManager.PERMISSION_GRANTED
    }

    init {
        if (Shizuku.pingBinder()) {
            refreshState()
        }
        Shizuku.addBinderReceivedListener(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(requestPermissionListener)
    }

    /** 主动重查 binder 存活与授权状态（pingBinder + 权限重查，安全，Device Tab 周期调用） */
    fun refreshState() {
        // binder 从未收到（如 daemon 未启动的冷启动）时 pingBinder/checkSelfPermission 均会抛
        _binderAlive.value = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        _permissionGranted.value = runCatching {
            if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun pingBinder(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun requestPermission() {
        if (Shizuku.isPreV11()) return
        if (_permissionGranted.value) return
        Shizuku.requestPermission(REQUEST_CODE)
    }

    // ── 持久 shell ──────────────────────────────────────────────
    // 注意：不要改回每命令一次 Shizuku.newProcess——ShizukuRemoteProcess 会把每个
    // 进程对象放进静态 CACHE，短命进程的 binderDied 不触发，每调用永久泄漏
    // ~1 个 binder proxy + 1 个 death recipient（长跑内存增长的根因）。
    // 持久 shell 全生命周期仅一次 newProcess，串行化由 shellLock 保证。

    private val shellLock = Any()
    private var shell: ShizukuRemoteProcess? = null
    private val commandSeq = AtomicLong(0)

    /**
     * 以 shell (uid 2000) 身份执行单行命令，返回输出与退出码。
     * 超时未完成则销毁 shell 进程并抛异常。
     */
    fun runShell(command: String, timeoutMs: Long = 30_000): ShellResult {
        require('\n' !in command) { "持久 shell 仅支持单行命令" }
        val (output, exitCode) = execute(command, timeoutMs)
        return ShellResult(output = output, error = "", exitCode = exitCode)
    }

    /** 执行命令并按 base64 文本解析二进制输出（用于 screencap 等） */
    fun runShellBytes(command: String, timeoutMs: Long = 30_000): ByteArray {
        val (output, exitCode) = execute("$command | base64 | tr -d '\\n'", timeoutMs)
        if (exitCode != 0 && output.isBlank()) {
            throw IllegalStateException("命令失败($exitCode): $command")
        }
        return Base64.decode(output.trim(), Base64.NO_WRAP)
    }

    private fun execute(command: String, timeoutMs: Long): Pair<String, Int> {
        var attempt = 0
        while (true) {
            val marker = ShellMarkerProtocol.marker(
                commandSeq.incrementAndGet(),
                ThreadLocalRandom.current().nextLong(),
            )
            val script = ShellMarkerProtocol.script(command, marker)
            synchronized(shellLock) {
                try {
                    val p = ensureShell()
                    return writeAndCollect(p, script, marker, timeoutMs)
                } catch (e: Exception) {
                    destroyShell()
                    val site = e.stackTrace.firstOrNull()?.let { "${it.fileName}:${it.lineNumber}" } ?: "?"
                    AppLogger.log("WARN", "Shizuku", "shell exec failed: ${e.javaClass.simpleName}: ${e.message} @ $site")
                    if (attempt++ == 0) continue
                    throw IllegalStateException("命令执行失败（shell 已重建仍失败）: $command", e)
                }
            }
        }
    }

    /** 写入脚本并收集到 marker 为止的响应；失败时抛异常（由调用方销毁 shell） */
    private fun writeAndCollect(
        p: ShizukuRemoteProcess,
        script: String,
        marker: String,
        timeoutMs: Long,
    ): Pair<String, Int> {
        p.outputStream.write((script + "\n").toByteArray(Charsets.UTF_8))
        p.outputStream.flush()
        val out = ByteArrayOutputStream()
        val readFuture = CompletableFuture.supplyAsync { readUntilMarker(p.inputStream, marker, out) }
        val response = try {
            readFuture.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            throw IllegalStateException("命令执行超时: ${script.take(80)}")
        }
        return ShellMarkerProtocol.parse(response, marker)
            ?: throw IllegalStateException("shell 响应异常（未找到结束标记）: ${script.take(80)}")
    }

    /** 逐字节扫描 marker（ASCII 标记不会误匹配 UTF-8 多字节内容），返回含标记与退出码的完整响应 */
    private fun readUntilMarker(
        ins: InputStream,
        marker: String,
        out: ByteArrayOutputStream,
    ): String {
        val markerBytes = marker.toByteArray(Charsets.US_ASCII)
        val partial = ByteArray(markerBytes.size)
        var matchLen = 0
        val buf = ByteArray(8192)
        var inExit = false
        while (true) {
            val n = ins.read(buf)
            if (n < 0) throw IllegalStateException("shell 流已关闭（进程退出）")
            for (i in 0 until n) {
                val b = buf[i]
                if (inExit) {
                    out.write(b.toInt())
                    if (b == '\n'.code.toByte()) {
                        return out.toByteArray().toString(Charsets.UTF_8)
                    }
                    continue
                }
                if (b == markerBytes[matchLen]) {
                    partial[matchLen] = b
                    matchLen++
                    if (matchLen == markerBytes.size) {
                        out.write(partial, 0, matchLen)
                        inExit = true
                    }
                } else {
                    if (matchLen > 0) out.write(partial, 0, matchLen)
                    matchLen = 0
                    if (b == markerBytes[0]) {
                        partial[0] = b
                        matchLen = 1
                    } else {
                        out.write(b.toInt())
                    }
                }
            }
        }
    }

    private fun ensureShell(): ShizukuRemoteProcess {
        val existing = shell
        if (existing != null && runCatching { existing.alive() }.getOrDefault(false)) {
            return existing
        }
        shell = null
        val p = Shizuku.newProcess(arrayOf("sh"), null, null)
        shell = p
        drainStderr(p)
        return p
    }

    /** 后台排空 stderr，避免管道缓冲区写满阻塞 shell */
    private fun drainStderr(p: ShizukuRemoteProcess) {
        val err = p.errorStream
        Thread(
            {
                try {
                    val buf = ByteArray(1024)
                    while (err.read(buf) >= 0) {
                    }
                } catch (_: Exception) {
                }
            },
            "mcp-shell-stderr",
        ).apply {
            isDaemon = true
            start()
        }
    }

    private fun destroyShell() {
        shell?.let { p ->
            shell = null
            runCatching { p.destroy() }
        }
    }
}

data class ShellResult(
    val output: String,
    val error: String,
    val exitCode: Int,
)
