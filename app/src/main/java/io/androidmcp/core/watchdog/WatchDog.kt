package io.androidmcp.core.watchdog

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.tick.SubscriberMetrics
import io.androidmcp.core.tick.UiTicker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 全局失速看门狗：作为 UiTicker 订阅者（1000 ticks = 10s）周期评估全部订阅者 metrics。
 * 连续 3 轮失速且重启开关开启时触发 onRestart；重启失败只记日志，不影响 ticker。
 */
class WatchDog(
    private val policy: WatchDogPolicy = WatchDogPolicy(),
    private val restartEnabled: suspend () -> Boolean = { false },
    private val onRestart: (suspend () -> Unit)? = null,
) {
    private val _stalled = MutableStateFlow(false)
    val stalled: StateFlow<Boolean> = _stalled.asStateFlow()
    private val _stallCount = MutableStateFlow(0)
    val stallCount: StateFlow<Int> = _stallCount.asStateFlow()

    private var consecutiveStalled = 0

    suspend fun tick(currentTick: Long) {
        // 过滤两类条目不参与失速评估：
        // 1) 自身：metrics 在订阅者执行后异步合并，watchdog 的 lastRunTick 恒落后一轮
        //    （1000 ticks > 阈值），包含自身会每轮必然误判、每 3 轮误重启；
        // 2) 僵尸：已注销订阅者的最后指标被 UiTicker 保留（调试页展示用），
        //    lastRunTick 冻结会永久误判失速。
        val live = liveMetrics(UiTicker.metrics.value, UiTicker::isRegistered)
        val verdict = policy.evaluate(live, currentTick)
        if (verdict.stalled) {
            consecutiveStalled++
            if (consecutiveStalled == 1 || consecutiveStalled % 6 == 0) {
                AppLogger.log("ERROR", "WatchDog", "stall detected (${consecutiveStalled}): ${verdict.reason}")
            }
            maybeRestart()
            _stalled.value = true
            _stallCount.value++
        } else {
            consecutiveStalled = 0
            _stalled.value = false
        }
    }

    private suspend fun maybeRestart() {
        if (consecutiveStalled < 3 || onRestart == null) return
        try {
            if (!restartEnabled()) return
            AppLogger.log("WARN", "WatchDog", "restarting server after $consecutiveStalled consecutive stalls")
            onRestart()
            consecutiveStalled = 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.log("ERROR", "WatchDog", "restart failed: ${e.message}")
        }
    }

    companion object {
        /** watch 自身在 UiTicker 的注册 id（评估时排除，见 tick 注释） */
        const val SELF_ID = "watchdog"

        /**
         * 失速评估输入过滤（纯函数，JVM 可测）：剔除 watchdog 自身与已注销订阅者的
         * 僵尸指标快照；物化为新 map，避免懒视图下评估期间注销导致的语义漂移。
         */
        fun liveMetrics(
            metrics: Map<String, SubscriberMetrics>,
            isRegistered: (String) -> Boolean,
        ): Map<String, SubscriberMetrics> {
            val live = LinkedHashMap<String, SubscriberMetrics>()
            for ((id, m) in metrics) {
                if (id != SELF_ID && isRegistered(id)) live[id] = m
            }
            return live
        }
    }
}
