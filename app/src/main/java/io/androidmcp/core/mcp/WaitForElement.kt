package io.androidmcp.core.mcp

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.ChannelRouter

object WaitForElement {
    suspend fun wait(
        router: ChannelRouter,
        registry: ElementRegistry,
        text: String?,
        desc: String?,
        resId: String?,
        appear: Boolean,
        timeoutMs: Long,
    ): Pair<Boolean, UiNode?> {
        // Task 23 完整实现（事件驱动等待）
        return false to null
    }
}
