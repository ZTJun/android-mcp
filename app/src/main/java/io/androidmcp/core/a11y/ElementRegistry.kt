package io.androidmcp.core.a11y

import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 实时元素注册表：持有最近一次 UI 树快照，ID 按 (windowId, path) 哈希生成，同元素跨快照稳定。
 * 事件驱动：a11y 服务在 AccessibilityEvent 时调用 [publish]，客户端订阅 [live] 即可。
 */
class ElementRegistry {

    private val _latest = MutableStateFlow(
        Snapshot(
            screen = ScreenInfo(0, 0, 0f),
            timestamp = 0L,
        ),
    )
    val latest = _latest.asStateFlow()

    private val _version = MutableStateFlow(0L)
    val version = _version.asStateFlow()

    /** 最近一次 publish 的时间戳（墙钟 ms）；0 = 从未发布。供活性判定（事件流是否已停止） */
    @Volatile
    var lastPublishAt: Long = 0
        internal set

    /** 每次 UI 更新推送一个新快照（事件流，供 wait_for_element 订阅） */
    val live: Flow<Snapshot> = _version.map { _latest.value }.distinctUntilChanged()

    fun publish(snapshot: Snapshot) {
        _latest.value = snapshot
        _version.value = _version.value + 1
        lastPublishAt = System.currentTimeMillis()
    }

    /**
     * 活性记账：仅刷新 [lastPublishAt]，不换树、不 bump 版本（O(1)）。
     * 供高频但无需重建树的事件（如 TYPE_WINDOW_CONTENT_CHANGED）标记事件流仍活跃，
     * 避免 WaitForElement 的活性判定误判"流已停止"。
     */
    fun touch() {
        lastPublishAt = System.currentTimeMillis()
    }

    fun findNodeById(id: Long): UiNode? =
        _latest.value.root?.let { findIn(it, id) }

    companion object {
        /** 稳定 ID：windowId 高 32 位，path 哈希低 32 位 */
        fun nodeId(windowId: Int, path: String): Long =
            (windowId.toLong() shl 32) or (path.hashCode().toLong() and 0xFFFFFFFFL)

        /** 在树中按 ID 查找节点 */
        fun findIn(node: UiNode?, id: Long): UiNode? {
            if (node == null) return null
            if (node.id == id) return node
            node.children.forEach { child ->
                findIn(child, id)?.let { return it }
            }
            return null
        }
    }
}
