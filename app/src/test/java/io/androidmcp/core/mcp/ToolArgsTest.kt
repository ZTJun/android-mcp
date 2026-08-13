package io.androidmcp.core.mcp

import io.androidmcp.core.router.Channel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolArgsTest {
    private val args: JsonObject = buildJsonObject {
        put("x", 100)
        put("y", 200)
        put("text", "hello")
        put("flag", true)
        put("channel", "shizuku")
        put("elementId", 123456789012L)
    }

    @Test
    fun `typed getters parse json values`() {
        assertEquals(100, ToolArgs.int(args, "x"))
        assertEquals(200, ToolArgs.int(args, "y"))
        assertEquals("hello", ToolArgs.str(args, "text"))
        assertEquals(true, ToolArgs.bool(args, "flag"))
        assertEquals(123456789012L, ToolArgs.long(args, "elementId"))
    }

    @Test
    fun `channel parses name and defaults to null`() {
        assertEquals(Channel.SHIZUKU, ToolArgs.channel(args))
        assertNull(ToolArgs.channel(buildJsonObject { }))
        assertNull(ToolArgs.channel(buildJsonObject { put("channel", "bogus") }))
    }

    @Test
    fun `missing keys return null`() {
        assertNull(ToolArgs.int(args, "missing"))
        assertNull(ToolArgs.str(args, "missing"))
        assertNull(ToolArgs.bool(args, "missing"))
    }

    @Test
    fun `json text round-trips`() {
        val encoded = ToolArgs.toJsonText(mapOf("a" to 1))
        val parsed = Json.parseToJsonElement(encoded).jsonObject
        assertEquals(1, parsed["a"]?.let { it.jsonPrimitive.int })
    }
}
