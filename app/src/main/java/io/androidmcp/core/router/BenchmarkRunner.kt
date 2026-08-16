package io.androidmcp.core.router

import android.os.SystemClock
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 对启用的通道逐操作串行压测，N=5 取中位数（ms），结果持久化。
 * 基准点位：屏幕顶部状态栏中央 (w/2, 5)——通常为惰性区域，仅用于延迟对比。
 */
class BenchmarkRunner(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
) {

    private val rounds = 5

    private val readOnlyOperations = setOf(Operation.SNAPSHOT, Operation.SCREENSHOT)

    /** 运行状态与最近一次全败标记：供 UI 订阅（切 Tab 不丢运行态） */
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _lastRunFailed = MutableStateFlow(false)
    val lastRunFailed: StateFlow<Boolean> = _lastRunFailed.asStateFlow()

    /** app 级 scope：基准运行独立于 UI 组合生命周期（切 Tab 不中断） */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** UI 手动触发入口（非阻塞）；自动基准与测试均经 [run] 内核 */
    fun start() {
        if (_running.value) return
        scope.launch {
            _running.value = true
            try {
                run()
                AppLogger.log("INFO", "Benchmark", "benchmark completed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.log("ERROR", "Benchmark", e.message ?: "failed")
            } finally {
                _running.value = false
            }
        }
    }

    /** 自动基准：仅只读操作，无副作用；结果持久化 */
    suspend fun run(): Map<Operation, Map<Channel, Long>> =
        runBenchmark(readOnlyOperations)

    /** 全量基准（9 种操作，含副作用），保留给未来 UI 手动触发（当前无入口） */
    suspend fun runFull(): Map<Operation, Map<Channel, Long>> =
        runBenchmark(Operation.entries.toSet())

    private suspend fun runBenchmark(operations: Set<Operation>): Map<Operation, Map<Channel, Long>> {
        // 串行压测并让 SCREENSHOT 先行：shizuku SNAPSHOT 的 uiautomator 会短暂顶掉 a11y 服务，
        // 并行时 a11y 截图轮次会撞上 unbound 窗口导致该通道指标缺失
        val ordered = operations.sortedBy { if (it == Operation.SCREENSHOT) 0 else 1 }
        val results = withContext(Dispatchers.IO) {
            ordered.map { op -> op to benchmarkOperation(op) }.toMap()
        }
        settings.setBenchmarkResults(results)
        _lastRunFailed.value = results.values.all { it.isEmpty() }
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
            } catch (e: CancellationException) {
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
        when (op) {
            Operation.SNAPSHOT -> router.snapshot(forced = channel)
            Operation.SCREENSHOT -> router.screenshot(forced = channel)
            Operation.TAP -> {
                val w = screenWidth(channel)
                router.tap(w / 2, 5, forced = channel)
            }
            Operation.DOUBLE_TAP -> {
                val w = screenWidth(channel)
                router.doubleTap(w / 2, 5, forced = channel)
            }
            Operation.LONG_PRESS -> {
                val w = screenWidth(channel)
                router.longPress(w / 2, 5, 300, forced = channel)
            }
            Operation.SWIPE -> {
                val w = screenWidth(channel)
                router.swipe(w / 2, 5, w / 2, 30, 100, forced = channel)
            }
            Operation.TYPE_TEXT -> router.typeText("bench", forced = channel)
            Operation.PRESS_KEY -> router.pressKey(android.view.KeyEvent.KEYCODE_VOLUME_UP, forced = channel)
            Operation.LIST_APPS -> router.listInstalledApps()
            else -> Unit
        }
    }

    /** 坐标类操作所需的屏幕宽度（惰性获取，避免只读操作额外触发快照） */
    private suspend fun screenWidth(channel: Channel): Int =
        router.snapshot(forced = channel).screen.width.takeIf { it > 0 } ?: 1080
}
