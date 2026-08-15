package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Rect
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.androidmcp.AndroidMcpApp
import io.androidmcp.R
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import kotlinx.coroutines.flow.MutableStateFlow

class McpAccessibilityService : AccessibilityService() {

    companion object {
        private const val CHANNEL_ID = "a11y_status"
        private const val NOTIF_ID = 1002
        val current = MutableStateFlow<McpAccessibilityService?>(null)
    }

    private var wasConnected = false

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "辅助功能状态",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wasConnected = true
        current.value = this
        (application as AndroidMcpApp).container.a11yController.markConnected(true)
        getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        AppLogger.log("INFO", "A11y", "accessibility service connected")
        publishTree()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        android.os.Trace.beginSection("A11y:onAccessibilityEvent")
        try {
            if (event == null) return
            when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                -> publishTree()
            }
        } finally {
            android.os.Trace.endSection()
        }
    }

    private fun publishTree() {
        android.os.Trace.beginSection("A11y:publishTree")
        try {
            publishTreeInner()
        } finally {
            android.os.Trace.endSection()
        }
    }

    private fun publishTreeInner() {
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

    override fun onUnbind(intent: Intent?): Boolean {
        val was = wasConnected
        wasConnected = false
        current.value = null
        (application as AndroidMcpApp).container.a11yController.markConnected(false)
        AppLogger.log("WARN", "A11y", "accessibility service unbound")
        if (was && A11yGuidance.shouldGuide(
                enabledServicesRaw = Settings.Secure.getString(
                    contentResolver,
                    "enabled_accessibility_services",
                ),
                accessibilityEnabled = Settings.Secure.getInt(contentResolver, "accessibility_enabled", 0) == 1,
                connected = false,
                componentName = "$packageName/${javaClass.name}",
            )) {
            showDisconnectedNotification()
        }
        return super.onUnbind(intent)
    }

    private fun showDisconnectedNotification() {
        val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(this, 0, settingsIntent, PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mcp)
            .setContentTitle("辅助功能已断开")
            .setContentText("点击重新开启")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification)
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
