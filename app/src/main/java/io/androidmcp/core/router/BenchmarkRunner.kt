package io.androidmcp.core.router

import android.os.SystemClock
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * 对启用的通道逐操作并行压测，N=5 取中位数（ms），结果持久化。
 * 基准点位：屏幕顶部状态栏中央 (w/2, 5)——通常为惰性区域，仅用于延迟对比。
 */
class BenchmarkRunner(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
) {

    private val rounds = 5

    suspend fun run(): Map<Operation, Map<Channel, Long>> {
        val results = withContext(Dispatchers.IO) {
            coroutineScope {
                Operation.entries.map { op ->
                    async { op to benchmarkOperation(op) }
                }.awaitAll().toMap()
            }
        }
        settings.setBenchmarkResults(results)
        val summary = results.mapNotNull { (op, byCh) ->
            byCh.entries.joinToString { (ch, ms) -> "${ch.name}=${ms}ms" }
                .takeIf { it.isNotBlank() }?.let { "${op.name}: $it" }
        }
        AppLogger.log("INFO", "Benchmark", "completed: ${summary.joinToString("; ")}")
        return results
    }

    private suspend fun benchmarkOperation(op: Operation): Map<Channel, Long> {
        val enabled = settings.enabledChannels(op)
        return enabled.mapNotNull { channel ->
            measureMedian(op, channel)?.let { channel to it }
        }.toMap()
    }

    private suspend fun measureMedian(op: Operation, channel: Channel): Long? {
        val times = mutableListOf<Long>()
        repeat(rounds) {
            try {
                val t0 = SystemClock.elapsedRealtime()
                runBenchOp(op, channel)
                times += SystemClock.elapsedRealtime() - t0
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.log("WARN", "Benchmark", "${op.name}/${channel.name} 失败: ${e.message}")
                return null
            }
        }
        times.sort()
        return times[times.size / 2]
    }

    private suspend fun runBenchOp(op: Operation, channel: Channel) {
        val screen = router.snapshot(forced = channel).screen
        val w = if (screen.width > 0) screen.width else 1080
        when (op) {
            Operation.SNAPSHOT -> router.snapshot(forced = channel)
            Operation.SCREENSHOT -> router.screenshot(forced = channel)
            Operation.TAP -> router.tap(w / 2, 5, forced = channel)
            Operation.DOUBLE_TAP -> router.doubleTap(w / 2, 5, forced = channel)
            Operation.LONG_PRESS -> router.longPress(w / 2, 5, 300, forced = channel)
            Operation.SWIPE -> router.swipe(w / 2, 5, w / 2, 30, 100, forced = channel)
            Operation.TYPE_TEXT -> router.typeText("bench", forced = channel)
            Operation.PRESS_KEY -> router.pressKey(android.view.KeyEvent.KEYCODE_VOLUME_UP, forced = channel)
            Operation.LIST_APPS -> router.listInstalledApps()
        }
    }
}
