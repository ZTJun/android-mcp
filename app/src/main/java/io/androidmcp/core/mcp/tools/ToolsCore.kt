package io.androidmcp.core.mcp.tools

import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.mcp.DeviceStateBuilder
import io.androidmcp.core.mcp.KeyCodes
import io.androidmcp.core.mcp.ScreenshotProcessor
import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.mcp.WaitForElement
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.SnapshotFilter
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object ToolsCore {

    private val json = Json { prettyPrint = false }

    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "take_snapshot",
            description = "获取当前 UI 嵌套树快照（JSON），节点含 id/text/bounds/children，id 可用于后续点击",
            operation = Operation.SNAPSHOT,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("channel", ToolKit.channelProp)
                    put("focusedOnly", ToolKit.boolProp("仅返回根→焦点节点路径链（默认 false）"))
                    put("depthLimit", ToolKit.intProp("限制树最大深度，0 = 不限制（默认 0）"))
                },
                emptyList(),
            ),
        ) { router, args ->
            val snap = router.snapshot(forced = ToolArgs.channel(args))
            val filtered = SnapshotFilter.filter(
                snap,
                focusedOnly = ToolArgs.bool(args, "focusedOnly") ?: false,
                depthLimit = ToolArgs.int(args, "depthLimit") ?: 0,
            )
            CallToolResult(content = listOf(ToolKit.text(json.encodeToString(Snapshot.serializer(), filtered))))
        },

        ToolDefinition(
            name = "take_screenshot",
            description = "截取当前屏幕 PNG；annotated=true 时在元素上绘制边框与编号，需先取快照",
            operation = Operation.SCREENSHOT,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("channel", ToolKit.channelProp)
                    put("annotated", ToolKit.boolProp("是否在元素上绘制编号边框（默认 false）"))
                    put("scale", ToolKit.intProp("缩放百分比 1-100（默认 100）"))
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
                ToolKit.text(meta),
                ToolKit.image(base64),
            ))
        },

        ToolDefinition(
            name = "wait_for_element",
            description = "等待满足条件的元素出现/消失（事件驱动，无轮询延迟），返回元素信息；超时返回 found=false",
            operation = Operation.SNAPSHOT,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("text", ToolKit.strProp("节点 text 精确匹配"))
                    put("contentDesc", ToolKit.strProp("节点 contentDesc 精确匹配"))
                    put("resourceId", ToolKit.strProp("节点 resourceId 精确匹配"))
                    put("appear", ToolKit.boolProp("等待出现（默认 true）或消失（false）"))
                    put("timeoutMs", ToolKit.intProp("超时毫秒（默认 10000）"))
                    put("channel", ToolKit.channelProp)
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
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "tap",
            description = "点击坐标或元素（elementId 优先于 x/y）",
            operation = Operation.TAP,
            schema = ToolKit.schemaOf(ToolKit.coordsSchema("x 坐标", "y 坐标"), emptyList()),
        ) { router, args ->
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = ToolKit.elementCenter(router, elementId)
                router.tap(center.first, center.second, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.tap(x, y, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "swipe",
            description = "从 (x1,y1) 滑动到 (x2,y2)，durationMs 为时长",
            operation = Operation.SWIPE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("x1", ToolKit.intProp("起点 x"))
                    put("y1", ToolKit.intProp("起点 y"))
                    put("x2", ToolKit.intProp("终点 x"))
                    put("y2", ToolKit.intProp("终点 y"))
                    put("durationMs", ToolKit.intProp("时长（默认 300）"))
                    put("channel", ToolKit.channelProp)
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
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "long_press",
            description = "长按坐标或元素",
            operation = Operation.LONG_PRESS,
            schema = ToolKit.schemaOf(ToolKit.coordsSchema("x 坐标", "y 坐标", buildJsonObject {
                put("durationMs", ToolKit.intProp("长按时长（默认 800）"))
            }), emptyList()),
        ) { router, args ->
            val duration = (ToolArgs.int(args, "durationMs") ?: 800).toLong()
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = ToolKit.elementCenter(router, elementId)
                router.longPress(center.first, center.second, duration, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.longPress(x, y, duration, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "double_tap",
            description = "双击坐标或元素",
            operation = Operation.DOUBLE_TAP,
            schema = ToolKit.schemaOf(ToolKit.coordsSchema("x 坐标", "y 坐标"), emptyList()),
        ) { router, args ->
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = ToolKit.elementCenter(router, elementId)
                router.doubleTap(center.first, center.second, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.doubleTap(x, y, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "type_text",
            description = "输入文本（a11y 通道支持中文；shizuku 通道仅 ASCII）。未指定 elementId 时输入到当前聚焦输入框",
            operation = Operation.TYPE_TEXT,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("text", ToolKit.strProp("要输入的文本"))
                    put("elementId", ToolKit.intProp("目标元素 ID（可选，默认聚焦输入框）"))
                    put("channel", ToolKit.channelProp)
                },
                listOf("text"),
            ),
        ) { router, args ->
            val text = ToolArgs.str(args, "text") ?: throw IllegalArgumentException("缺少 text")
            router.typeText(text, ToolArgs.long(args, "elementId"), forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(ToolKit.text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "press_key",
            description = "按键（home/back/enter/tab/menu/recents/app_switch/delete/volume_up/volume_down/power/space/dpad_up/dpad_down/dpad_left/dpad_right）",
            operation = Operation.PRESS_KEY,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("key", ToolKit.strProp("按键名"))
                    put("channel", ToolKit.channelProp)
                },
                listOf("key"),
            ),
        ) { router, args ->
            val keyName = ToolArgs.str(args, "key") ?: throw IllegalArgumentException("缺少 key")
            val keycode = KeyCodes.map[keyName]
                ?: throw IllegalArgumentException("未知按键: $keyName，可选: ${KeyCodes.map.keys.sorted()}")
            val ok = router.pressKey(keycode, forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(ToolKit.text("""{"ok":$ok}""")))
        },

        ToolDefinition(
            name = "get_device_state",
            description = "获取设备状态：机型、系统版本、屏幕、前台应用、通道健康",
            operation = Operation.SNAPSHOT,
            schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            val snap = try {
                router.snapshot(forced = null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val body = DeviceStateBuilder.build(snap)
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "list_installed_apps",
            description = "列出用户安装的已启用应用包名（Shizuku 专属）",
            operation = Operation.LIST_APPS,
            schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            val packages = router.listInstalledApps()
            val body = buildJsonObject {
                put("apps", buildJsonArray { packages.forEach { add(it) } })
                put("count", packages.size)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },
    )
}
