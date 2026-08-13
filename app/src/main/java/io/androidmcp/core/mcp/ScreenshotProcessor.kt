package io.androidmcp.core.mcp

import io.androidmcp.core.model.Snapshot

object ScreenshotProcessor {
    var lastSize: Pair<Int, Int>? = null
        private set

    fun process(png: ByteArray, snapshot: Snapshot?, annotated: Boolean, scale: Int): ByteArray {
        // Task 23 完整实现（缩放 + 编号标注）
        return png
    }
}
