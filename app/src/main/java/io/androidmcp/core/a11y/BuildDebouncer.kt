package io.androidmcp.core.a11y

/**
 * 防抖调度器：连续 [schedule] 重置静默窗口，窗口结束（[isDue] 判定）后只允许一次建树。
 * 纯逻辑、无 Android 依赖（JVM 可测，时钟可注入）。
 */
class BuildDebouncer(
    private val settleMs: Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private var pendingSince: Long? = null

    /** 记录一次事件；之后 200ms（[settleMs]）内到达的事件会重置静默窗口 */
    fun schedule(now: Long) {
        pendingSince = now
    }

    /**
     * 是否到点建树：最近一次 [schedule] 已过去 [settleMs] 且尚未消费。
     * 到点返回 true 且消费本次（每个静默窗口至多一次建树），后续调用返回 false 直到再次 [schedule]。
     */
    fun isDue(now: Long): Boolean {
        val since = pendingSince ?: return false
        if (now - since < settleMs) return false
        pendingSince = null
        return true
    }

    /** 清空待决状态（服务解绑/销毁时使用） */
    fun reset() {
        pendingSince = null
    }
}
