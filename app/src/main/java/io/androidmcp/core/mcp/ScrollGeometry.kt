package io.androidmcp.core.mcp

data class ScrollPlan(val x1: Int, val y1: Int, val x2: Int, val y2: Int)

object ScrollGeometry {
    fun compute(width: Int, height: Int, direction: String, ratio: Float): ScrollPlan {
        val cx = width / 2
        val cy = height / 2
        val span = (height * ratio).toInt().coerceAtLeast(1)
        val hspan = (width * ratio).toInt().coerceAtLeast(1)
        return when (direction) {
            "up" -> ScrollPlan(cx, cy + span / 2, cx, cy - span / 2)
            "down" -> ScrollPlan(cx, cy - span / 2, cx, cy + span / 2)
            "left" -> ScrollPlan(cx + hspan / 2, cy, cx - hspan / 2, cy)
            "right" -> ScrollPlan(cx - hspan / 2, cy, cx + hspan / 2, cy)
            else -> throw IllegalArgumentException("direction 需为 up/down/left/right")
        }
    }
}
