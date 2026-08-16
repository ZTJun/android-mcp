package io.androidmcp.core.watchdog

import io.androidmcp.core.tick.SubscriberMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchDogPolicyTest {

    private fun metrics(id: String, lastRunTick: Long) = SubscriberMetrics(
        lastCostMs = 0L,
        lastRunTick = lastRunTick,
        missedRuns = 0L,
        lastStallMs = 0L,
        timeoutCount = 0L,
        lastTimeoutMs = 0L,
        skippedRuns = 0L,
    )

    @Test
    fun `subscriber lagging 600 ticks is stalled and listed`() {
        val policy = WatchDogPolicy()
        val m = mapOf("logs-refresh" to metrics("logs-refresh", lastRunTick = 100L))

        val verdict = policy.evaluate(m, currentTick = 700L)

        assertTrue(verdict.stalled)
        assertEquals(listOf("logs-refresh"), verdict.stalledSubscribers)
        assertTrue(verdict.reason.contains("logs-refresh"))
    }

    @Test
    fun `fresh subscribers produce no stall`() {
        val policy = WatchDogPolicy()
        val m = mapOf(
            "a" to metrics("a", lastRunTick = 900L),
            "b" to metrics("b", lastRunTick = 950L),
        )

        val verdict = policy.evaluate(m, currentTick = 1000L)

        assertFalse(verdict.stalled)
        assertTrue(verdict.stalledSubscribers.isEmpty())
        assertEquals("", verdict.reason)
    }

    @Test
    fun `no subscribers produces no stall`() {
        val policy = WatchDogPolicy()

        val verdict = policy.evaluate(emptyMap(), currentTick = 1000L)

        assertFalse(verdict.stalled)
        assertTrue(verdict.stalledSubscribers.isEmpty())
        assertEquals("", verdict.reason)
    }

    @Test
    fun `subscriber that never ran is ignored`() {
        val policy = WatchDogPolicy()
        val m = mapOf("never-ran" to metrics("never-ran", lastRunTick = 0L))

        val verdict = policy.evaluate(m, currentTick = 1000L)

        assertFalse(verdict.stalled)
        assertTrue(verdict.stalledSubscribers.isEmpty())
    }

    @Test
    fun `stalled subscribers sorted by id`() {
        val policy = WatchDogPolicy()
        val m = mapOf(
            "b" to metrics("b", lastRunTick = 1L),
            "a" to metrics("a", lastRunTick = 2L),
        )

        val verdict = policy.evaluate(m, currentTick = 600L)

        assertTrue(verdict.stalled)
        assertEquals(listOf("a", "b"), verdict.stalledSubscribers)
    }
}
