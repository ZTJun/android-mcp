package io.androidmcp.core.notification

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class McpNotification(
    val id: String,
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String?,
    val text: String?,
    val bigText: String?,
    val postTime: Long,
    val canReply: Boolean,
    val actions: List<McpNotificationAction>,
)

data class McpNotificationAction(
    val index: Int,
    val title: String?,
)

/**
 * 通知子系统主通道（NotificationListenerService）入口。
 *
 * - [listenerGranted]：NLS 授权状态，由 McpNotificationListenerService 连接/断开回调驱动，
 *   是工具注册条件与 MatrixScreen 特殊行的数据源；
 * - 内存活动列表由 NLS onNotificationPosted/Removed 维护（[onPosted]/[onRemoved]）；
 * - 操作（open/dismiss/snooze/action/reply）按 id 反查 key 后委托给已连接的 NLS 实例，
 *   带 Android 14+ BAL 显式放行选项（后台拉起目标 App）。
 */
class NotificationProvider(private val context: Context) {

    private val _listenerGranted = MutableStateFlow(false)
    val listenerGranted: StateFlow<Boolean> = _listenerGranted.asStateFlow()

    private val sbnByKey = ConcurrentHashMap<String, StatusBarNotification>()

    fun markListener(granted: Boolean) {
        _listenerGranted.value = granted
        if (!granted) sbnByKey.clear()
    }

    fun onPosted(sbn: StatusBarNotification) {
        sbnByKey[sbn.key] = sbn
    }

    fun onRemoved(key: String) {
        sbnByKey.remove(key)
    }

    /** 活动通知列表（postTime 倒序）；NLS 未授权时为 null 标记（工具层据此走副通道） */
    fun active(): List<McpNotification>? {
        if (!_listenerGranted.value) return null
        return sbnByKey.values
            .filter { it.packageName != context.packageName }
            .filterNot { isRankerKey(it.key) }
            .map { it.toMcpNotification(context) }
            .sortedByDescending { it.postTime }
    }

    companion object {
        /** 稳定 ID = SHA-256(key) 前 6 位 hex（与副通道 key 对齐去重共用） */
        fun notificationId(key: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(Charsets.UTF_8))
            return digest.take(3).joinToString("") { "%02x".format(it) }
        }

        /**
         * A14 实测：NLS activeNotifications 会携带 ranker 伪记录
         * （key 形如 `0|pkg|2147483647|ranker_group|uid|ranker_group`，6 段、无内容），
         * 与 `cmd notification list` 里的 ranker 行同源——副通道解析器跳过它们，主通道此处过滤。
         */
        fun isRankerKey(key: String): Boolean {
            val parts = key.split("|")
            return parts.size >= 6 && parts[5] == "ranker_group"
        }
    }

    fun sbnById(id: String): StatusBarNotification? =
        sbnByKey.values.firstOrNull { notificationId(it.key) == id }

    fun open(id: String) {
        val service = requireService()
        val sbn = sbnById(id) ?: throw IllegalArgumentException("通知不存在: $id")
        val contentIntent = sbn.notification.contentIntent
            ?: throw IllegalStateException("该通知无内容 Intent")
        try {
            contentIntent.send(context, 0, null, null, null, null, balOptions())
        } catch (e: PendingIntent.CanceledException) {
            throw IllegalStateException("通知内容 Intent 已失效: ${e.message}")
        }
    }

    fun dismiss(id: String) {
        val service = requireService()
        val sbn = sbnById(id) ?: throw IllegalArgumentException("通知不存在: $id")
        service.cancelByKey(sbn.key)
    }

    fun snooze(id: String, durationMs: Long) {
        require(durationMs > 0) { "duration_ms 必须为正数" }
        val service = requireService()
        val sbn = sbnById(id) ?: throw IllegalArgumentException("通知不存在: $id")
        service.snoozeByKey(sbn.key, durationMs)
    }

    fun action(id: String, index: Int) {
        val sbn = sbnById(id) ?: throw IllegalArgumentException("通知不存在: $id")
        val action = sbn.notification.actions?.getOrNull(index)
            ?: throw IllegalArgumentException("操作序号越界: $index（共 ${sbn.notification.actions?.size ?: 0} 个）")
        val intent = action.actionIntent
            ?: throw IllegalStateException("该操作无可发送 Intent")
        try {
            intent.send(context, 0, null, null, null, null, balOptions())
        } catch (e: PendingIntent.CanceledException) {
            throw IllegalStateException("操作 Intent 已失效: ${e.message}")
        }
    }

    fun reply(id: String, text: String) {
        val sbn = sbnById(id) ?: throw IllegalArgumentException("通知不存在: $id")
        val action = sbn.notification.actions.orEmpty()
            .firstOrNull { it.remoteInputs != null }
            ?: throw IllegalStateException("该通知无可回复操作")
        val remoteInputs = action.remoteInputs
        val intent = action.actionIntent
            ?: throw IllegalStateException("回复操作无可发送 Intent")
        val replyIntent = Intent()
        val results = Bundle()
        remoteInputs.forEach { results.putCharSequence(it.resultKey, text) }
        RemoteInput.addResultsToIntent(remoteInputs, replyIntent, results)
        try {
            intent.send(context, 0, replyIntent, null, null, null, balOptions())
        } catch (e: PendingIntent.CanceledException) {
            throw IllegalStateException("回复 Intent 已失效: ${e.message}")
        }
    }

    private fun requireService(): McpNotificationListenerService =
        McpNotificationListenerService.instance
            ?: throw IllegalStateException("通知监听服务未连接（请授予通知使用权）")

    private fun StatusBarNotification.toMcpNotification(ctx: Context): McpNotification {
        val extras = notification.extras
        val actions = notification.actions.orEmpty()
        return McpNotification(
            id = notificationId(key),
            key = key,
            packageName = packageName,
            appLabel = appLabelOf(ctx, packageName),
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            postTime = postTime,
            canReply = actions.any { it.remoteInputs != null },
            actions = actions.mapIndexed { i, a -> McpNotificationAction(i, a.title?.toString()) },
        )
    }

    private fun appLabelOf(ctx: Context, pkg: String): String = try {
        ctx.packageManager.getApplicationInfo(pkg, 0)
            .loadLabel(ctx.packageManager).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun balOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        } else {
            null
        }
}
