package io.androidmcp.core.watchdog

import io.androidmcp.core.tick.SubscriberMetrics

data class Verdict(
    val stalled: Boolean,
    val stalledSubscribers: List<String>,
    val reason: String,
)

class WatchDogPolicy(
    private val stallTicks: Long = 500,   // 100Hz 下 = 5s
) {
    fun evaluate(metrics: Map<String, SubscriberMetrics>, currentTick: Long): Verdict {
        val stalled = metrics.filter { (_, m) ->
            m.lastRunTick > 0 && currentTick - m.lastRunTick > stallTicks
        }
        return if (stalled.isEmpty()) Verdict(false, emptyList(), "")
        else Verdict(true, stalled.keys.sorted(), "subscribers stalled > ${stallTicks / 100}s: ${stalled.keys}")
    }
}
