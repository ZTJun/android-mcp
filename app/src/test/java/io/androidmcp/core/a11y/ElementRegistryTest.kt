package io.androidmcp.core.a11y

import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementRegistryTest {

    private fun button(id: Long, bounds: Bounds) = UiNode(
        id = id, role = "Button", bounds = bounds,
    )

    private fun tree(): UiNode {
        val root = UiNode(
            id = ElementRegistry.nodeId(0, "0"),
            role = "FrameLayout",
            bounds = Bounds(0, 0, 1080, 2400),
            children = listOf(
                button(ElementRegistry.nodeId(0, "0/0"), Bounds(280, 450, 720, 530)),
                button(ElementRegistry.nodeId(0, "0/1"), Bounds(280, 600, 720, 680)),
            ),
        )
        return root
    }

    @Test
    fun `nodeId is stable for same path and differs for different path`() {
        assertEquals(ElementRegistry.nodeId(0, "0/2/1"), ElementRegistry.nodeId(0, "0/2/1"))
        assertEquals(ElementRegistry.nodeId(7, "0/2"), ElementRegistry.nodeId(7, "0/2"))
        assertNotEquals(ElementRegistry.nodeId(0, "0/1"), ElementRegistry.nodeId(0, "0/2"))
        assertNotEquals(ElementRegistry.nodeId(0, "0/1"), ElementRegistry.nodeId(1, "0/1"))
    }

    @Test
    fun `findIn locates node by id`() {
        val target = ElementRegistry.nodeId(0, "0/0")
        val found = ElementRegistry.findIn(tree(), target)
        assertNotNull(found)
        assertEquals(Bounds(280, 450, 720, 530), found!!.bounds)
        assertNull(ElementRegistry.findIn(tree(), 99999L))
    }

    @Test
    fun `update publishes snapshot and bumps version`() {
        val registry = ElementRegistry()
        assertEquals(0L, registry.version.value)
        registry.publish(
            Snapshot(
                packageName = "com.x",
                activity = "A",
                screen = ScreenInfo(1080, 2400, 3f),
                timestamp = 1L,
                root = tree(),
            ),
        )
        assertEquals(1L, registry.version.value)
        assertEquals("com.x", registry.latest.value.packageName)
    }

    @Test
    fun `touch refreshes liveness without republishing tree`() {
        val registry = ElementRegistry()
        registry.publish(
            Snapshot(
                packageName = "com.x",
                screen = ScreenInfo(1080, 2400, 3f),
                timestamp = 1L,
                root = tree(),
            ),
        )
        val livenessBefore = registry.lastPublishAt
        val versionBefore = registry.version.value
        val treeBefore = registry.latest.value
        registry.touch()
        assertTrue(registry.lastPublishAt >= livenessBefore)
        assertEquals(versionBefore, registry.version.value)
        assertEquals(treeBefore, registry.latest.value)
    }

    @Test
    fun `touch on empty registry keeps latest snapshot untouched`() {
        val registry = ElementRegistry()
        val latestBefore = registry.latest.value
        assertEquals(0L, registry.lastPublishAt)
        registry.touch()
        assertEquals(latestBefore, registry.latest.value)
        assertEquals(0L, registry.version.value)
    }
}
