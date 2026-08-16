package io.androidmcp.core.mcp

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.ChannelRouter
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull

object WaitForElement {

    fun matches(node: UiNode, text: String?, desc: String?, resId: String?): Boolean {
        if (text != null && node.text != text) return false
        if (desc != null && node.contentDesc != desc) return false
        if (resId != null && node.resourceId != resId) return false
        return true
    }

    fun anyMatch(root: UiNode?, text: String?, desc: String?, resId: String?): UiNode? {
        if (root == null) return null
        if (matches(root, text, desc, resId)) return root
        root.children.forEach { child ->
            anyMatch(child, text, desc, resId)?.let { return it }
        }
        return null
    }

    /**
     * 订阅 a11y 事件流等待条件成立；事件阶段只占用 timeoutMs 的一部分预算，
     * 末尾始终预留轮询兜底窗口（a11y 事件停流/漏发时由快照补查），总量封顶于 timeoutMs。
     * a11y 从未发布过事件或事件流已停止（超过 [STALE_MS] 无 publish）时全程轮询 snapshot。
     */
    suspend fun wait(
        router: ChannelRouter,
        registry: ElementRegistry,
        text: String?,
        desc: String?,
        resId: String?,
        appear: Boolean,
        timeoutMs: Long,
    ): Pair<Boolean, UiNode?> {
        val matchesSnapshot: (UiNode?) -> UiNode? = { root ->
            val node = anyMatch(root, text, desc, resId)
            if (appear) node else if (node == null) MARKER else null
        }

        val deadline = System.currentTimeMillis() + timeoutMs

        // 事件流活性判定：最近 publish 超过 STALE_MS 视为流已停止（如 a11y 崩溃），整段退化为轮询
        val now = System.currentTimeMillis()
        val streamAlive = registry.version.value > 0 && now - registry.lastPublishAt < STALE_MS

        // 预留末尾轮询预算：事件阶段 = timeoutMs - reserve，轮询阶段复用同一 deadline
        val reserve = minOf(1000L, timeoutMs / 2)
        val eventBudget = if (streamAlive) timeoutMs - reserve else 0
        val eventDriven = if (streamAlive && eventBudget > 0) {
            withTimeoutOrNull(eventBudget.milliseconds) {
                registry.live
                    .filter { it.timestamp > 0 }
                    .mapNotNull { matchesSnapshot(it.root) }
                    .first()
            }
        } else null
        if (eventDriven != null) {
            return if (appear) true to eventDriven else true to null
        }

        // 事件阶段未命中（预算耗尽/无事件流）→ 轮询兜底，不越过 deadline
        while (System.currentTimeMillis() < deadline) {
            val snap = try {
                router.snapshot(forced = null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val node = snap?.root?.let { matchesSnapshot(it) }
            if (node != null) return if (appear) true to node else true to null
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) break
            delay(minOf(500, left).milliseconds)
        }
        return false to null
    }
}

/** 内部占位：消失条件命中时表示"元素已消失" */
private val MARKER = UiNode(
    id = Long.MIN_VALUE,
    role = "MARKER",
    bounds = Bounds(0, 0, 0, 0),
)

/** 事件流活性阈值：超过该时长无 publish 即视为流停止（5s，远大于事件合并周期 100ms） */
private const val STALE_MS = 5_000L
