package io.androidmcp.core.watchdog

import io.androidmcp.core.tick.SubscriberMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchDogTest {

    private fun metrics(lastRunTick: Long = 0L) = SubscriberMetrics(
        lastCostMs = 0L,
        lastRunTick = lastRunTick,
        missedRuns = 0L,
        lastStallMs = 0L,
        timeoutCount = 0L,
        lastTimeoutMs = 0L,
        skippedRuns = 0L,
    )

    @Test
    fun `liveMetrics drops zombie subscribers`() {
        val registered = setOf("a", "b")
        val input = mapOf(
            "a" to metrics(lastRunTick = 1L),
            "zombie" to metrics(lastRunTick = 1L),
            "b" to metrics(lastRunTick = 2L),
        )

        val live = WatchDog.liveMetrics(input) { it in registered }

        assertEquals(setOf("a", "b"), live.keys)
    }

    @Test
    fun `liveMetrics excludes watchdog itself even when registered`() {
        val input = mapOf(
            "watchdog" to metrics(lastRunTick = 100L),
            "a" to metrics(lastRunTick = 900L),
        )

        val live = WatchDog.liveMetrics(input) { true }

        assertEquals(setOf("a"), live.keys)
    }

    @Test
    fun `liveMetrics empty when all zombies`() {
        val input = mapOf(
            "z1" to metrics(),
            "z2" to metrics(),
        )

        val live = WatchDog.liveMetrics(input) { false }

        assertTrue(live.isEmpty())
    }

    @Test
    fun `liveMetrics empty on empty map`() {
        val live = WatchDog.liveMetrics(emptyMap()) { true }

        assertTrue(live.isEmpty())
    }
}
