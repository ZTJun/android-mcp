package io.androidmcp.core.mcp

import io.androidmcp.core.model.UiNode

object NodeFinder {
    fun find(
        root: UiNode?,
        text: String?, contentDesc: String?, resourceId: String?,
        limit: Int = 50,
    ): List<UiNode> {
        val out = ArrayList<UiNode>()
        fun walk(node: UiNode) {
            if (out.size >= limit) return
            if ((text == null || node.text == text) &&
                (contentDesc == null || node.contentDesc == contentDesc) &&
                (resourceId == null || node.resourceId == resourceId)
            ) out.add(node)
            node.children.forEach { walk(it) }
        }
        root?.let { walk(it) }
        return out
    }
}
