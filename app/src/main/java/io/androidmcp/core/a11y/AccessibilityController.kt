package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.router.DeviceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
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

    private suspend fun <T> withService(block: (AccessibilityService) -> T): T =
        withContext(Dispatchers.Main.immediate) { block(requireService()) }

    override suspend fun snapshot(): Snapshot = registry.latest.value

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

    override suspend fun screenshot(): ByteArray = withService { service ->
        val latch = CountDownLatch(1)
        var bitmap: Bitmap? = null
        var hardwareBuffer: android.hardware.HardwareBuffer? = null
        var failure: Throwable? = null
        service.takeScreenshot(
            android.view.Display.DEFAULT_DISPLAY,
            java.util.concurrent.Executors.newSingleThreadExecutor(),
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    hardwareBuffer = screenshot.hardwareBuffer
                    bitmap = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                    latch.countDown()
                }

                override fun onFailure(errorCode: Int) {
                    failure = IllegalStateException("takeScreenshot 失败 code=$errorCode")
                    latch.countDown()
                }
            },
        )
        check(latch.await(5, TimeUnit.SECONDS)) { "takeScreenshot 超时" }
        failure?.let { throw it }
        val bmp = bitmap ?: throw IllegalStateException("takeScreenshot 返回空")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        hardwareBuffer?.close()
        out.toByteArray()
    }

    /** 在实时树中按稳定 ID 查找节点（返回真机 AccessibilityNodeInfo） */
    private fun AccessibilityNodeInfo.findByStableId(id: Long): AccessibilityNodeInfo? {
        if (ElementRegistry.nodeId(0, livePath()) == id) return this
        for (i in 0 until childCount) {
            getChild(i)?.findByStableId(id)?.let { return it }
        }
        return null
    }

    /** 从根到当前节点的索引路径（与 TreeBuilder 的 path 规则一致） */
    private fun AccessibilityNodeInfo.livePath(): String {
        val path = mutableListOf<Int>()
        var node: AccessibilityNodeInfo? = this
        while (node != null) {
            val parent = node.parent
            if (parent == null) {
                path.add(0, 0)
                break
            }
            var index = 0
            var found = false
            for (i in 0 until parent.childCount) {
                if (parent.getChild(i) === node) {
                    index = i
                    found = true
                    break
                }
            }
            if (!found) return "0"
            path.add(0, index)
            node = parent
        }
        return path.joinToString("/")
    }
}
