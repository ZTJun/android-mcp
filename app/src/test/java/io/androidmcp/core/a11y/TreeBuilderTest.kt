package io.androidmcp.core.a11y

import io.androidmcp.core.model.Bounds
import org.junit.Assert.assertEquals
import org.junit.Test

class TreeBuilderTest {
    @Test
    fun `build maps source tree with stable ids`() {
        val source = SourceNode(
            className = "android.widget.FrameLayout",
            text = null,
            contentDesc = null,
            resourceId = "content",
            clickable = false,
            focused = false,
            selected = false,
            enabled = true,
            visible = true,
            bounds = Bounds(0, 0, 1080, 2400),
            children = listOf(
                SourceNode(
                    className = "android.widget.Button",
                    text = "发送",
                    contentDesc = null,
                    resourceId = "com.x:id/btn",
                    clickable = true,
                    focused = false,
                    selected = false,
                    enabled = true,
                    visible = true,
                    bounds = Bounds(280, 450, 720, 530),
                    children = emptyList(),
                ),
            ),
        )
        val root = TreeBuilder.build(source, windowId = 0)
        assertEquals("FrameLayout", root.role)
        val btn = root.children.single()
        assertEquals("Button", btn.role)
        assertEquals("发送", btn.text)
        assertEquals("com.x:id/btn", btn.resourceId)
        assertEquals(ElementRegistry.nodeId(0, "0/0"), btn.id)
    }

    @Test
    fun `role strips package prefix`() {
        val src = SourceNode(
            className = "android.widget.TextView",
            text = null,
            contentDesc = null,
            resourceId = null,
            clickable = false,
            focused = false,
            selected = false,
            enabled = true,
            visible = true,
            bounds = Bounds(0, 0, 1, 1),
            children = emptyList(),
        )
        assertEquals("TextView", TreeBuilder.build(src, 0).role)
    }
}
