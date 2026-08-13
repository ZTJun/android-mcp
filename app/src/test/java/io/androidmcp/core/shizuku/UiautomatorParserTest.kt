package io.androidmcp.core.shizuku

import io.androidmcp.core.model.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UiautomatorParserTest {

    private val fixture = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
<node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="false" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[0,0][1080,2400]">
  <node index="0" text="设置" resource-id="android:id/content" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="false" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[36,80][180,200]"/>
  <node index="1" text="Wi-Fi" resource-id="com.android.settings:id/title" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="true" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[180,300][420,380]"/>
</node>
</hierarchy>"""

    @Test
    fun `parse extracts nodes with attributes and bounds`() {
        val root = UiautomatorParser.parse(fixture)
        assertNotNull(root)
        assertEquals("FrameLayout", root!!.role)
        assertEquals(2, root.children.size)
        val wifi = root.children[1]
        assertEquals("Wi-Fi", wifi.text)
        assertEquals("com.android.settings:id/title", wifi.resourceId)
        assertEquals(true, wifi.clickable)
        assertEquals(Bounds(180, 300, 420, 380), wifi.bounds)
    }

    @Test
    fun `parse assigns stable path-based ids`() {
        val root = UiautomatorParser.parse(fixture)!!
        assertEquals(
            io.androidmcp.core.a11y.ElementRegistry.nodeId(0, "0/1"),
            root.children[1].id,
        )
    }

    @Test
    fun `parse handles empty and malformed input`() {
        assertNull(UiautomatorParser.parse(""))
        assertNull(UiautomatorParser.parse("<hierarchy></hierarchy>"))
    }
}
