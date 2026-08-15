package io.androidmcp.core.tick

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UiTickerTest {

    /** 可控 tick 源：tick 序号直接可设（tickNanos=10ms 时 nanoTime = tick * 10ms） */
    private class FakeTick {
        var tick: Long = 0
        fun nanos(): Long = tick * TickerEngine.DEFAULT_TICK_NANOS
    }

    @Test
    fun `due subscribers follow interval ticks`() {
        val clock = FakeTick()
        val engine = TickerEngine(tickSource = clock::nanos)
        clock.tick = 0
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})

        assertFalse(engine.collectDue(0).due.any { it.id == "a" })
        assertFalse(engine.collectDue(1).due.any { it.id == "a" })
        assertTrue(engine.collectDue(2).due.any { it.id == "a" })
        engine.recordRun("a", 0, 2)

        assertFalse(engine.collectDue(3).due.any { it.id == "a" })
        assertTrue(engine.collectDue(4).due.any { it.id == "a" })
        engine.recordRun("a", 0, 4)

        assertFalse(engine.collectDue(5).due.any { it.id == "a" })
        assertTrue(engine.collectDue(6).due.any { it.id == "a" })
    }

    @Test
    fun `recordRun updates lastRunTick and metrics`() {
        val clock = FakeTick()
        val engine = TickerEngine(tickSource = clock::nanos)
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})

        engine.recordRun("a", costNanos = 5_000_000, tick = 2)

        val m = engine.metrics()["a"]!!
        assertEquals(5L, m.lastCostMs)
        assertEquals(2L, m.lastRunTick)
        assertEquals(0L, m.missedRuns)
        assertEquals(0L, m.lastStallMs)
        assertEquals(0L, m.timeoutCount)
        assertEquals(0L, m.lastTimeoutMs)
        assertEquals(0L, m.skippedRuns)
    }

    @Test
    fun `stalled when last cost exceeds threshold`() {
        val engine = TickerEngine(tickSource = { 0L })
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})

        engine.recordRun("a", costNanos = 50_000_000, tick = 2)
        assertFalse(engine.isStalled("a"))

        engine.recordRun("a", costNanos = 150_000_000, tick = 4)
        assertTrue(engine.isStalled("a"))
        assertEquals(150L, engine.metrics()["a"]!!.lastStallMs)
    }

    @Test
    fun `register and unregister manage subscriptions`() {
        val engine = TickerEngine(tickSource = { 0L })
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})
        engine.register(SubscriberSpec("b", intervalTicks = 5) {})
        assertEquals(2, engine.subscriberCount)

        assertTrue(engine.unregister("a"))
        assertEquals(1, engine.subscriberCount)
        assertFalse(engine.unregister("a"))
        assertTrue(engine.unregister("b"))
        assertEquals(0, engine.subscriberCount)
    }

    @Test
    fun `duplicate id throws IllegalArgumentException`() {
        val engine = TickerEngine(tickSource = { 0L })
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})
        assertThrows(IllegalArgumentException::class.java) {
            engine.register(SubscriberSpec("a", intervalTicks = 2) {})
        }
    }

    @Test
    fun `missed runs counted between actual executions`() {
        val clock = FakeTick()
        val engine = TickerEngine(tickSource = clock::nanos)
        clock.tick = 0
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})

        engine.recordRun("a", 0, 2)
        engine.recordRun("a", 0, 8)

        val m = engine.metrics()["a"]!!
        assertEquals(2L, m.missedRuns)
        assertEquals(8L, m.lastRunTick)
    }

    @Test
    fun `collectDue skips subscriber whose previous run unfinished`() {
        val clock = FakeTick()
        val engine = TickerEngine(tickSource = clock::nanos)
        clock.tick = 0
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})
        engine.register(SubscriberSpec("b", intervalTicks = 2) {})

        engine.markRunning("a", true)
        val report = engine.collectDue(2)
        assertTrue(report.due.any { it.id == "b" })
        assertTrue(report.skipped.any { it.id == "a" })
        assertEquals(1L, engine.metrics()["a"]!!.skippedRuns)
        assertEquals(0L, engine.metrics()["b"]!!.skippedRuns)

        // 仍未跑完：连续到期点逐个计入 skipped
        engine.collectDue(4)
        engine.collectDue(6)
        assertEquals(3L, engine.metrics()["a"]!!.skippedRuns)

        // 跑完后恢复正常到期
        engine.markRunning("a", false)
        val after = engine.collectDue(8)
        assertTrue(after.due.any { it.id == "a" })
        assertTrue(after.skipped.isEmpty())
    }

    @Test
    fun `recordTimeout counts and advances lastRunTick`() {
        val clock = FakeTick()
        val engine = TickerEngine(tickSource = clock::nanos)
        clock.tick = 0
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})

        engine.recordTimeout("a", costMs = 1234, tick = 2)

        val m = engine.metrics()["a"]!!
        assertEquals(1L, m.timeoutCount)
        assertEquals(1234L, m.lastTimeoutMs)
        assertEquals(2L, m.lastRunTick)
        // 超时视为消耗该到期点：下一个到期点是 tick+interval
        assertFalse(engine.collectDue(3).due.any { it.id == "a" })
        assertTrue(engine.collectDue(4).due.any { it.id == "a" })

        engine.recordTimeout("a", costMs = 999, tick = 4)
        assertEquals(2L, engine.metrics()["a"]!!.timeoutCount)
        assertEquals(999L, engine.metrics()["a"]!!.lastTimeoutMs)
    }

    @Test
    fun `recordTimeout accounts missed due points`() {
        val clock = FakeTick()
        val engine = TickerEngine(tickSource = clock::nanos)
        clock.tick = 0
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})

        engine.recordTimeout("a", costMs = 1000, tick = 6)

        assertEquals(2L, engine.metrics()["a"]!!.missedRuns)
    }

    @Test
    fun `success log policy first only flips once per registration cycle`() {
        val engine = TickerEngine(tickSource = { 0L })
        engine.register(
            SubscriberSpec(
                "a",
                intervalTicks = 2,
                logPolicy = SubscriberLogPolicy(success = LogVerbosity.FIRST_ONLY, skip = LogVerbosity.FIRST_ONLY),
            ) {},
        )

        assertTrue(engine.shouldLogSuccess("a"))
        assertFalse(engine.shouldLogSuccess("a"))
        assertFalse(engine.shouldLogSuccess("a"))

        assertTrue(engine.shouldLogSkip("a"))
        assertFalse(engine.shouldLogSkip("a"))
    }

    @Test
    fun `log policy every and off`() {
        val engine = TickerEngine(tickSource = { 0L })
        engine.register(
            SubscriberSpec(
                "a",
                intervalTicks = 2,
                logPolicy = SubscriberLogPolicy(success = LogVerbosity.EVERY, skip = LogVerbosity.OFF),
            ) {},
        )

        assertTrue(engine.shouldLogSuccess("a"))
        assertTrue(engine.shouldLogSuccess("a"))
        assertFalse(engine.shouldLogSkip("a"))

        // 默认策略：全 OFF（不打流水）
        engine.unregister("a")
        engine.register(SubscriberSpec("a", intervalTicks = 2) {})
        assertFalse(engine.shouldLogSuccess("a"))
        assertFalse(engine.shouldLogSkip("a"))
    }

    @Test
    fun `first only state resets on re-registration`() {
        val engine = TickerEngine(tickSource = { 0L })
        engine.register(
            SubscriberSpec(
                "a",
                intervalTicks = 2,
                logPolicy = SubscriberLogPolicy(success = LogVerbosity.FIRST_ONLY),
            ) {},
        )
        assertTrue(engine.shouldLogSuccess("a"))
        engine.unregister("a")

        engine.register(
            SubscriberSpec(
                "a",
                intervalTicks = 2,
                logPolicy = SubscriberLogPolicy(success = LogVerbosity.FIRST_ONLY),
            ) {},
        )
        assertTrue(engine.shouldLogSuccess("a"))
    }

    @Test
    fun `fromCode parses verbosity codes with off fallback`() {
        assertEquals(LogVerbosity.OFF, LogVerbosity.fromCode("off"))
        assertEquals(LogVerbosity.EVERY, LogVerbosity.fromCode("every"))
        assertEquals(LogVerbosity.FIRST_ONLY, LogVerbosity.fromCode("first"))
        assertEquals(LogVerbosity.OFF, LogVerbosity.fromCode("garbage"))
        assertEquals(LogVerbosity.OFF, LogVerbosity.fromCode(""))
    }

    @Test
    fun `verbosity code roundtrip`() {
        for (v in LogVerbosity.entries) {
            assertEquals(v, LogVerbosity.fromCode(v.code))
        }
    }
}
