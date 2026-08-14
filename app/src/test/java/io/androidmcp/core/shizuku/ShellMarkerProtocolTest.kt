package io.androidmcp.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellMarkerProtocolTest {

    @Test
    fun markerIsUniqueAcrossSeqAndSalt() {
        val a = ShellMarkerProtocol.marker(1, 42)
        val b = ShellMarkerProtocol.marker(1, 43)
        val c = ShellMarkerProtocol.marker(2, 42)
        assertEquals(3, setOf(a, b, c).size)
        assertTrue(a.startsWith("__MCP_END_"))
    }

    @Test
    fun scriptWrapsCommandAndEchoesExitCode() {
        val s = ShellMarkerProtocol.script("uiautomator dump /x && cat /x", "M1")
        assertEquals("{ uiautomator dump /x && cat /x; } 2>&1; echo \"M1 \$?\"", s)
    }

    @Test
    fun parseExtractsOutputAndExitCode() {
        val r = ShellMarkerProtocol.parse("hello world__MCP_END_1_a 0\n", "__MCP_END_1_a")
        assertEquals("hello world", r?.first)
        assertEquals(0, r?.second)
    }

    @Test
    fun parseHandlesOutputWithoutTrailingNewline() {
        val r = ShellMarkerProtocol.parse("no newline__MCP_END_2_b 127\n", "__MCP_END_2_b")
        assertEquals("no newline", r?.first)
        assertEquals(127, r?.second)
    }

    @Test
    fun parseKeepsMultiByteOutput() {
        val r = ShellMarkerProtocol.parse("中文输出__MCP_END_3_c 0\n", "__MCP_END_3_c")
        assertEquals("中文输出", r?.first)
        assertEquals(0, r?.second)
    }

    @Test
    fun parseReturnsNullWhenMarkerAbsent() {
        assertNull(ShellMarkerProtocol.parse("some output only", "__MCP_END_9_z"))
    }

    @Test
    fun parseReturnsNegativeWhenExitCodeMissing() {
        val r = ShellMarkerProtocol.parse("out__MCP_END_4_d\n", "__MCP_END_4_d")
        assertEquals("out", r?.first)
        assertEquals(-1, r?.second)
    }
}
