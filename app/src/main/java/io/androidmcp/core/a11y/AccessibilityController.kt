package io.androidmcp.core.a11y

import kotlinx.coroutines.flow.MutableStateFlow

class AccessibilityController(registry: ElementRegistry) {
    val connected = MutableStateFlow(false)
}
