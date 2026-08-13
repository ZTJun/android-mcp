package io.androidmcp.core.log

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLoggerTest {
    @Test
    fun `log appends and caps at 2000 entries`() {
        AppLogger.clearForTest()
        for (i in 1..2010) AppLogger.log("INFO", "Test", "entry $i")
        val entries = AppLogger.entries.value
        assertEquals(2000, entries.size)
        assertEquals("entry 11", entries.first().message)
        assertEquals("entry 2010", entries.last().message)
    }

    @Test
    fun `log entry carries level and tag`() {
        AppLogger.clearForTest()
        AppLogger.log("WARN", "Router", "fallback")
        val e = AppLogger.entries.value.single()
        assertEquals("WARN", e.level)
        assertEquals("Router", e.tag)
        assertEquals("fallback", e.message)
    }
}
