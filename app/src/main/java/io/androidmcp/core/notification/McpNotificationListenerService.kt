package io.androidmcp.core.notification

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.log.AppLogger

/**
 * 通知主通道：系统绑定的 NotificationListenerService。
 *
 * 生命周期与 a11y controller 一致：连接/断开驱动 provider 的 [NotificationProvider.markListener]；
 * onNotificationPosted/Removed 维护 provider 内存活动列表（自带内容，无本 App 通知）。
 * 取消/小睡是 NLS 实例方法，由 provider 委托调用。
 */
class McpNotificationListenerService : NotificationListenerService() {

    private fun provider(): NotificationProvider? =
        runCatching { AndroidMcpApp.instance.container.notificationProvider }.getOrNull()

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        val provider = provider()
        if (provider != null) {
            provider.markListener(true)
            // 系统绑定前已存在的通知不在 posted 回调之列：用当前活动列表补齐
            runCatching { activeNotifications }.getOrNull()
                ?.filter { it.packageName != packageName }
                ?.forEach { provider.onPosted(it) }
            AppLogger.log("INFO", "Notification", "listener connected")
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        instance = null
        provider()?.markListener(false)
        AppLogger.log("INFO", "Notification", "listener disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        provider()?.onPosted(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        provider()?.onRemoved(sbn.key)
    }

    fun cancelByKey(key: String) {
        cancelNotification(key)
    }

    fun snoozeByKey(key: String, durationMs: Long) {
        snoozeNotification(key, durationMs)
    }

    companion object {
        @Volatile
        var instance: McpNotificationListenerService? = null
            private set
    }
}
