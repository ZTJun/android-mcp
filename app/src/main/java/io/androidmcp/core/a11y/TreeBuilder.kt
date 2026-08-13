package io.androidmcp.core.a11y

import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.UiNode

/** AccessibilityNodeInfo 的纯模型映射（可 JVM 单测） */
data class SourceNode(
    val className: String,
    val text: String?,
    val contentDesc: String?,
    val resourceId: String?,
    val clickable: Boolean,
    val focused: Boolean,
    val selected: Boolean,
    val enabled: Boolean,
    val visible: Boolean,
    val bounds: Bounds,
    val children: List<SourceNode>,
)

object TreeBuilder {
    fun build(node: SourceNode, windowId: Int, path: String = "0"): UiNode {
        val role = node.className.substringAfterLast('.')
        return UiNode(
            id = ElementRegistry.nodeId(windowId, path),
            role = role,
            text = node.text?.takeIf { it.isNotBlank() },
            contentDesc = node.contentDesc?.takeIf { it.isNotBlank() },
            resourceId = node.resourceId?.takeIf { it.isNotBlank() },
            clickable = node.clickable,
            focused = node.focused,
            selected = node.selected,
            enabled = node.enabled,
            visible = node.visible,
            bounds = node.bounds,
            children = node.children.mapIndexed { index, child ->
                build(child, windowId, "$path/$index")
            },
        )
    }
}
