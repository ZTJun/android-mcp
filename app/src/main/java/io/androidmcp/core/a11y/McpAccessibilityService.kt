package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import kotlinx.coroutines.flow.MutableStateFlow

class McpAccessibilityService : AccessibilityService() {

    companion object {
        val current = MutableStateFlow<McpAccessibilityService?>(null)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        current.value = this
        (application as AndroidMcpApp).container.a11yController.markConnected(true)
        AppLogger.log("INFO", "A11y", "accessibility service connected")
        publishTree()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            -> publishTree()
        }
    }

    private fun publishTree() {
        val app = application as AndroidMcpApp
        val registry = app.container.registry
        val root = rootInActiveWindow ?: run {
            registry.publish(
                io.androidmcp.core.model.Snapshot(
                    packageName = null,
                    activity = null,
                    screen = screenInfo(),
                    timestamp = System.currentTimeMillis(),
                    root = null,
                ),
            )
            return
        }
        val source = root.toSourceNode()
        val uiRoot = TreeBuilder.build(source, windowId = 0)
        registry.publish(
            io.androidmcp.core.model.Snapshot(
                packageName = root.packageName?.toString(),
                activity = activityName(),
                screen = screenInfo(),
                timestamp = System.currentTimeMillis(),
                root = uiRoot,
            ),
        )
    }

    private fun activityName(): String? =
        rootInActiveWindow?.packageName?.toString()?.let { pkg ->
            try {
                val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
                am.appTasks?.firstOrNull()?.taskInfo?.topActivity?.className
                    ?: pkg
            } catch (_: Exception) { pkg }
        }

    private fun screenInfo(): ScreenInfo {
        val dm = resources.displayMetrics
        return ScreenInfo(dm.widthPixels, dm.heightPixels, dm.density)
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        current.value = null
        (application as AndroidMcpApp).container.a11yController.markConnected(false)
        AppLogger.log("WARN", "A11y", "accessibility service unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        current.value = null
        super.onDestroy()
    }

    private fun AccessibilityNodeInfo.toSourceNode(): SourceNode {
        val rect = Rect()
        getBoundsInScreen(rect)
        val visible = isVisibleToUser
        return SourceNode(
            className = className?.toString() ?: "Unknown",
            text = text?.toString(),
            contentDesc = contentDescription?.toString(),
            resourceId = viewIdResourceName,
            clickable = isClickable,
            focused = isFocused,
            selected = isSelected,
            enabled = isEnabled,
            visible = visible,
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            children = (0 until childCount).mapNotNull { index ->
                getChild(index)?.toSourceNode()
            },
        )
    }
}
