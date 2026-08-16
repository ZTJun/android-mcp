package io.androidmcp.core.shizuku

import android.content.res.Resources
import android.util.Base64
import io.androidmcp.core.model.AppNetUsage
import io.androidmcp.core.model.FileEntry
import io.androidmcp.core.model.FileRead
import io.androidmcp.core.model.NetUsage
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.TcpConnection
import io.androidmcp.core.router.DeviceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class ShizukuController(
    private val shizuku: ShizukuManager,
) : DeviceController {

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 20 * 1024 * 1024
    }

    override suspend fun snapshot(): Snapshot = withContext(Dispatchers.IO) {
        val dump = shizuku.runShell("uiautomator dump /data/local/tmp/android_mcp_ui.xml && cat /data/local/tmp/android_mcp_ui.xml")
        if (dump.exitCode != 0) {
            throw IllegalStateException("uiautomator dump 失败: ${dump.output.trim().take(500)}")
        }
        val xml = dump.output
        val root = UiautomatorParser.parse(xml)
            ?: throw IllegalStateException("uiautomator dump 输出无法解析")
        val dm = Resources.getSystem().displayMetrics
        Snapshot(
            packageName = packageFromXml(xml),
            activity = null,
            screen = ScreenInfo(dm.widthPixels, dm.heightPixels, dm.density),
            timestamp = System.currentTimeMillis(),
            root = root,
        )
    }

    private fun packageFromXml(xml: String): String? {
        val m = Regex("""package="([^"]+)"""").find(xml)
        return m?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    }

    override suspend fun tap(x: Int, y: Int): Unit = withContext(Dispatchers.IO) {
        runChecked("input tap $x $y")
    }

    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Unit = withContext(Dispatchers.IO) {
        runChecked("input swipe $x1 $y1 $x2 $y2 $durationMs")
    }

    override suspend fun longPress(x: Int, y: Int, durationMs: Long): Unit = withContext(Dispatchers.IO) {
        runChecked("input swipe $x $y $x $y $durationMs")
    }

    override suspend fun doubleTap(x: Int, y: Int): Unit = withContext(Dispatchers.IO) {
        runChecked("input tap $x $y && input tap $x $y")
    }

    override suspend fun typeText(text: String, targetElementId: Long?): Unit = withContext(Dispatchers.IO) {
        if (text.any { it.code > 127 }) {
            throw IllegalStateException("input text 仅支持 ASCII；中文请使用 a11y 通道（channel=accessibility）")
        }
        runChecked("input text '${text.replace("'", "'\\''")}'")
    }

    override suspend fun pressKey(keycode: Int): Boolean = withContext(Dispatchers.IO) {
        runChecked("input keyevent $keycode")
        true
    }

    override suspend fun screenshot(): ByteArray = withContext(Dispatchers.IO) {
        runChecked("screencap -p /data/local/tmp/android_mcp_s.png")
        shizuku.runShellBytes("cat /data/local/tmp/android_mcp_s.png")
    }

    /** 用户安装的已启用应用列表（pm list packages -3 -e） */
    override suspend fun listInstalledApps(): List<String> = withContext(Dispatchers.IO) {
        val result = shizuku.runShell("pm list packages -3 -e")
        if (result.exitCode != 0) {
            throw IllegalStateException("pm list packages 失败: ${result.error}")
        }
        result.output.lineSequence()
            .mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotBlank() } }
            .toList()
    }

    // ── 系统动作 ────────────────────────────────────────────────

    override suspend fun openApp(packageName: String): Unit = withContext(Dispatchers.IO) {
        require(packageName.matches(Regex("^[a-zA-Z0-9._]+$"))) { "非法包名: $packageName" }
        runChecked("monkey -p $packageName -c android.intent.category.LAUNCHER 1")
    }

    override suspend fun globalAction(action: String): Unit = withContext(Dispatchers.IO) {
        val cmd = when (action) {
            "notifications" -> "cmd statusbar expand-notifications"
            // AOSP Android 14 无 expand-quicksettings 子命令（实测报 usage 且 exit 0 伪装成功）：
            // 官方命令是 expand-settings（展开通知栏并展开快捷设置）。
            "quick_settings" -> "cmd statusbar expand-settings"
            else -> throw IllegalArgumentException("未知全局动作: $action")
        }
        runChecked(cmd)
    }

    override suspend fun dismissKeyboard(): Unit = withContext(Dispatchers.IO) {
        runChecked("input keyevent 111")
    }

    override suspend fun closeApp(packageName: String): Unit = withContext(Dispatchers.IO) {
        require(packageName.matches(Regex("^[a-zA-Z0-9._]+$"))) { "非法包名: $packageName" }
        runChecked("am force-stop $packageName")
    }

    // ── 文件组 ──────────────────────────────────────────────────

    override suspend fun listFiles(path: String, recursive: Boolean): List<FileEntry> = withContext(Dispatchers.IO) {
        val safe = guard(path)
        if (recursive) {
            // AOSP Android 14 的 toybox find 不支持 -printf（实测 "find: bad -printf %y"
            // 且 exit 0 伪装成功，会静默产出空列表，禁用）——退回纯 find，目录判定用
            // 第二趟 find -type d 拿目录集，条目大小未知置 0。
            val result = shizuku.runShell("find '$safe'")
            if (result.exitCode != 0) throw IllegalStateException("listFiles 失败: ${result.error}")
            val dirs = shizuku.runShell("find '$safe' -type d")
            if (dirs.exitCode != 0) throw IllegalStateException("listFiles 失败: ${dirs.error}")
            parseFindOutput(result.output, dirs.output)
        } else {
            val result = shizuku.runShell("ls -la '$safe'")
            if (result.exitCode != 0) throw IllegalStateException("listFiles 失败: ${result.error}")
            parseLs(result.output)
        }
    }

    override suspend fun readFile(path: String, maxBytes: Int): FileRead = withContext(Dispatchers.IO) {
        val safe = guard(path)
        val result = shizuku.runShell("head -c ${maxBytes + 1} '$safe'")
        if (result.exitCode != 0) throw IllegalStateException("readFile 失败: ${result.error}")
        val bytes = result.output.encodeToByteArray()
        val truncated = bytes.size > maxBytes
        val body = if (truncated) String(bytes, 0, maxBytes, Charsets.UTF_8) else result.output
        FileRead(content = body, truncated = truncated, totalBytes = bytes.size.toLong())
    }

    override suspend fun writeFile(path: String, content: String, append: Boolean): Unit = withContext(Dispatchers.IO) {
        require(content.encodeToByteArray().size <= 65_536) { "内容超过 64KB 上限" }
        val safe = guard(path)
        val op = if (append) ">>" else ">"
        // 内容经 base64 管道落盘：兼容换行/引号/任意字节，且命令恒为单行
        // （持久 shell 仅支持单行命令，printf '%s' 直塞含换行内容会触发限制）
        val b64 = Base64.encodeToString(content.encodeToByteArray(), Base64.NO_WRAP)
        runChecked("mkdir -p '${safe.substringBeforeLast('/')}' && echo '$b64' | base64 -d $op '$safe'")
    }

    override suspend fun deleteFile(path: String): Unit = withContext(Dispatchers.IO) {
        val safe = guard(path)
        runChecked("[ -d '$safe' ] && rm -rf '$safe' || rm -f '$safe'")
    }

    /**
     * AOSP Android 14 无 wget/curl（toybox 0.8.9 未编译网络工具，adb shell 实测
     * "toybox: Unknown command wget"）——改用进程内 HttpURLConnection 下载，
     * 再经 shell base64 管道落盘（shell uid 可写白名单路径，应用进程受 scoped
     * storage 限制不能直写 /sdcard）。
     */
    override suspend fun downloadFile(url: String, destPath: String): Unit = withContext(Dispatchers.IO) {
        require(url.startsWith("http://") || url.startsWith("https://")) { "仅支持 http/https URL" }
        val safe = guard(destPath)
        val bytes = fetchUrl(url)
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        runChecked("mkdir -p '${safe.substringBeforeLast('/')}' && echo '$b64' | base64 -d > '$safe'")
    }

    // ── 手势与网络 ──────────────────────────────────────────────

    override suspend fun pinch(scale: Float, centerX: Int, centerY: Int, durationMs: Long): Unit = withContext(Dispatchers.IO) {
        require(scale > 0f && scale != 1f) { "scale 需为正数且不等于 1（<1 捏合，>1 张开）" }
        val spread = 300
        val from1x = centerX - spread; val from1y = centerY
        val from2x = centerX + spread; val from2y = centerY
        val to1x = centerX - (spread * scale).toInt(); val to2x = centerX + (spread * scale).toInt()
        runChecked("input swipe $from1x $from1y $to1x $centerY $durationMs & input swipe $from2x $from2y $to2x $centerY $durationMs; wait")
    }

    override suspend fun netUsage(): NetUsage = withContext(Dispatchers.IO) {
        val result = shizuku.runShell("dumpsys netstats --uid")
        if (result.exitCode != 0) throw IllegalStateException("dumpsys netstats 失败: ${result.error}")
        val perUid = NetStatsParser.parse(result.output)
        val uidToPkg = uidToPackageMap()
        val apps = perUid.mapNotNull { (uid, bytes) ->
            val pkg = uidToPkg[uid] ?: return@mapNotNull null
            AppNetUsage(pkg, bytes.first, bytes.second)
        }.sortedByDescending { it.rxBytes + it.txBytes }
        NetUsage(granted = false, apps = apps)
    }

    override suspend fun tcpConnections(): List<TcpConnection> = withContext(Dispatchers.IO) {
        val result = shizuku.runShell("cat /proc/net/tcp /proc/net/tcp6 2>/dev/null")
        ProcNetParser.parse(result.output)
    }

    private suspend fun uidToPackageMap(): Map<Int, String> = withContext(Dispatchers.IO) {
        val result = shizuku.runShell("pm list packages -U")
        result.output.lineSequence().mapNotNull { line ->
            val m = Regex("""package:(\S+)\s+uid:(\d+)""").find(line.trim()) ?: return@mapNotNull null
            m.groupValues[2].toIntOrNull()?.let { it to m.groupValues[1] }
        }.toMap()
    }

    // ── 私有工具 ────────────────────────────────────────────────

    /** 白名单路径解析 + shell 元字符校验，失败抛 IllegalArgumentException */
    private fun guard(path: String): String {
        val safe = PathGuard.resolve(path) ?: throw IllegalArgumentException("路径不在允许范围: $path")
        PathGuard.assertSafeShellToken(safe)
        return safe
    }

    /**
     * 解析 ls -la 输出为 FileEntry 列表（纯函数）：
     * 跳过 total 行与 . / ..；ls 行 "drwxrwx--x 2 u0_a123 u0_a123 4096
     * 2026-08-15 10:00 name" 解析为目录/大小。toybox ls 日期恒为 ISO 双列
     * （YYYY-MM-DD HH:MM，实测连当日新文件也是年格式，name 自索引 7 起）；
     * 兼容月日三列格式（Aug 16 10:00，name 自索引 8 起）——按第 5 列是否含
     * '-' 判定，name 起首列之后 join 支持含空格文件名（best effort）。
     */
    private fun parseLs(output: String): List<FileEntry> =
        output.lineSequence()
            .mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("total ")) return@mapNotNull null
                parseLsLine(trimmed)
            }
            .toList()

    private fun parseLsLine(line: String): FileEntry? {
        val cols = line.split(Regex("\\s+"))
        if (cols.size < 8) return null
        val perm = cols[0]
        if (perm.length < 10 || (perm[0] != 'd' && perm[0] != '-')) return null
        val nameStart = if (cols[5].contains('-')) 7 else 8
        if (cols.size <= nameStart) return null
        val name = cols.drop(nameStart).joinToString(" ")
        if (name == "." || name == "..") return null
        return FileEntry(
            name = name,
            path = name,
            isDirectory = perm[0] == 'd',
            size = cols[4].toLongOrNull() ?: 0L,
        )
    }

    /** 解析 find 输出（每行完整路径），目录判定以 find -type d 目录集为准，大小未知置 0 */
    private fun parseFindOutput(output: String, dirsOutput: String): List<FileEntry> {
        val dirSet = dirsOutput.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toHashSet()
        return output.lineSequence()
            .mapNotNull { line ->
                val path = line.trim()
                if (path.isEmpty()) return@mapNotNull null
                val name = path.substringAfterLast('/')
                if (name.isEmpty()) return@mapNotNull null
                FileEntry(name = name, path = path, isDirectory = path in dirSet, size = 0L)
            }
            .toList()
    }

    /**
     * 进程内 HTTP(S) 下载（wget/curl 在 AOSP 设备不存在），限 20MB、30s 超时、
     * 跟随 ≤5 次重定向。重定向逐跳校验：目标必须仍是 http(s)，且禁止 https→http
     * 降级（逐跳禁止等价于整链不降级）。流由 finally disconnect 关闭。
     */
    private fun fetchUrl(url: String, redirectsLeft: Int = 5): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 30_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = false
            when (val code = conn.responseCode) {
                in 300..399 -> {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("下载失败: HTTP $code 重定向缺少 Location")
                    conn.disconnect()
                    if (!(loc.startsWith("http://") || loc.startsWith("https://"))) {
                        throw IllegalStateException("下载失败: 重定向到非 http(s) 协议: $loc")
                    }
                    if (url.startsWith("https://") && !loc.startsWith("https://")) {
                        throw IllegalStateException("下载失败: 禁止 https 降级到 http 重定向: $loc")
                    }
                    if (redirectsLeft <= 0) throw IllegalStateException("下载失败: 重定向次数过多")
                    return fetchUrl(loc, redirectsLeft - 1)
                }
                in 200..299 -> {
                    val stream = conn.inputStream
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_DOWNLOAD_BYTES) {
                            throw IllegalStateException("文件超过 20MB 上限")
                        }
                        out.write(buf, 0, n)
                    }
                    return out.toByteArray()
                }
                else -> throw IllegalStateException("下载失败: HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun runChecked(command: String) {
        val result = shizuku.runShell(command)
        if (result.exitCode != 0) {
            val detail = result.output.trim().take(500)
            throw IllegalStateException("命令失败(${result.exitCode}): $command\n$detail")
        }
    }
}
