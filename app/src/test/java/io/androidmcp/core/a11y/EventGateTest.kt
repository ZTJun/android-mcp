package io.androidmcp.core.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventGateTest {

    @Test
    fun `window state changed is significant`() {
        assertTrue(EventGate.significant(EventGate.TYPE_WINDOW_STATE_CHANGED))
    }

    @Test
    fun `windows changed is significant`() {
        assertTrue(EventGate.significant(EventGate.TYPE_WINDOWS_CHANGED))
    }

    @Test
    fun `window content changed is not significant`() {
        assertFalse(EventGate.significant(EventGate.TYPE_WINDOW_CONTENT_CHANGED))
    }

    @Test
    fun `notification and scroll events are not significant`() {
        assertFalse(EventGate.significant(EventGate.TYPE_NOTIFICATION_STATE_CHANGED))
        assertFalse(EventGate.significant(EventGate.TYPE_VIEW_SCROLLED))
    }

    @Test
    fun `touch exploration gestures are not significant`() {
        assertFalse(EventGate.significant(EventGate.TYPE_TOUCH_EXPLORATION_GESTURE_START))
    }

    @Test
    fun `unknown event types are not significant`() {
        assertFalse(EventGate.significant(0))
        assertFalse(EventGate.significant(-1))
        assertFalse(EventGate.significant(Int.MAX_VALUE))
    }

    @Test
    fun `self package events do not build`() {
        assertFalse(EventGate.shouldBuild(packageName = "io.androidmcp.app", selfPackage = "io.androidmcp.app"))
    }

    @Test
    fun `other package events build`() {
        assertTrue(EventGate.shouldBuild(packageName = "com.android.settings", selfPackage = "io.androidmcp.app"))
    }

    @Test
    fun `null event package builds conservatively`() {
        assertTrue(EventGate.shouldBuild(packageName = null, selfPackage = "io.androidmcp.app"))
    }

    @Test
    fun `null self package builds conservatively`() {
        assertTrue(EventGate.shouldBuild(packageName = "io.androidmcp.app", selfPackage = null))
    }
}
