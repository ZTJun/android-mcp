package io.androidmcp.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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

    @Test
    fun `seq is unique and strictly increasing across logs`() {
        AppLogger.clearForTest()
        for (i in 1..100) AppLogger.log("INFO", "Seq", "m$i")
        val seqs = AppLogger.entries.value.map { it.seq }
        assertEquals(100, seqs.size)
        assertEquals(seqs.sorted(), seqs)
        assertEquals(seqs.toSet().size, seqs.size)
    }

    @Test
    fun `clearForTest resets entries and seq`() {
        AppLogger.clearForTest()
        AppLogger.log("INFO", "A", "1")
        AppLogger.log("INFO", "A", "2")
        AppLogger.clearForTest()
        assertTrue(AppLogger.entries.value.isEmpty())
        AppLogger.log("INFO", "A", "3")
        assertEquals(1, AppLogger.entries.value.size)
        assertEquals("3", AppLogger.entries.value.single().message)
    }

    @Test
    fun `concurrent logs stay capped with unique seqs`() {
        AppLogger.clearForTest()
        val threads = 8
        val perThread = 300
        val pool = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)
        repeat(threads) { t ->
            pool.execute {
                for (i in 1..perThread) AppLogger.log("INFO", "T$t", "m$i")
                latch.countDown()
            }
        }
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        pool.shutdown()
        val entries = AppLogger.entries.value
        assertEquals(2000, entries.size)
        assertEquals(2000, entries.map { it.seq }.toSet().size)
    }

    @Test
    fun `readTailLines returns last n lines with trailing newline`() {
        val f = File.createTempFile("tail", ".log")
        try {
            f.writeText("l1\nl2\nl3\nl4\nl5\n")
            assertEquals(listOf("l4", "l5"), AppLogger.readTailLines(f, 2))
            assertEquals(listOf("l1", "l2", "l3", "l4", "l5"), AppLogger.readTailLines(f, 10))
            assertEquals(listOf("l5"), AppLogger.readTailLines(f, 1))
        } finally {
            f.delete()
        }
    }

    @Test
    fun `readTailLines handles file without trailing newline`() {
        val f = File.createTempFile("tail", ".log")
        try {
            f.writeText("a\nb\nc")
            assertEquals(listOf("b", "c"), AppLogger.readTailLines(f, 2))
            assertEquals(listOf("c"), AppLogger.readTailLines(f, 1))
        } finally {
            f.delete()
        }
    }

    @Test
    fun `readTailLines drops partial head line when stopping mid-line`() {
        val f = File.createTempFile("tail", ".log")
        try {
            f.writeText("ab\ncd\nef\ngh")
            assertEquals(listOf("ef", "gh"), AppLogger.readTailLines(f, 2))
        } finally {
            f.delete()
        }
    }

    @Test
    fun `readTailLines on missing or empty file returns empty`() {
        val missing = File.createTempFile("tail", ".log")
        missing.delete()
        assertEquals(emptyList<String>(), AppLogger.readTailLines(missing, 10))

        val empty = File.createTempFile("tail", ".log")
        try {
            assertEquals(emptyList<String>(), AppLogger.readTailLines(empty, 5))
        } finally {
            empty.delete()
        }
    }

    @Test
    fun `readTailLines preserves non-ascii content`() {
        val f = File.createTempFile("tail", ".log")
        try {
            val lines = listOf("第一行", "第二行", "中文日志", "tail")
            f.writeText(lines.joinToString("\n") + "\n")
            assertEquals(listOf("中文日志", "tail"), AppLogger.readTailLines(f, 2))
            assertEquals(lines, AppLogger.readTailLines(f, 10))
        } finally {
            f.delete()
        }
    }

    @Test
    fun `formatLine formats time level tag and sanitizes newlines`() {
        val line = AppLogger.formatLine(1_700_000_000_000L, "INFO", "Tag", "hello\nworld")
        assertTrue(
            Regex("""^\d{2}:\d{2}:\d{2}\.\d{3} \[INFO\] Tag: hello world$""").matches(line),
        )
    }
}
