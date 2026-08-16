package io.androidmcp.core.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A11yStatusTest {

    private val component = "io.androidmcp.app/io.androidmcp.core.a11y.McpAccessibilityService"
    private val other = "com.other/com.other.Service"

    @Test
    fun `connected wins regardless of system settings`() {
        assertEquals(
            A11yStatus.CONNECTED,
            A11yGuidance.derive(null, false, connected = true, componentName = component),
        )
    }

    @Test
    fun `system master switch off means disabled`() {
        assertEquals(
            A11yStatus.DISABLED,
            A11yGuidance.derive(null, accessibilityEnabled = false, connected = false, componentName = component),
        )
    }

    @Test
    fun `enabled and listed but not connected means enabled disconnected`() {
        assertEquals(
            A11yStatus.ENABLED_DISCONNECTED,
            A11yGuidance.derive(component, accessibilityEnabled = true, connected = false, componentName = component),
        )
        assertEquals(
            A11yStatus.ENABLED_DISCONNECTED,
            A11yGuidance.derive(
                "$other:$component",
                accessibilityEnabled = true,
                connected = false,
                componentName = component,
            ),
        )
    }

    @Test
    fun `enabled but component missing from list means disabled`() {
        assertEquals(
            A11yStatus.DISABLED,
            A11yGuidance.derive(other, accessibilityEnabled = true, connected = false, componentName = component),
        )
        assertEquals(
            A11yStatus.DISABLED,
            A11yGuidance.derive("", accessibilityEnabled = true, connected = false, componentName = component),
        )
        assertEquals(
            A11yStatus.DISABLED,
            A11yGuidance.derive("  ", accessibilityEnabled = true, connected = false, componentName = component),
        )
    }

    @Test
    fun `shouldGuide equals enabled disconnected`() {
        assertTrue(A11yGuidance.shouldGuide(component, true, false, component))
        assertFalse(A11yGuidance.shouldGuide(component, true, true, component))
        assertFalse(A11yGuidance.shouldGuide(component, false, false, component))
        assertFalse(A11yGuidance.shouldGuide(other, true, false, component))
    }
}
