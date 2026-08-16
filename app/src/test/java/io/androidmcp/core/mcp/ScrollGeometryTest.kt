package io.androidmcp.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollGeometryTest {

    @Test
    fun `up scroll spans full ratio vertically and stays centered`() {
        val plan = ScrollGeometry.compute(width = 1080, height = 2400, direction = "up", ratio = 0.6f)
        assertEquals(540, plan.x1)
        assertEquals(540, plan.x2)
        assertTrue("上滑应 y1 > y2（自下而上）", plan.y1 > plan.y2)
        assertEquals(1440, plan.y1 - plan.y2)
        assertEquals(1200, (plan.y1 + plan.y2) / 2)
    }

    @Test
    fun `down scroll is mirror of up`() {
        val plan = ScrollGeometry.compute(1080, 2400, "down", 0.6f)
        assertEquals(540, plan.x1)
        assertEquals(540, plan.x2)
        assertTrue("下滑应 y1 < y2（自上而下）", plan.y1 < plan.y2)
        assertEquals(1440, plan.y2 - plan.y1)
        assertEquals(1200, (plan.y1 + plan.y2) / 2)
    }

    @Test
    fun `left scroll spans full ratio horizontally and stays centered`() {
        val plan = ScrollGeometry.compute(1080, 2400, "left", 0.6f)
        assertEquals(1200, plan.y1)
        assertEquals(1200, plan.y2)
        assertTrue("左滑应 x1 > x2（自右向左）", plan.x1 > plan.x2)
        assertEquals(648, plan.x1 - plan.x2)
        assertEquals(540, (plan.x1 + plan.x2) / 2)
    }

    @Test
    fun `right scroll is mirror of left`() {
        val plan = ScrollGeometry.compute(1080, 2400, "right", 0.6f)
        assertEquals(1200, plan.y1)
        assertEquals(1200, plan.y2)
        assertTrue("右滑应 x1 < x2（自左向右）", plan.x1 < plan.x2)
        assertEquals(648, plan.x2 - plan.x1)
        assertEquals(540, (plan.x1 + plan.x2) / 2)
    }

    @Test
    fun `illegal direction throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScrollGeometry.compute(1080, 2400, "diagonal", 0.6f)
        }
    }
}
