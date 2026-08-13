package io.androidmcp.core.a11y

import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import kotlinx.coroutines.flow.MutableStateFlow

class ElementRegistry {
    val latest = MutableStateFlow(
        Snapshot(screen = ScreenInfo(0, 0, 0f), timestamp = 0),
    )
}
