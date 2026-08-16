package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.router.DeviceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class AccessibilityController(
    private val registry: ElementRegistry,
) : DeviceController {

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()

    /** 由 McpAccessibilityService.onServiceConnected 调用 */
    fun markConnected(connected: Boolean) {
        _connected.value = connected
    }

    private fun requireService(): McpAccessibilityService =
        McpAccessibilityService.current.value
            ?: throw IllegalStateException("AccessibilityService 未连接，请在系统设置中开启本应用的辅助功能")

    private suspend fun <T> withService(block: suspend (AccessibilityService) -> T): T =
        withContext(Dispatchers.Main.immediate) { block(requireService()) }

    override suspend fun snapshot(): Snapshot {
        val service = requireService()
        val latest = registry.latest.value
        val now = System.currentTimeMillis()
        // 按需兜底：树从未建过或已过 400ms 未更新（滚动期间窗口不变、无防抖建树，树会自然老化）
        // → 在调用线程（MCP 工具协程，非主线程）现建一次并发布，保证快照新鲜度；
        // WaitForElement 的轮询兜底走的也是本方法，二者联动保证正确性。
        if (latest.timestamp > 0 && now - latest.timestamp <= SNAPSHOT_MAX_AGE_MS) return latest
        val built = service.buildSnapshot()
        registry.publish(built)
        return built
    }

    override suspend fun tap(x: Int, y: Int): Unit = withService { service ->
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        check(service.dispatchGesture(gesture, null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Unit = withService { service ->
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        check(service.dispatchGesture(gesture, null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun longPress(x: Int, y: Int, durationMs: Long): Unit = withService { service ->
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        check(service.dispatchGesture(gesture, null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun doubleTap(x: Int, y: Int): Unit = withService { service ->
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val builder = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .addStroke(GestureDescription.StrokeDescription(path, 80, 50))
        check(service.dispatchGesture(builder.build(), null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun typeText(text: String, targetElementId: Long?): Unit = withService { service ->
        val root = service.rootInActiveWindow
        val target: AccessibilityNodeInfo? = when {
            targetElementId != null -> root?.findByStableId(targetElementId)
            else -> root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        }
        val node = target
            ?: throw IllegalStateException("未找到可输入目标（请先点击输入框聚焦，或指定 elementId）")
        val bundle = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        check(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)) {
            "a11y ACTION_SET_TEXT 失败"
        }
    }

    override suspend fun pressKey(keycode: Int): Boolean = withService { service ->
        val action = when (keycode) {
            KeyEvent.KEYCODE_BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            KeyEvent.KEYCODE_HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            KeyEvent.KEYCODE_APP_SWITCH -> AccessibilityService.GLOBAL_ACTION_RECENTS
            KeyEvent.KEYCODE_NOTIFICATION -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else -> null
        }
        if (action == null) {
            false
        } else {
            service.performGlobalAction(action)
        }
    }

    override suspend fun openApp(packageName: String): Unit = withContext(Dispatchers.IO) {
        val service = requireService()
        val intent = service.packageManager.getLaunchIntentForPackage(packageName)
            ?: throw IllegalStateException("找不到应用 $packageName 的启动入口（未安装或不可见）")
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        service.startActivity(intent)
    }

    override suspend fun globalAction(action: String): Unit = withService { service ->
        val global = when (action) {
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            else -> throw IllegalArgumentException("未知全局动作: $action（可选 notifications/quick_settings）")
        }
        check(service.performGlobalAction(global)) { "a11y 全局动作失败: $action" }
    }

    override suspend fun screenshot(): ByteArray = screenshotMutex.withLock {
        val remaining = SCREENSHOT_MIN_INTERVAL_MS - (SystemClock.uptimeMillis() - lastScreenshotAt)
        if (remaining > 0) delay(remaining.milliseconds)
        try {
            val result = withService { service ->
                val latch = CountDownLatch(1)
                var screenshot: AccessibilityService.ScreenshotResult? = null
                var failure: Throwable? = null
                service.takeScreenshot(
                    android.view.Display.DEFAULT_DISPLAY,
                    screenshotExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(s: AccessibilityService.ScreenshotResult) {
                            screenshot = s
                            latch.countDown()
                        }

                        override fun onFailure(errorCode: Int) {
                            failure = IllegalStateException("takeScreenshot 失败 code=$errorCode")
                            latch.countDown()
                        }
                    },
                )
                withContext(Dispatchers.IO) {
                    if (!latch.await(5, TimeUnit.SECONDS)) {
                        runCatching { screenshot?.hardwareBuffer?.close() }
                        throw IllegalStateException("takeScreenshot 超时")
                    }
                    failure?.let { throw it }
                }
                screenshot ?: throw IllegalStateException("takeScreenshot 返回空")
            }
            withContext(Dispatchers.IO) {
                val hardware = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                    ?: throw IllegalStateException("wrapHardwareBuffer 失败")
                val software = hardware.copy(Bitmap.Config.ARGB_8888, false)
                    ?: throw IllegalStateException("无法将硬件位图拷贝为软件位图")
                try {
                    val out = ByteArrayOutputStream()
                    check(software.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG 压缩失败" }
                    out.toByteArray()
                } finally {
                    runCatching { hardware.recycle() }
                    runCatching { result.hardwareBuffer.close() }
                }
            }
        } finally {
            lastScreenshotAt = SystemClock.uptimeMillis()
        }
    }

    private val screenshotMutex = Mutex()
    private var lastScreenshotAt = 0L

    /** 在实时树中按稳定 ID 查找节点（返回真机 AccessibilityNodeInfo） */
    private fun AccessibilityNodeInfo.findByStableId(id: Long): AccessibilityNodeInfo? {
        if (ElementRegistry.nodeId(0, "0") == id) return this
        for (i in 0 until childCount) {
            getChild(i)?.findByStableIdInPath("0/$i", id)?.let { return it }
        }
        return null
    }

    /** 沿路径（与 TreeBuilder 的 path 规则一致）下钻查找节点，避免依赖不可靠的节点对象身份 */
    private fun AccessibilityNodeInfo.findByStableIdInPath(path: String, id: Long): AccessibilityNodeInfo? {
        if (ElementRegistry.nodeId(0, path) == id) return this
        for (i in 0 until childCount) {
            getChild(i)?.findByStableIdInPath("$path/$i", id)?.let { return it }
        }
        return null
    }

    companion object {
        private const val SCREENSHOT_MIN_INTERVAL_MS = 380L
        /** 快照兜底阈值：树年龄超过该值即按需重建（防抖建树只覆盖窗口切换，滚动期靠此兜底） */
        private const val SNAPSHOT_MAX_AGE_MS = 400L
        private val screenshotExecutor = Executors.newSingleThreadExecutor()
    }
}
