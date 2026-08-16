package io.androidmcp.core.mcp

import io.androidmcp.core.mcp.tools.ToolsCore
import io.androidmcp.core.mcp.tools.ToolsFile
import io.androidmcp.core.mcp.tools.ToolsGesture
import io.androidmcp.core.mcp.tools.ToolsNetwork
import io.androidmcp.core.mcp.tools.ToolsNotification
import io.androidmcp.core.mcp.tools.ToolsQuery
import io.androidmcp.core.mcp.tools.ToolsSystem
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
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
    val operation: Operation?,          // null = 纯 app 能力，恒注册
    val schema: ToolSchema,
    val execute: suspend (ChannelRouter, JsonObject?) -> CallToolResult,
)

object ToolDefinitions {
    fun all(): List<ToolDefinition> = listOf(
        *ToolsCore.list.toTypedArray(),
        *ToolsQuery.list.toTypedArray(),
        *ToolsSystem.list.toTypedArray(),
        *ToolsGesture.list.toTypedArray(),
        *ToolsFile.list.toTypedArray(),
        *ToolsNetwork.list.toTypedArray(),
        *ToolsNotification.list.toTypedArray(),
    )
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
