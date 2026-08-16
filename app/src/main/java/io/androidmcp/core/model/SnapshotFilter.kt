package io.androidmcp.core.model

object SnapshotFilter {
    fun filter(snapshot: Snapshot, focusedOnly: Boolean, depthLimit: Int): Snapshot {
        if (!focusedOnly && depthLimit <= 0) return snapshot
        val root = snapshot.root ?: return snapshot
        val newRoot = if (focusedOnly) focusedChain(root) else root
        return snapshot.copy(root = newRoot?.let { limitDepth(it, if (depthLimit > 0) depthLimit else Int.MAX_VALUE) })
    }

    /** 保留 根→focused 的路径（每层仅 focused 分支）+ focused 节点完整子树；无 focused 返回 null */
    fun focusedChain(node: UiNode): UiNode? {
        if (node.focused) return node
        for (child in node.children) {
            focusedChain(child)?.let { return node.copy(children = listOf(it), focused = true) }
        }
        return null
    }

    private fun limitDepth(node: UiNode, remaining: Int): UiNode =
        if (remaining <= 0) node.copy(children = emptyList())
        else node.copy(children = node.children.map { limitDepth(it, remaining - 1) })
}
