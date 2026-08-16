package io.androidmcp.core.mcp.tools

import android.content.res.Resources
import io.androidmcp.core.mcp.ScrollGeometry
import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal object ToolsGesture {

    private fun floatArg(args: JsonObject?, key: String): Float? =
        args?.get(key)?.jsonPrimitive?.contentOrNull?.toFloatOrNull()

    private fun screenSize(): Pair<Int, Int> {
        val dm = Resources.getSystem().displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "scroll",
            description = "按方向滚动一屏（屏幕中心起止的方向滑动）；direction=up 时内容上移。",
            operation = Operation.SWIPE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("direction", buildJsonObject {
                        put("type", "string")
                        put("description", "滚动方向: up/down/left/right")
                        put("enum", buildJsonArray { add("up"); add("down"); add("left"); add("right") })
                    })
                    put("ratio", buildJsonObject {
                        put("type", "number")
                        put("description", "滑动距离占屏幕高度/宽度的比例（默认 0.6）")
                    })
                    put("durationMs", ToolKit.intProp("滑动时长（默认 300）"))
                    put("channel", ToolKit.channelProp)
                },
                listOf("direction"),
            ),
        ) { router, args ->
            val direction = ToolArgs.str(args, "direction")
                ?: throw IllegalArgumentException("缺少 direction")
            val ratio = floatArg(args, "ratio") ?: 0.6f
            val (width, height) = screenSize()
            val plan = ScrollGeometry.compute(width, height, direction, ratio)
            router.swipe(
                plan.x1, plan.y1, plan.x2, plan.y2,
                (ToolArgs.int(args, "durationMs") ?: 300).toLong(),
                forced = ToolArgs.channel(args),
            )
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "pinch",
            description = "双指捏合缩放（Shizuku 专属）：scale<1 缩小、scale>1 放大，作用于 (cx,cy) 中心",
            operation = Operation.PINCH,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("scale", buildJsonObject {
                        put("type", "number")
                        put("description", "缩放系数（0.1-10，1 为原始大小）")
                    })
                    put("cx", ToolKit.intProp("捏合中心 x（默认屏幕中心）"))
                    put("cy", ToolKit.intProp("捏合中心 y（默认屏幕中心）"))
                    put("durationMs", ToolKit.intProp("时长（默认 500）"))
                },
                listOf("scale"),
            ),
        ) { router, args ->
            val scale = floatArg(args, "scale")
                ?: throw IllegalArgumentException("缺少 scale")
            require(scale in 0.1f..10f) { "scale 需在 0.1-10 之间: $scale" }
            val (width, height) = screenSize()
            val cx = ToolArgs.int(args, "cx") ?: (width / 2)
            val cy = ToolArgs.int(args, "cy") ?: (height / 2)
            router.pinch(scale, cx, cy, (ToolArgs.int(args, "durationMs") ?: 500).toLong())
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },
    )
}
