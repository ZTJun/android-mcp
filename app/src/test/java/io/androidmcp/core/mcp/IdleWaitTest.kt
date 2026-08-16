package io.androidmcp.core.mcp

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleWaitTest {

    @Test
    fun `never published is idle`() {
        assertTrue(IdleWait.isIdle(nowMs = 1_000, lastPublishAtMs = 0, windowMs = 200))
    }

    @Test
    fun `quiet longer than window is idle`() {
        assertTrue(IdleWait.isIdle(nowMs = 1_000, lastPublishAtMs = 800, windowMs = 200))
        assertTrue(IdleWait.isIdle(nowMs = 1_000, lastPublishAtMs = 800, windowMs = 200))
        assertFalse(IdleWait.isIdle(nowMs = 1_000, lastPublishAtMs = 900, windowMs = 200))
        assertFalse(IdleWait.isIdle(nowMs = 1_000, lastPublishAtMs = 1_000, windowMs = 200))
    }

    @Test
    fun `wait returns immediately when stream already idle`() = runBlocking {
        val start = System.currentTimeMillis()
        val (idle, elapsed) = IdleWait.wait(lastPublishAt = { 0L }, timeoutMs = 5_000, windowMs = 200)
        assertTrue(idle)
        assertTrue(elapsed < 200)
        assertTrue(System.currentTimeMillis() - start < 500)
    }

    @Test
    fun `wait returns idle once stream stays quiet for window`() = runBlocking {
        var quiet = false
        val quietSince = 10_000L
        launch {
            delay(400)
            quiet = true
        }
        val start = System.currentTimeMillis()
        val (idle, elapsed) = IdleWait.wait(
            lastPublishAt = { if (quiet) quietSince else System.currentTimeMillis() },
            timeoutMs = 5_000,
            windowMs = 200,
        )
        assertTrue(idle)
        assertTrue("elapsed=$elapsed 应不早于 400ms", elapsed >= 400)
        assertTrue(System.currentTimeMillis() - start < 3_000)
    }

    @Test
    fun `wait times out when stream never goes quiet`() = runBlocking {
        val start = System.currentTimeMillis()
        val (idle, elapsed) = IdleWait.wait(
            lastPublishAt = { System.currentTimeMillis() },
            timeoutMs = 600,
            windowMs = 100,
        )
        assertFalse(idle)
        assertTrue("elapsed=$elapsed 应 >= 600", elapsed >= 600)
        assertTrue(System.currentTimeMillis() - start < 1_500)
    }
}
