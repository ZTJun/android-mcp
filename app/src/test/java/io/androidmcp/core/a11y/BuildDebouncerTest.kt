package io.androidmcp.core.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildDebouncerTest {

    private class FakeClock {
        var now: Long = 0L
        val clock: () -> Long = { now }
    }

    @Test
    fun `not due before settle window elapses`() {
        val clock = FakeClock()
        val debouncer = BuildDebouncer(settleMs = 200, clock = clock.clock)
        clock.now = 1_000
        debouncer.schedule(clock.now)
        clock.now = 1_199
        assertFalse(debouncer.isDue(clock.now))
        clock.now = 1_200
        assertTrue(debouncer.isDue(clock.now))
    }

    @Test
    fun `repeated schedule resets settle window`() {
        val clock = FakeClock()
        val debouncer = BuildDebouncer(settleMs = 200, clock = clock.clock)
        clock.now = 1_000
        debouncer.schedule(clock.now)
        clock.now = 1_100
        debouncer.schedule(clock.now)
        clock.now = 1_150
        debouncer.schedule(clock.now)
        clock.now = 1_300
        assertFalse(debouncer.isDue(clock.now))
        clock.now = 1_350
        assertTrue(debouncer.isDue(clock.now))
    }

    @Test
    fun `due fires only once per settle window`() {
        val clock = FakeClock()
        val debouncer = BuildDebouncer(settleMs = 200, clock = clock.clock)
        clock.now = 1_000
        debouncer.schedule(clock.now)
        clock.now = 1_250
        assertTrue(debouncer.isDue(clock.now))
        clock.now = 1_300
        assertFalse(debouncer.isDue(clock.now))
        clock.now = 1_500
        assertFalse(debouncer.isDue(clock.now))
    }

    @Test
    fun `schedule after consumed window re-arms`() {
        val clock = FakeClock()
        val debouncer = BuildDebouncer(settleMs = 200, clock = clock.clock)
        clock.now = 1_000
        debouncer.schedule(clock.now)
        clock.now = 1_250
        assertTrue(debouncer.isDue(clock.now))
        clock.now = 1_500
        debouncer.schedule(clock.now)
        clock.now = 1_650
        assertFalse(debouncer.isDue(clock.now))
        clock.now = 1_700
        assertTrue(debouncer.isDue(clock.now))
    }

    @Test
    fun `reset clears pending schedule`() {
        val clock = FakeClock()
        val debouncer = BuildDebouncer(settleMs = 200, clock = clock.clock)
        clock.now = 1_000
        debouncer.schedule(clock.now)
        debouncer.reset()
        clock.now = 9_999
        assertFalse(debouncer.isDue(clock.now))
    }

    @Test
    fun `no schedule means never due`() {
        val clock = FakeClock()
        val debouncer = BuildDebouncer(settleMs = 200, clock = clock.clock)
        clock.now = 5_000
        assertFalse(debouncer.isDue(clock.now))
        debouncer.reset()
        assertFalse(debouncer.isDue(clock.now))
    }
}
