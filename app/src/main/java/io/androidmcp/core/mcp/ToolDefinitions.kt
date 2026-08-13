package io.androidmcp.core.mcp

import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

object ToolArgs {
    fun str(args: JsonObject?, key: String): String? =
        args?.get(key)?.jsonPrimitive?.contentOrNull

    fun int(args: JsonObject?, key: String): Int? =
        args?.get(key)?.jsonPrimitive?.content?.toIntOrNull()

    fun long(args: JsonObject?, key: String): Long? =
        args?.get(key)?.jsonPrimitive?.longOrNull
            ?: args?.get(key)?.jsonPrimitive?.content?.toLongOrNull()

    fun bool(args: JsonObject?, key: String): Boolean? =
        args?.get(key)?.jsonPrimitive?.content?.toBooleanStrictOrNull()

    fun channel(args: JsonObject?): Channel? = when (str(args, "channel")) {
        "accessibility" -> Channel.ACCESSIBILITY
        "shizuku" -> Channel.SHIZUKU
        else -> null
    }

    fun toJsonText(value: Map<String, Any?>): String =
        buildJsonObject {
            value.forEach { (k, v) ->
                when (v) {
                    null -> {}
                    is Int -> put(k, v)
                    is Long -> put(k, v)
                    is Boolean -> put(k, v)
                    is String -> put(k, v)
                    else -> put(k, v.toString())
                }
            }
        }.toString()
}

/** 每个工具的定义：名称/描述/schema/操作类型/执行逻辑 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val operation: Operation,
    val schema: ToolSchema,
    val execute: suspend (ChannelRouter, JsonObject?) -> CallToolResult,
)

object ToolDefinitions {

    private val json = Json { prettyPrint = false }

    fun strProp(description: String) = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    fun intProp(description: String) = buildJsonObject {
        put("type", "integer")
        put("description", description)
    }

    fun boolProp(description: String) = buildJsonObject {
        put("type", "boolean")
        put("description", description)
    }

    private val channelProp = buildJsonObject {
        put("type", "string")
        put("description", "通道: auto/accessibility/shizuku")
        put("enum", buildJsonArray { add("auto"); add("accessibility"); add("shizuku") })
    }

    private fun coordsSchema(xDesc: String, yDesc: String, extra: JsonObject = buildJsonObject { }): JsonObject =
        buildJsonObject {
            put("x", intProp(xDesc))
            put("y", intProp(yDesc))
            put("elementId", intProp("元素 ID（来自 take_snapshot），与 x/y 二选一"))
            put("channel", channelProp)
            extra.forEach { (k, v) -> put(k, v) }
        }

    private fun schemaOf(properties: JsonObject, required: List<String>): ToolSchema =
        ToolSchema(properties = properties, required = required.ifEmpty { null })

    fun all(): List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "take_snapshot",
            description = "获取当前 UI 嵌套树快照（JSON），节点含 id/text/bounds/children，id 可用于后续点击",
            operation = Operation.SNAPSHOT,
            schema = schemaOf(buildJsonObject { put("channel", channelProp) }, emptyList()),
        ) { router, args ->
            val snap = router.snapshot(forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(text(json.encodeToString(Snapshot.serializer(), snap))))
        },

        ToolDefinition(
            name = "take_screenshot",
            description = "截取当前屏幕 PNG；annotated=true 时在元素上绘制边框与编号，需先取快照",
            operation = Operation.SCREENSHOT,
            schema = schemaOf(
                buildJsonObject {
                    put("channel", channelProp)
                    put("annotated", boolProp("是否在元素上绘制编号边框（默认 false）"))
                    put("scale", intProp("缩放百分比 1-100（默认 100）"))
                },
                emptyList(),
            ),
        ) { router, args ->
            val png = router.screenshot(forced = ToolArgs.channel(args))
            val scale = (ToolArgs.int(args, "scale") ?: 100).coerceIn(1, 100)
            val annotated = ToolArgs.bool(args, "annotated") ?: false
            val snapshot = if (annotated) {
                try {
                    router.snapshot(forced = ToolArgs.channel(args))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            } else null
            val finalPng = ScreenshotProcessor.process(png, snapshot, annotated, scale)
            val base64 = android.util.Base64.encodeToString(finalPng, android.util.Base64.NO_WRAP)
            val meta = buildJsonObject {
                put("format", "png")
                put("width", ScreenshotProcessor.lastSize?.first ?: 0)
                put("height", ScreenshotProcessor.lastSize?.second ?: 0)
                put("annotated", annotated)
            }.toString()
            CallToolResult(content = listOf(
                text(meta),
                image(base64),
            ))
        },

        ToolDefinition(
            name = "wait_for_element",
            description = "等待满足条件的元素出现/消失（事件驱动，无轮询延迟），返回元素信息；超时返回 found=false",
            operation = Operation.SNAPSHOT,
            schema = schemaOf(
                buildJsonObject {
                    put("text", strProp("节点 text 精确匹配"))
                    put("contentDesc", strProp("节点 contentDesc 精确匹配"))
                    put("resourceId", strProp("节点 resourceId 精确匹配"))
                    put("appear", boolProp("等待出现（默认 true）或消失（false）"))
                    put("timeoutMs", intProp("超时毫秒（默认 10000）"))
                    put("channel", channelProp)
                },
                emptyList(),
            ),
        ) { router, args ->
            val text = ToolArgs.str(args, "text")
            val desc = ToolArgs.str(args, "contentDesc")
            val resId = ToolArgs.str(args, "resourceId")
            val appear = ToolArgs.bool(args, "appear") ?: true
            val timeoutMs = (ToolArgs.int(args, "timeoutMs") ?: 10_000).coerceIn(1, 300_000).toLong()
            val registry = AndroidMcpApp.instance.container.registry
            val found = WaitForElement.wait(router, registry, text, desc, resId, appear, timeoutMs)
            val body = buildJsonObject {
                put("found", found.first)
                found.second?.let {
                    put("element", Json.parseToJsonElement(json.encodeToString(UiNode.serializer(), it)))
                }
            }.toString()
            CallToolResult(content = listOf(text(body)))
        },

        ToolDefinition(
            name = "tap",
            description = "点击坐标或元素（elementId 优先于 x/y）",
            operation = Operation.TAP,
            schema = schemaOf(coordsSchema("x 坐标", "y 坐标"), emptyList()),
        ) { router, args ->
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = elementCenter(router, elementId)
                router.tap(center.first, center.second, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.tap(x, y, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "swipe",
            description = "从 (x1,y1) 滑动到 (x2,y2)，durationMs 为时长",
            operation = Operation.SWIPE,
            schema = schemaOf(
                buildJsonObject {
                    put("x1", intProp("起点 x"))
                    put("y1", intProp("起点 y"))
                    put("x2", intProp("终点 x"))
                    put("y2", intProp("终点 y"))
                    put("durationMs", intProp("时长（默认 300）"))
                    put("channel", channelProp)
                },
                listOf("x1", "y1", "x2", "y2"),
            ),
        ) { router, args ->
            router.swipe(
                ToolArgs.int(args, "x1")!!,
                ToolArgs.int(args, "y1")!!,
                ToolArgs.int(args, "x2")!!,
                ToolArgs.int(args, "y2")!!,
                (ToolArgs.int(args, "durationMs") ?: 300).toLong(),
                forced = ToolArgs.channel(args),
            )
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "long_press",
            description = "长按坐标或元素",
            operation = Operation.LONG_PRESS,
            schema = schemaOf(coordsSchema("x 坐标", "y 坐标", buildJsonObject {
                put("durationMs", intProp("长按时长（默认 800）"))
            }), emptyList()),
        ) { router, args ->
            val duration = (ToolArgs.int(args, "durationMs") ?: 800).toLong()
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = elementCenter(router, elementId)
                router.longPress(center.first, center.second, duration, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.longPress(x, y, duration, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "double_tap",
            description = "双击坐标或元素",
            operation = Operation.DOUBLE_TAP,
            schema = schemaOf(coordsSchema("x 坐标", "y 坐标"), emptyList()),
        ) { router, args ->
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = elementCenter(router, elementId)
                router.doubleTap(center.first, center.second, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.doubleTap(x, y, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "type_text",
            description = "输入文本（a11y 通道支持中文；shizuku 通道仅 ASCII）。未指定 elementId 时输入到当前聚焦输入框",
            operation = Operation.TYPE_TEXT,
            schema = schemaOf(
                buildJsonObject {
                    put("text", strProp("要输入的文本"))
                    put("elementId", intProp("目标元素 ID（可选，默认聚焦输入框）"))
                    put("channel", channelProp)
                },
                listOf("text"),
            ),
        ) { router, args ->
            val text = ToolArgs.str(args, "text") ?: throw IllegalArgumentException("缺少 text")
            router.typeText(text, ToolArgs.long(args, "elementId"), forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "press_key",
            description = "按键（home/back/enter/tab/menu/recents/app_switch/delete/volume_up/volume_down/power/space/dpad_up/dpad_down/dpad_left/dpad_right）",
            operation = Operation.PRESS_KEY,
            schema = schemaOf(
                buildJsonObject {
                    put("key", strProp("按键名"))
                    put("channel", channelProp)
                },
                listOf("key"),
            ),
        ) { router, args ->
            val keyName = ToolArgs.str(args, "key") ?: throw IllegalArgumentException("缺少 key")
            val keycode = KeyCodes.map[keyName]
                ?: throw IllegalArgumentException("未知按键: $keyName，可选: ${KeyCodes.map.keys.sorted()}")
            val ok = router.pressKey(keycode, forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(text("""{"ok":$ok}""")))
        },

        ToolDefinition(
            name = "get_device_state",
            description = "获取设备状态：机型、系统版本、屏幕、前台应用、通道健康",
            operation = Operation.SNAPSHOT,
            schema = schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            val snap = try {
                router.snapshot(forced = null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val body = DeviceStateBuilder.build(snap)
            CallToolResult(content = listOf(text(body)))
        },

        ToolDefinition(
            name = "list_installed_apps",
            description = "列出用户安装的已启用应用包名（Shizuku 专属）",
            operation = Operation.LIST_APPS,
            schema = schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            val packages = router.listInstalledApps()
            val body = buildJsonObject {
                put("apps", buildJsonArray { packages.forEach { add(it) } })
                put("count", packages.size)
            }.toString()
            CallToolResult(content = listOf(text(body)))
        },
    )

    private fun text(content: String) =
        io.modelcontextprotocol.kotlin.sdk.types.TextContent(text = content)

    private fun image(base64: String) =
        io.modelcontextprotocol.kotlin.sdk.types.ImageContent(
            data = base64,
            mimeType = "image/png",
        )

    private suspend fun elementCenter(router: ChannelRouter, elementId: Long): Pair<Int, Int> {
        val snap = router.snapshot(forced = null)
        val node = snap.root?.let { io.androidmcp.core.a11y.ElementRegistry.findIn(it, elementId) }
            ?: throw IllegalArgumentException("元素 $elementId 不存在（请先 take_snapshot）")
        return node.bounds.centerX() to node.bounds.centerY()
    }
}

object KeyCodes {
    val map: Map<String, Int> = mapOf(
        "home" to android.view.KeyEvent.KEYCODE_HOME,
        "back" to android.view.KeyEvent.KEYCODE_BACK,
        "enter" to android.view.KeyEvent.KEYCODE_ENTER,
        "tab" to android.view.KeyEvent.KEYCODE_TAB,
        "menu" to android.view.KeyEvent.KEYCODE_MENU,
        "recents" to android.view.KeyEvent.KEYCODE_APP_SWITCH,
        "app_switch" to android.view.KeyEvent.KEYCODE_APP_SWITCH,
        "delete" to android.view.KeyEvent.KEYCODE_DEL,
        "volume_up" to android.view.KeyEvent.KEYCODE_VOLUME_UP,
        "volume_down" to android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
        "power" to android.view.KeyEvent.KEYCODE_POWER,
        "space" to android.view.KeyEvent.KEYCODE_SPACE,
        "escape" to android.view.KeyEvent.KEYCODE_ESCAPE,
        "dpad_up" to android.view.KeyEvent.KEYCODE_DPAD_UP,
        "dpad_down" to android.view.KeyEvent.KEYCODE_DPAD_DOWN,
        "dpad_left" to android.view.KeyEvent.KEYCODE_DPAD_LEFT,
        "dpad_right" to android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
    )
}
