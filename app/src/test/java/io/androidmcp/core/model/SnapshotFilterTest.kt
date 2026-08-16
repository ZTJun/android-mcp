package io.androidmcp.core.model

import io.androidmcp.core.a11y.ElementRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotFilterTest {

    private fun node(
        id: Long,
        text: String? = null,
        focused: Boolean = false,
        children: List<UiNode> = emptyList(),
    ) = UiNode(
        id = id,
        role = "View",
        text = text,
        bounds = Bounds(0, 0, 100, 100),
        focused = focused,
        children = children,
    )

    /** root(0) → a(1) → b(2, focused) → c(3)；root 另有 sibling(4)，a 另有 other(5) */
    private fun tree(): UiNode {
        val b = node(
            ElementRegistry.nodeId(0, "0/0/0"), "b", focused = true,
            children = listOf(node(ElementRegistry.nodeId(0, "0/0/0/0"), "c")),
        )
        val a = node(
            ElementRegistry.nodeId(0, "0/0"), "a",
            children = listOf(b, node(ElementRegistry.nodeId(0, "0/0/1"), "other")),
        )
        return node(
            ElementRegistry.nodeId(0, "0"), "root",
            children = listOf(a, node(ElementRegistry.nodeId(0, "0/1"), "sibling")),
        )
    }

    private fun snap(root: UiNode?) = Snapshot(
        packageName = "com.x",
        activity = "A",
        screen = ScreenInfo(1080, 2400, 3f),
        timestamp = 1L,
        root = root,
    )

    @Test
    fun `focusedOnly keeps root to focused chain without sibling branches`() {
        val result = SnapshotFilter.filter(snap(tree()), focusedOnly = true, depthLimit = 0)
        val root = result.root
        assertNotNull(root)
        val a = root!!.children.single()
        assertEquals("a", a.text)
        val b = a.children.single()
        assertEquals("b", b.text)
        assertTrue(b.focused)
        assertEquals("c", b.children.single().text)
        assertTrue("祖先节点应标记 focused", root.focused)
        assertTrue("祖先节点应标记 focused", a.focused)
    }

    @Test
    fun `focusedOnly with no focused node yields null root`() {
        val root = node(
            ElementRegistry.nodeId(0, "0"), "root",
            children = listOf(node(ElementRegistry.nodeId(0, "0/0"), "plain")),
        )
        val result = SnapshotFilter.filter(snap(root), focusedOnly = true, depthLimit = 0)
        assertNull(result.root)
    }

    @Test
    fun `depthLimit keeps chain down to limit and strips deeper children`() {
        // 代码语义：depthLimit=2 → b 保留但无 children；depthLimit=1 → b 被剪除（仅 root+直接子层）
        val deep = SnapshotFilter.filter(snap(tree()), focusedOnly = false, depthLimit = 2)
        val a2 = deep.root!!.children.single { it.text == "a" }
        val b2 = a2.children.single { it.text == "b" }
        assertEquals(0, b2.children.size)

        val shallow = SnapshotFilter.filter(snap(tree()), focusedOnly = false, depthLimit = 1)
        val a1 = shallow.root!!.children.single { it.text == "a" }
        assertEquals(0, a1.children.size)
    }

    @Test
    fun `depthLimit zero returns snapshot unchanged`() {
        val original = snap(tree())
        assertSame(original, SnapshotFilter.filter(original, focusedOnly = false, depthLimit = 0))
    }

    @Test
    fun `focusedOnly combined with depthLimit applies chain then depth prune`() {
        val result = SnapshotFilter.filter(snap(tree()), focusedOnly = true, depthLimit = 1)
        val root = result.root!!
        val a = root.children.single()
        assertEquals(0, a.children.size)
    }

    @Test
    fun `null root snapshot returned unchanged`() {
        val original = snap(null)
        assertSame(original, SnapshotFilter.filter(original, focusedOnly = true, depthLimit = 5))
    }
}
