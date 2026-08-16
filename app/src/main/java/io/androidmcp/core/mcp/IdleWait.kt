package io.androidmcp.core.mcp

import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

object IdleWait {
    fun isIdle(nowMs: Long, lastPublishAtMs: Long, windowMs: Long): Boolean =
        lastPublishAtMs == 0L || nowMs - lastPublishAtMs >= windowMs

    /** 轮询直到事件静默 windowMs 或超时；返回 (idle, elapsedMs) */
    suspend fun wait(lastPublishAt: () -> Long, timeoutMs: Long, windowMs: Long): Pair<Boolean, Long> {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val now = System.currentTimeMillis()
            if (isIdle(now, lastPublishAt(), windowMs)) return true to (now - start)
            delay(50.milliseconds)
        }
        val now = System.currentTimeMillis()
        return (isIdle(now, lastPublishAt(), windowMs)) to (now - start)
    }
}
