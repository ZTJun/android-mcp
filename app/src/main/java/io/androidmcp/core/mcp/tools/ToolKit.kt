package io.androidmcp.core.mcp.tools

import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.ChannelRouter
import io.modelcontextprotocol.kotlin.sdk.types.ImageContent
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put

internal object ToolKit {
    fun strProp(description: String) = buildJsonObject {
        put("type", "string"); put("description", description)
    }

    fun intProp(description: String) = buildJsonObject {
        put("type", "integer"); put("description", description)
    }

    fun boolProp(description: String) = buildJsonObject {
        put("type", "boolean"); put("description", description)
    }

    val channelProp = buildJsonObject {
        put("type", "string")
        put("description", "通道: auto/accessibility/shizuku")
        put("enum", buildJsonArray { add("auto"); add("accessibility"); add("shizuku") })
    }

    fun coordsSchema(xDesc: String, yDesc: String, extra: JsonObject = buildJsonObject { }): JsonObject =
        buildJsonObject {
            put("x", intProp(xDesc))
            put("y", intProp(yDesc))
            put("elementId", intProp("元素 ID（来自 take_snapshot），与 x/y 二选一"))
            put("channel", channelProp)
            extra.forEach { (k, v) -> put(k, v) }
        }

    fun schemaOf(properties: JsonObject, required: List<String>): ToolSchema =
        ToolSchema(properties = properties, required = required.ifEmpty { null })

    fun text(content: String) = TextContent(text = content)

    fun image(base64: String) = ImageContent(data = base64, mimeType = "image/png")

    suspend fun elementCenter(router: ChannelRouter, elementId: Long): Pair<Int, Int> {
        val snap = router.snapshot(forced = null)
        val node = snap.root?.let { io.androidmcp.core.a11y.ElementRegistry.findIn(it, elementId) }
            ?: throw IllegalArgumentException("元素 $elementId 不存在（请先 take_snapshot）")
        return node.bounds.centerX() to node.bounds.centerY()
    }
}
