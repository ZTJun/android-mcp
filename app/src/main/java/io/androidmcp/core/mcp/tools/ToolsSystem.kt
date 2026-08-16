package io.androidmcp.core.mcp.tools

import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object ToolsSystem {

    private val PACKAGE_REGEX = Regex("^[a-zA-Z0-9._]+$")

    private fun packageOf(args: JsonObject?): String {
        val pkg = ToolArgs.str(args, "package") ?: throw IllegalArgumentException("缺少 package")
        require(PACKAGE_REGEX.matches(pkg)) { "非法包名: $pkg" }
        return pkg
    }

    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "open_app",
            description = "启动应用（输入包名，如 com.android.settings）；可用 list_installed_apps 查包名",
            operation = Operation.OPEN_APP,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("package", ToolKit.strProp("应用包名，如 com.android.settings"))
                    put("channel", ToolKit.channelProp)
                },
                listOf("package"),
            ),
        ) { router, args ->
            router.openApp(packageOf(args), forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "open_notifications",
            description = "展开通知栏",
            operation = Operation.GLOBAL_ACTION,
            schema = ToolKit.schemaOf(
                buildJsonObject { put("channel", ToolKit.channelProp) },
                emptyList(),
            ),
        ) { router, args ->
            router.globalAction("notifications", forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "open_quick_settings",
            description = "展开快捷设置。通道语义差异：a11y 通道：直接展开快捷设置；shizuku 通道：展开系统设置面板（AOSP shell 无 QS 直达子命令）",
            operation = Operation.GLOBAL_ACTION,
            schema = ToolKit.schemaOf(
                buildJsonObject { put("channel", ToolKit.channelProp) },
                emptyList(),
            ),
        ) { router, args ->
            router.globalAction("quick_settings", forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "dismiss_keyboard",
            description = "收起当前软键盘（Shizuku 专属）",
            operation = Operation.DISMISS_KEYBOARD,
            schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            router.dismissKeyboard()
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "close_app",
            description = "强制停止应用（输入包名）。注意：对 io.androidmcp.app 自身调用会杀死 MCP server（会话丢失、自动恢复）",
            operation = Operation.CLOSE_APP,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("package", ToolKit.strProp("应用包名，如 com.android.settings"))
                },
                listOf("package"),
            ),
        ) { router, args ->
            router.closeApp(packageOf(args))
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },
    )
}
