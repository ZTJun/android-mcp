package io.androidmcp.core.tick

import io.androidmcp.core.log.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

enum class LogVerbosity {
    OFF,
    EVERY,
    FIRST_ONLY;

    val code: String
        get() = when (this) {
            OFF -> "off"
            EVERY -> "every"
            FIRST_ONLY -> "first"
        }

    companion object {
        fun fromCode(code: String): LogVerbosity = when (code) {
            "every" -> EVERY
            "first" -> FIRST_ONLY
            else -> OFF
        }
    }
}

data class SubscriberLogPolicy(
    val success: LogVerbosity = LogVerbosity.OFF,
    val skip: LogVerbosity = LogVerbosity.OFF,
)

data class SubscriberSpec(
    val id: String,
    val intervalTicks: Long,
    val logPolicy: SubscriberLogPolicy = SubscriberLogPolicy(),
    val block: suspend (tickIndex: Long) -> Unit,
)

data class SubscriberMetrics(
    val lastCostMs: Long,
    val lastRunTick: Long,
    val missedRuns: Long,
    val lastStallMs: Long,
    val timeoutCount: Long,
    val lastTimeoutMs: Long,
    val skippedRuns: Long,
)

/** 到期收集结果：due = 可执行；skipped = 已到期但上一轮仍在跑（本轮跳过） */
data class DueReport(
    val due: List<SubscriberSpec>,
    val skipped: List<SubscriberSpec>,
) {
    val isEmpty: Boolean get() = due.isEmpty() && skipped.isEmpty()
}

/**
 * 纯逻辑 tick 引擎（JVM 可测，不依赖协程/Android）。
 * tick 序号 = [tickSource]（默认 System.nanoTime） / [tickNanos]。
 * 订阅簿记在 ConcurrentHashMap：注册线程与循环线程可并发。
 *
 * 两种"错过"口径分开记账：
 * - [SubscriberMetrics.missedRuns]：两次实际执行之间被跳过的到期点（循环太忙/订阅者太慢的静态缺口）
 * - [SubscriberMetrics.skippedRuns]：到期时上一轮执行尚未结束（并发跳过，逐 tick 判定）
 */
class TickerEngine(
    val tickNanos: Long = DEFAULT_TICK_NANOS,
    private val tickSource: () -> Long = System::nanoTime,
) {
    private class Slot(val spec: SubscriberSpec) {
        @Volatile var lastRunTick: Long = 0
        @Volatile var lastCostMs: Long = 0
        @Volatile var missedRuns: Long = 0
        @Volatile var lastStallMs: Long = 0
        val running = AtomicBoolean(false)
        val firstSuccessLogged = AtomicBoolean(false)
        val skipLoggedOnce = AtomicBoolean(false)
        val skipLogged = AtomicBoolean(false)
        val failLogAtNanos = AtomicLong(0)
        val timeoutCount = AtomicLong(0)
        @Volatile var lastTimeoutMs: Long = 0
        val skippedRuns = AtomicLong(0)
    }

    private val slots = ConcurrentHashMap<String, Slot>()

    fun currentTick(): Long = tickSource() / tickNanos

    /**
     * 重复 id 抛 IllegalArgumentException：id 是各调用点的常量，
     * 冲突意味着重复注册 bug（如 DisposableEffect 未正确注销），fail-fast 优先于静默替换。
     */
    fun register(spec: SubscriberSpec) {
        require(spec.intervalTicks > 0) { "intervalTicks must be positive: ${spec.id}" }
        val slot = Slot(spec).apply { lastRunTick = currentTick() }
        if (slots.putIfAbsent(spec.id, slot) != null) {
            throw IllegalArgumentException("subscriber already registered: ${spec.id}")
        }
    }

    fun unregister(id: String): Boolean = slots.remove(id) != null

    val subscriberCount: Int get() = slots.size

    /**
     * 距上次执行满 intervalTicks 即到期；新注册者以注册时刻为基准。
     * 到期的同时若上一轮仍在跑（running=true），本轮跳过：skippedRuns++ 并计入 skipped。
     */
    fun collectDue(tick: Long): DueReport {
        if (slots.isEmpty()) return DueReport(emptyList(), emptyList())
        val due = ArrayList<SubscriberSpec>(slots.size)
        val skipped = ArrayList<SubscriberSpec>(slots.size)
        slots.forEach { (_, slot) ->
            if (tick - slot.lastRunTick >= slot.spec.intervalTicks) {
                if (slot.running.get()) {
                    slot.skippedRuns.incrementAndGet()
                    skipped.add(slot.spec)
                } else {
                    due.add(slot.spec)
                }
            }
        }
        return DueReport(due, skipped)
    }

    /** 执行期状态标记：子协程执行前/后调用；slot 已注销则忽略。执行结束复位 skipLogged（跳过日志按"阻塞期"去抖） */
    fun markRunning(id: String, running: Boolean) {
        val slot = slots[id] ?: return
        slot.running.set(running)
        if (!running) slot.skipLogged.set(false)
    }

    fun contains(id: String): Boolean = slots.containsKey(id)

    /**
     * 记录一次执行：更新耗时/上次执行 tick；
     * missedRuns = 两次实际执行之间被跳过的到期点数量（近似"到期但未执行"）。
     */
    fun recordRun(id: String, costNanos: Long, tick: Long) {
        val slot = slots[id] ?: return
        val costMs = costNanos / 1_000_000
        slot.lastCostMs = costMs
        if (costMs > STALL_THRESHOLD_MS) slot.lastStallMs = costMs
        accountMissed(slot, tick)
        slot.lastRunTick = tick
    }

    /** 记录一次超时：计数/耗时 + 推进 lastRunTick（超时视为消耗掉该到期点） */
    fun recordTimeout(id: String, costMs: Long, tick: Long) {
        val slot = slots[id] ?: return
        slot.timeoutCount.incrementAndGet()
        slot.lastTimeoutMs = costMs
        accountMissed(slot, tick)
        slot.lastRunTick = tick
    }

    private fun accountMissed(slot: Slot, tick: Long) {
        if (tick > slot.lastRunTick) {
            val missed = (tick - slot.lastRunTick) / slot.spec.intervalTicks - 1
            if (missed > 0) slot.missedRuns += missed
        }
    }

    /** 成功日志判定（纯函数，FIRST_ONLY 在该注册周期内翻转一次状态） */
    fun shouldLogSuccess(id: String): Boolean {
        val slot = slots[id] ?: return false
        return when (slot.spec.logPolicy.success) {
            LogVerbosity.EVERY -> true
            LogVerbosity.FIRST_ONLY -> slot.firstSuccessLogged.compareAndSet(false, true)
            LogVerbosity.OFF -> false
        }
    }

    /**
     * 跳过日志判定（去抖：同一阻塞期内只打一次；EVERY = 每次阻塞期首次，FIRST_ONLY = 注册周期内首次，OFF 不打）。
     * 阻塞期结束（markRunning(false)）自动复位，下一轮阻塞可再次打印。
     */
    fun shouldLogSkip(id: String): Boolean {
        val slot = slots[id] ?: return false
        if (!slot.skipLogged.compareAndSet(false, true)) return false
        return when (slot.spec.logPolicy.skip) {
            LogVerbosity.EVERY -> true
            LogVerbosity.FIRST_ONLY -> slot.skipLoggedOnce.compareAndSet(false, true)
            LogVerbosity.OFF -> false
        }
    }

    /** 失败日志冷却：同一订阅者连续失败时最多每 [FAILURE_LOG_COOLDOWN_MS] 打一条 WARN */
    fun shouldLogFailure(id: String): Boolean {
        val slot = slots[id] ?: return false
        val now = tickSource()
        val last = slot.failLogAtNanos.get()
        if (now - last < FAILURE_LOG_COOLDOWN_NANOS) return false
        return slot.failLogAtNanos.compareAndSet(last, now)
    }

    fun isStalled(id: String): Boolean = (slots[id]?.lastCostMs ?: 0L) > STALL_THRESHOLD_MS

    fun metrics(): Map<String, SubscriberMetrics> = slots.map { (id, slot) ->
        id to SubscriberMetrics(
            lastCostMs = slot.lastCostMs,
            lastRunTick = slot.lastRunTick,
            missedRuns = slot.missedRuns,
            lastStallMs = slot.lastStallMs,
            timeoutCount = slot.timeoutCount.get(),
            lastTimeoutMs = slot.lastTimeoutMs,
            skippedRuns = slot.skippedRuns.get(),
        )
    }.toMap()

    companion object {
        const val DEFAULT_TICK_NANOS = 10_000_000L
        const val STALL_THRESHOLD_MS = 100L
        const val FAILURE_LOG_COOLDOWN_MS = 5_000L
        private const val FAILURE_LOG_COOLDOWN_NANOS = FAILURE_LOG_COOLDOWN_MS * 1_000_000L
    }
}

/**
 * 全局 100Hz 节拍器：到期订阅者各自子协程并发执行，单个订阅者预算 [SUBSCRIBER_BUDGET_MS]，
 * 超时即取消（withTimeoutOrNull）。上一轮未跑完的订阅者本轮跳过并记 skippedRuns。
 * 失速由单次耗时 >100ms 判定并告警。
 */
object UiTicker {
    const val SUBSCRIBER_BUDGET_MS = 1000L
    private const val BUSY_DELAY_MS = 10L
    private const val IDLE_DELAY_MS = 200L

    private data class RunOutcome(
        val costNanos: Long,
        val timedOut: Boolean,
        val failed: Boolean,
    )

    class Registration internal constructor(
        private val engine: TickerEngine,
        private val id: String,
    ) {
        fun close() {
            engine.unregister(id)
        }
    }

    private val engine = TickerEngine()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    private val _metrics = MutableStateFlow<Map<String, SubscriberMetrics>>(emptyMap())
    val metrics: StateFlow<Map<String, SubscriberMetrics>> = _metrics.asStateFlow()

    /** 幂等；App 进程生命周期内不设 stop */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            while (true) {
                val tick = engine.currentTick()
                val report = engine.collectDue(tick)
                if (report.isEmpty) {
                    delay((if (engine.subscriberCount == 0) IDLE_DELAY_MS else BUSY_DELAY_MS).milliseconds)
                    continue
                }
                for (spec in report.skipped) {
                    if (engine.shouldLogSkip(spec.id)) {
                        AppLogger.log("INFO", "Ticker", "subscriber ${spec.id} skipped (previous run unfinished)")
                    }
                }
                for (spec in report.due) {
                    runSubscriber(spec, tick)
                }
                // 合并保留已注销订阅者的最后指标（调试页需要查看非当前页面订阅者的最近值）
                _metrics.update { it + engine.metrics() }
                delay(BUSY_DELAY_MS.milliseconds)
            }
        }
    }

    fun register(
        id: String,
        intervalTicks: Long,
        logPolicy: SubscriberLogPolicy = SubscriberLogPolicy(),
        block: suspend (tickIndex: Long) -> Unit,
    ): Registration {
        engine.register(SubscriberSpec(id, intervalTicks, logPolicy, block))
        return Registration(engine, id)
    }

    /** 订阅者当前是否仍注册（metrics 合并保留已注销者快照，WatchDog 需过滤僵尸条目） */
    fun isRegistered(id: String): Boolean = engine.contains(id)

    private fun runSubscriber(spec: SubscriberSpec, tick: Long) {
        // collectDue 返回后订阅者可能已被注销（L2）：执行前守卫
        if (!engine.contains(spec.id)) return
        scope.launch {
            if (!engine.contains(spec.id)) return@launch
            engine.markRunning(spec.id, true)
            try {
                val outcome = executeWithBudget(spec, tick)
                val costMs = outcome.costNanos / 1_000_000
                when {
                    outcome.timedOut -> {
                        engine.recordTimeout(spec.id, costMs, tick)
                        AppLogger.log(
                            "WARN",
                            "Ticker",
                            "subscriber ${spec.id} timed out, cancelled (budget $SUBSCRIBER_BUDGET_MS ms)",
                        )
                    }
                    outcome.failed -> Unit
                    else -> {
                        engine.recordRun(spec.id, outcome.costNanos, tick)
                        if (costMs > TickerEngine.STALL_THRESHOLD_MS) {
                            AppLogger.log("WARN", "Ticker", "subscriber ${spec.id} stalled: $costMs ms")
                        }
                        if (engine.shouldLogSuccess(spec.id)) {
                            AppLogger.log("INFO", "Ticker", "subscriber ${spec.id} ok ($costMs ms)")
                        }
                    }
                }
            } finally {
                engine.markRunning(spec.id, false)
            }
        }
    }

    private suspend fun executeWithBudget(spec: SubscriberSpec, tick: Long): RunOutcome {
        val start = System.nanoTime()
        var failed = false
        val timedOut = withTimeoutOrNull(SUBSCRIBER_BUDGET_MS.milliseconds) {
            try {
                spec.block(tick)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                if (engine.shouldLogFailure(spec.id)) {
                    AppLogger.log("WARN", "Ticker", "subscriber ${spec.id} failed: ${e.message}")
                }
            }
        } == null
        return RunOutcome(System.nanoTime() - start, timedOut, failed)
    }
}
