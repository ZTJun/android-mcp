package io.androidmcp.core.mcp.tools

import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.notification.McpNotification
import io.androidmcp.core.notification.NotificationDumpParser
import io.androidmcp.core.notification.NotificationProvider
import io.androidmcp.core.router.Operation
import io.androidmcp.core.shizuku.ShellResult
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 通知工具（operation=NOTIFICATIONS）。注册条件见 McpToolController.syncTools 特殊分支。
 *
 * 通道语义：主通道 NLS（已授权）；副通道 Shizuku `cmd notification list/get`（免授权只读）。
 * - notification_list：NLS 主 + Shizuku 副合并、按 key 去重、postTime 倒序；
 * - open/dismiss/action/reply：副通道不支持，报引导错（Android 13+ 受限设置说明）；
 * - snooze：副通道走 `cmd notification snooze --for`（A14 实测存在该子命令）。
 *
 * 脱敏铁律：通知内容（title/text/bigText/app 名）不写入 AppLogger，仅记条数与通道健康信息。
 */
internal object ToolsNotification {

    private const val ID_PATTERN = "[0-9a-f]{6}"
    private const val GUIDE =
        "副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"

    private fun provider(): NotificationProvider =
        AndroidMcpApp.instance.container.notificationProvider

    private suspend fun shizukuEnabled(): Boolean =
        AndroidMcpApp.instance.container.settings.hasAnyChannel(Operation.NOTIFICATIONS)

    private fun requireId(args: JsonObject?): String {
        val id = ToolArgs.str(args, "notification_id")
            ?: throw IllegalArgumentException("缺少 notification_id")
        if (!id.matches(Regex(ID_PATTERN))) {
            throw IllegalArgumentException("notification_id 必须为 6 位 hex 字符（来自 notification_list 的 id 字段）")
        }
        return id
    }

    /** shell 单引号包裹 + `'\''` 转义（key 由系统 dump 产生，但 tag 可含任意字符） */
    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** 副通道：cmd notification list + 逐条 get；单条失败/无内容静默跳过 */
    private suspend fun shizukuList(): List<McpNotification> {
        val app = AndroidMcpApp.instance
        val shizuku = app.container.shizuku
        val provider: NotificationProvider = AndroidMcpApp.instance.container.notificationProvider
        val listOut = shizuku.runShell("cmd notification list")
        if (listOut.exitCode != 0) {
            throw IllegalStateException("cmd notification list 失败(${listOut.exitCode})")
        }
        val keys = NotificationDumpParser.parseList(listOut.output)
        val result = withContext(Dispatchers.IO) {
            keys.filter { it.packageName != app.packageName }.mapNotNull { raw ->
                try {
                    val getOut = shizuku.runShell(
                        "cmd notification get ${shellQuote(raw.key)}",
                    )
                    val parsed = NotificationDumpParser.parseGet(getOut.output)
                    if (parsed.title == null && parsed.text == null && parsed.bigText == null) {
                        null
                    } else {
                        McpNotification(
                            id = NotificationProvider.notificationId(raw.key),
                            key = raw.key,
                            packageName = raw.packageName,
                            appLabel = appLabelOf(raw.packageName),
                            title = parsed.title,
                            text = parsed.text,
                            bigText = parsed.bigText,
                            postTime = parsed.postTime ?: 0L,
                            canReply = false,
                            actions = emptyList(),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
        }
        AppLogger.log("INFO", "Notification", "shizuku list: ${result.size}/${keys.size} parsed")
        return result
    }

    private fun appLabelOf(pkg: String): String = try {
        AndroidMcpApp.instance.packageManager
            .getApplicationInfo(pkg, 0)
            .loadLabel(AndroidMcpApp.instance.packageManager)
            .toString()
    } catch (e: Exception) {
        pkg
    }

    /** 合并 NLS 主通道与 Shizuku 副通道（key 去重、postTime 倒序） */
    private suspend fun mergedList(): Pair<List<McpNotification>, Pair<Boolean, Boolean>> {
        val provider: NotificationProvider = AndroidMcpApp.instance.container.notificationProvider
        var nlsOk = false
        var nls: List<McpNotification> = emptyList()
        if (provider.listenerGranted.value) {
            try {
                nls = provider.active() ?: emptyList()
                nlsOk = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.log("WARN", "Notification", "NLS 列表失败: ${e.message}")
            }
        }
        var shizukuOk = false
        var shizuku: List<McpNotification> = emptyList()
        if (shizukuEnabled()) {
            try {
                shizuku = shizukuList()
                shizukuOk = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.log("WARN", "Notification", "shizuku 列表失败: ${e.message}")
            }
        }
        val merged = (nls + shizuku)
            .distinctBy { it.key }
            .sortedByDescending { it.postTime }
        AppLogger.log(
            "INFO", "Notification",
            "list merged: ${merged.size} (nls=$nlsOk, shizuku=$shizukuOk)",
        )
        return merged to (nlsOk to shizukuOk)
    }

    private fun notificationsJson(
        notifications: List<McpNotification>,
        nlsOk: Boolean,
        shizukuOk: Boolean,
    ): String = buildJsonObject {
        put("notifications", buildJsonArray {
            notifications.forEach { n ->
                add(buildJsonObject {
                    put("id", n.id)
                    put("package", n.packageName)
                    put("app", n.appLabel)
                    put("title", n.title)
                    put("text", n.text)
                    put("bigText", n.bigText)
                    put("postTime", n.postTime)
                    put("canReply", n.canReply)
                    put("actions", buildJsonArray {
                        n.actions.forEach { a ->
                            add(buildJsonObject {
                                put("index", a.index)
                                put("title", a.title)
                            })
                        }
                    })
                })
            }
        })
        put("count", notifications.size)
        put("channels", buildJsonObject {
            put("nls", nlsOk)
            put("shizuku", shizukuOk)
        })
        put(
            "note",
            "NLS 主通道 + Shizuku 副通道合并（按 key 去重）。" +
                "Android 15 起敏感通知在 NLS 侧可能被系统遮蔽（标题/文本隐藏），" +
                "副通道可读全文。通知内容仅在此响应中出现，不落日志。",
        )
    }.toString()

    private val listTool = ToolDefinition(
        name = "notification_list",
        description = "列出当前活动通知（NLS 主通道 + Shizuku 副通道合并去重，postTime 倒序）。" +
            "Android 15 敏感通知在 NLS 侧可能被系统遮蔽，副通道（shell dump）可读全文。",
        operation = Operation.NOTIFICATIONS,
        schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
    ) { _, _ ->
        val (merged, channels) = mergedList()
        CallToolResult(
            content = listOf(
                ToolKit.text(notificationsJson(merged, channels.first, channels.second)),
            ),
        )
    }

    private val openTool = ToolDefinition(
        name = "notification_open",
        description = "打开通知（触发其 contentIntent 拉起对应应用）。仅 NLS 已授权时可用",
        operation = Operation.NOTIFICATIONS,
        schema = ToolKit.schemaOf(
            buildJsonObject {
                put("notification_id", ToolKit.strProp("通知 ID（来自 notification_list 的 id 字段）"))
            },
            listOf("notification_id"),
        ),
    ) { _, args ->
        val id = requireId(args)
        if (!provider().listenerGranted.value) throw IllegalArgumentException(GUIDE)
        provider().open(id)
        CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
    }

    private val dismissTool = ToolDefinition(
        name = "notification_dismiss",
        description = "关闭通知。仅 NLS 已授权时可用",
        operation = Operation.NOTIFICATIONS,
        schema = ToolKit.schemaOf(
            buildJsonObject {
                put("notification_id", ToolKit.strProp("通知 ID（来自 notification_list 的 id 字段）"))
            },
            listOf("notification_id"),
        ),
    ) { _, args ->
        val id = requireId(args)
        if (!provider().listenerGranted.value) throw IllegalArgumentException(GUIDE)
        provider().dismiss(id)
        CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
    }

    private val snoozeTool = ToolDefinition(
        name = "notification_snooze",
        description = "小睡通知（duration_ms 后重新出现）。NLS 授权走 NLS；否则走 Shizuku `cmd notification snooze`",
        operation = Operation.NOTIFICATIONS,
        schema = ToolKit.schemaOf(
            buildJsonObject {
                put("notification_id", ToolKit.strProp("通知 ID（来自 notification_list 的 id 字段）"))
                put("duration_ms", ToolKit.intProp("小睡时长毫秒（默认 900000 = 15 分钟）"))
            },
            listOf("notification_id"),
        ),
    ) { _, args ->
        val id = requireId(args)
        val durationMs = ToolArgs.int(args, "duration_ms")?.toLong() ?: 900_000L
        require(durationMs > 0) { "duration_ms 必须为正数" }
        if (provider().listenerGranted.value) {
            provider().snooze(id, durationMs)
        } else {
            if (!shizukuEnabled()) throw IllegalArgumentException(GUIDE)
            val key = shizukuKeyById(id)
                ?: throw IllegalArgumentException("通知不存在: $id")
            val out = AndroidMcpApp.instance.container.shizuku.runShell(
                "cmd notification snooze --for $durationMs ${shellQuote(key)}",
            )
            if (out.exitCode != 0) {
                throw IllegalStateException("cmd notification snooze 失败(${out.exitCode})")
            }
        }
        CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
    }

    private val actionTool = ToolDefinition(
        name = "notification_action",
        description = "触发通知的内置操作按钮（action_index 来自 notification_list 的 actions 数组）。仅 NLS 已授权时可用",
        operation = Operation.NOTIFICATIONS,
        schema = ToolKit.schemaOf(
            buildJsonObject {
                put("notification_id", ToolKit.strProp("通知 ID（来自 notification_list 的 id 字段）"))
                put("action_index", ToolKit.intProp("操作序号（来自 notification_list 的 actions[].index）"))
            },
            listOf("notification_id", "action_index"),
        ),
    ) { _, args ->
        val id = requireId(args)
        val index = ToolArgs.int(args, "action_index")
            ?: throw IllegalArgumentException("缺少 action_index")
        if (!provider().listenerGranted.value) throw IllegalArgumentException(GUIDE)
        provider().action(id, index)
        CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
    }

    private val replyTool = ToolDefinition(
        name = "notification_reply",
        description = "回复通知（内联回复，作用于第一个支持回复的操作）。仅 NLS 已授权时可用",
        operation = Operation.NOTIFICATIONS,
        schema = ToolKit.schemaOf(
            buildJsonObject {
                put("notification_id", ToolKit.strProp("通知 ID（来自 notification_list 的 id 字段）"))
                put("text", ToolKit.strProp("回复文本"))
            },
            listOf("notification_id", "text"),
        ),
    ) { _, args ->
        val id = requireId(args)
        val text = ToolArgs.str(args, "text") ?: throw IllegalArgumentException("缺少 text")
        if (!provider().listenerGranted.value) throw IllegalArgumentException(GUIDE)
        provider().reply(id, text)
        CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
    }

    /** 副通道按 id 反查 key（重跑 cmd notification list，hash 匹配） */
    private fun shizukuKeyById(id: String): String? {
        val provider: NotificationProvider = AndroidMcpApp.instance.container.notificationProvider
        val out: ShellResult = AndroidMcpApp.instance.container.shizuku
            .runShell("cmd notification list")
        return NotificationDumpParser.parseList(out.output)
            .firstOrNull { NotificationProvider.notificationId(it.key) == id }
            ?.key
    }

    val list: List<ToolDefinition> = listOf(
        listTool,
        openTool,
        dismissTool,
        snoozeTool,
        actionTool,
        replyTool,
    )
}
