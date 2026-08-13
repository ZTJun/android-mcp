package io.androidmcp.core.shizuku

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

class ShizukuManager(private val context: Context) {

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

    private fun refreshState() {
        _binderAlive.value = Shizuku.pingBinder()
        _permissionGranted.value =
            if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }

    fun pingBinder(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isPermissionGranted(): Boolean = _permissionGranted.value

    fun requestPermission() {
        if (Shizuku.isPreV11()) return
        if (_permissionGranted.value) return
        Shizuku.requestPermission(REQUEST_CODE)
    }

    /**
     * 以 shell (uid 2000) 身份执行命令，返回输出。
     * 进程在 timeoutMs 内未退出则销毁并抛异常。
     */
    fun runShell(command: String, timeoutMs: Long = 30_000): ShellResult {
        if (!pingBinder()) throw IllegalStateException("Shizuku 未运行，请在 Shizuku 中启动服务")
        if (!isPermissionGranted()) throw IllegalStateException("Shizuku 权限未授予")
        val process = Shizuku.newProcess(
            arrayOf("sh", "-c", command),
            null,
            null,
        )
        val outFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.inputStream.bufferedReader().use { it.readText() }
        }
        val errFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.errorStream.bufferedReader().use { it.readText() }
        }
        val finished = try {
            java.util.concurrent.CompletableFuture.supplyAsync {
                process.waitFor()
                true
            }.get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            false
        }
        if (!finished) {
            process.destroy()
            throw IllegalStateException("命令执行超时: $command")
        }
        return ShellResult(
            output = outFuture.get(5, java.util.concurrent.TimeUnit.SECONDS),
            error = errFuture.get(5, java.util.concurrent.TimeUnit.SECONDS),
            exitCode = process.exitValue(),
        )
    }

    fun runShellBytes(command: String, timeoutMs: Long = 30_000): ByteArray {
        if (!pingBinder()) throw IllegalStateException("Shizuku 未运行，请在 Shizuku 中启动服务")
        if (!isPermissionGranted()) throw IllegalStateException("Shizuku 权限未授予")
        val process = Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
        val bytesFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.inputStream.use { it.readBytes() }
        }
        val finished = try {
            java.util.concurrent.CompletableFuture.supplyAsync {
                process.waitFor()
                true
            }.get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            false
        }
        if (!finished) {
            process.destroy()
            throw IllegalStateException("命令执行超时: $command")
        }
        return bytesFuture.get(5, java.util.concurrent.TimeUnit.SECONDS)
    }
}

data class ShellResult(
    val output: String,
    val error: String,
    val exitCode: Int,
)
