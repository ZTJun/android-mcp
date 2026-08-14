package io.androidmcp.core.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A11yGuidanceTest {

    private val component = "io.androidmcp.app/io.androidmcp.core.a11y.McpAccessibilityService"

    @Test
    fun `guide when enabled list contains component and master switch on and disconnected`() {
        assertTrue(
            A11yGuidance.shouldGuide(
                enabledServicesRaw = component,
                accessibilityEnabled = true,
                connected = false,
                componentName = component,
            ),
        )
    }

    @Test
    fun `no guide when master switch off`() {
        assertFalse(
            A11yGuidance.shouldGuide(
                enabledServicesRaw = component,
                accessibilityEnabled = false,
                connected = false,
                componentName = component,
            ),
        )
    }

    @Test
    fun `no guide when component not in list`() {
        assertFalse(
            A11yGuidance.shouldGuide(
                enabledServicesRaw = "io.androidmcp.app/io.androidmcp.core.a11y.OtherService",
                accessibilityEnabled = true,
                connected = false,
                componentName = component,
            ),
        )
    }

    @Test
    fun `no guide when connected`() {
        assertFalse(
            A11yGuidance.shouldGuide(
                enabledServicesRaw = component,
                accessibilityEnabled = true,
                connected = true,
                componentName = component,
            ),
        )
    }

    @Test
    fun `guide with multiple components in list`() {
        val list = "com.a.app/com.a.app.A11yService:$component:com.b.app/com.b.app.A11yService"
        assertTrue(A11yGuidance.shouldGuide(list, true, false, component))
    }

    @Test
    fun `guide tolerates spaces around entries`() {
        val list = " $component :com.b.app/com.b.app.A11yService:  $component  "
        assertTrue(A11yGuidance.shouldGuide(list, true, false, component))
    }

    @Test
    fun `no guide for null or blank list`() {
        assertFalse(A11yGuidance.shouldGuide(null, true, false, component))
        assertFalse(A11yGuidance.shouldGuide("", true, false, component))
        assertFalse(A11yGuidance.shouldGuide("  ", true, false, component))
    }

    @Test
    fun `no guide when list has same package but different class`() {
        assertFalse(
            A11yGuidance.shouldGuide(
                enabledServicesRaw = "io.androidmcp.app/io.androidmcp.core.a11y.OtherService",
                accessibilityEnabled = true,
                connected = false,
                componentName = component,
            ),
        )
    }
}
