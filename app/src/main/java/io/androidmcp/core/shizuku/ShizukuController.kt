package io.androidmcp.core.shizuku

import android.content.res.Resources
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.router.DeviceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ShizukuController(
    private val shizuku: ShizukuManager,
) : DeviceController {

    override suspend fun snapshot(): Snapshot = withContext(Dispatchers.IO) {
        val dump = shizuku.runShell("uiautomator dump /data/local/tmp/android_mcp_ui.xml && cat /data/local/tmp/android_mcp_ui.xml")
        if (dump.exitCode != 0) {
            throw IllegalStateException("uiautomator dump 失败: ${dump.error.ifBlank { dump.output }}")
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
        runChecked("input text ${escapeShell(text)}")
    }

    override suspend fun pressKey(keycode: Int): Boolean = withContext(Dispatchers.IO) {
        runChecked("input keyevent $keycode")
        true
    }

    override suspend fun screenshot(): ByteArray = withContext(Dispatchers.IO) {
        shizuku.runShell("screencap -p /data/local/tmp/android_mcp_s.png")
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

    private fun runChecked(command: String) {
        val result = shizuku.runShell(command)
        if (result.exitCode != 0) {
            throw IllegalStateException("命令失败(${result.exitCode}): $command\n${result.error}")
        }
    }

    private fun escapeShell(text: String): String =
        text.replace(" ", "%s").replace("'", "\\'")
}
