package io.androidmcp.core.mcp.tools

import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.a11y.ClipboardBridge
import io.androidmcp.core.a11y.McpAccessibilityService
import io.androidmcp.core.mcp.IdleWait
import io.androidmcp.core.mcp.NodeFinder
import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.model.UiNode
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object ToolsQuery {

    private val json = Json { prettyPrint = false }

    private val clipboard = ClipboardBridge { McpAccessibilityService.current.value }

    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "find_nodes",
            description = "在当前 UI 树中精确查找节点（text/contentDesc/resourceId 至少提供一个，条件为 AND）",
            operation = null,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("text", ToolKit.strProp("节点 text 精确匹配"))
                    put("contentDesc", ToolKit.strProp("节点 contentDesc 精确匹配"))
                    put("resourceId", ToolKit.strProp("节点 resourceId 精确匹配"))
                    put("limit", ToolKit.intProp("最多返回条数（默认 50）"))
                },
                emptyList(),
            ),
        ) { _, args ->
            val text = ToolArgs.str(args, "text")
            val desc = ToolArgs.str(args, "contentDesc")
            val resId = ToolArgs.str(args, "resourceId")
            if (text == null && desc == null && resId == null) {
                throw IllegalArgumentException("text/contentDesc/resourceId 至少提供一个")
            }
            val limit = (ToolArgs.int(args, "limit") ?: 50).coerceIn(1, 500)
            val registry = AndroidMcpApp.instance.container.registry
            val nodes = NodeFinder.find(registry.latest.value.root, text, desc, resId, limit)
            val body = buildJsonObject {
                put("found", nodes.size)
                put("nodes", buildJsonArray {
                    nodes.forEach { n ->
                        add(buildJsonObject {
                            put("id", n.id)
                            put("text", n.text)
                            put("contentDesc", n.contentDesc)
                            put("resourceId", n.resourceId)
                            put("bounds", buildJsonObject {
                                put("left", n.bounds.left)
                                put("top", n.bounds.top)
                                put("right", n.bounds.right)
                                put("bottom", n.bounds.bottom)
                            })
                            put("clickable", n.clickable)
                        })
                    }
                })
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "get_node_details",
            description = "按稳定 ID 获取节点完整信息（含子树，id 来自 take_snapshot）",
            operation = null,
            schema = ToolKit.schemaOf(
                buildJsonObject { put("elementId", ToolKit.intProp("元素 ID（来自 take_snapshot）")) },
                listOf("elementId"),
            ),
        ) { _, args ->
            val id = ToolArgs.long(args, "elementId") ?: throw IllegalArgumentException("缺少 elementId")
            val registry = AndroidMcpApp.instance.container.registry
            val node = registry.findNodeById(id)
                ?: throw IllegalArgumentException("元素 $id 不存在（请先 take_snapshot 获取最新树）")
            CallToolResult(content = listOf(ToolKit.text(json.encodeToString(UiNode.serializer(), node))))
        },

        ToolDefinition(
            name = "wait_for_idle",
            description = "等待 UI 事件流静默（无 a11y 事件）指定窗口或超时",
            operation = null,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("timeoutMs", ToolKit.intProp("最大等待毫秒（默认 5000）"))
                    put("windowMs", ToolKit.intProp("静默判定窗口毫秒（默认 500）"))
                },
                emptyList(),
            ),
        ) { _, args ->
            val timeoutMs = (ToolArgs.int(args, "timeoutMs") ?: 5_000).coerceIn(1, 60_000).toLong()
            val windowMs = (ToolArgs.int(args, "windowMs") ?: 500).coerceIn(1, 60_000).toLong()
            val registry = AndroidMcpApp.instance.container.registry
            val (idle, elapsed) = IdleWait.wait(registry::lastPublishAt, timeoutMs, windowMs)
            val body = buildJsonObject {
                put("idle", idle)
                put("elapsedMs", elapsed)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "get_clipboard",
            description = "读取剪贴板文本（Android 10+ 后台读取受限；App 前台时直读）",
            operation = null,
            schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
        ) { _, _ ->
            val (text, source) = clipboard.read()
            val body = buildJsonObject {
                put("text", text)
                put("source", source)
                put("note", "Android 10+ 后台读取限制；返回 null 可能是被拒或空剪贴板，可先聚焦输入框后重试")
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "set_clipboard",
            description = "写入剪贴板文本",
            operation = null,
            schema = ToolKit.schemaOf(
                buildJsonObject { put("text", ToolKit.strProp("要写入的文本")) },
                listOf("text"),
            ),
        ) { _, args ->
            val text = ToolArgs.str(args, "text") ?: throw IllegalArgumentException("缺少 text")
            clipboard.write(text)
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },
    )
}
