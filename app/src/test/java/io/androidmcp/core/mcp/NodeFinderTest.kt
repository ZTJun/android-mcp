package io.androidmcp.core.mcp

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeFinderTest {

    private fun node(
        id: Long,
        text: String? = null,
        contentDesc: String? = null,
        resourceId: String? = null,
        children: List<UiNode> = emptyList(),
    ) = UiNode(
        id = id,
        role = "View",
        text = text,
        contentDesc = contentDesc,
        resourceId = resourceId,
        bounds = Bounds(0, 0, 10, 10),
        children = children,
    )

    private fun tree(): UiNode = node(
        ElementRegistry.nodeId(0, "0"), "root",
        children = listOf(
            node(ElementRegistry.nodeId(0, "0/0"), "设置"),
            node(ElementRegistry.nodeId(0, "0/1"), contentDesc = "back"),
            node(ElementRegistry.nodeId(0, "0/2"), resourceId = "com.x:id/btn"),
            node(ElementRegistry.nodeId(0, "0/3"), "设置", resourceId = "com.x:id/settings"),
            node(ElementRegistry.nodeId(0, "0/4"), "其他"),
        ),
    )

    @Test
    fun `exact text match returns matching nodes`() {
        val found = NodeFinder.find(tree(), text = "设置", contentDesc = null, resourceId = null)
        assertEquals(2, found.size)
        assertTrue(found.all { it.text == "设置" })
    }

    @Test
    fun `contentDesc match`() {
        val found = NodeFinder.find(tree(), null, contentDesc = "back", resourceId = null)
        assertEquals(1, found.size)
        assertEquals("back", found[0].contentDesc)
    }

    @Test
    fun `resourceId match`() {
        val found = NodeFinder.find(tree(), null, null, resourceId = "com.x:id/btn")
        assertEquals(1, found.size)
    }

    @Test
    fun `conditions are ANDed`() {
        val found = NodeFinder.find(tree(), "设置", null, "com.x:id/settings")
        assertEquals(1, found.size)
        assertEquals("com.x:id/settings", found[0].resourceId)
    }

    @Test
    fun `no match returns empty list`() {
        assertTrue(NodeFinder.find(tree(), "不存在", null, null).isEmpty())
    }

    @Test
    fun `null root returns empty list`() {
        assertTrue(NodeFinder.find(null, "设置", null, null).isEmpty())
    }

    @Test
    fun `limit caps result count`() {
        val many = (0 until 10).map { node(ElementRegistry.nodeId(0, "1/$it"), "dup") }
        val root = node(ElementRegistry.nodeId(0, "1"), children = many)
        assertEquals(3, NodeFinder.find(root, "dup", null, null, limit = 3).size)
    }
}
