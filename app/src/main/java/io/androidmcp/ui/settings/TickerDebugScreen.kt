package io.androidmcp.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.core.tick.SubscriberMetrics
import io.androidmcp.core.tick.UiTicker
import io.androidmcp.ui.components.FilledCard
import io.androidmcp.ui.components.mcpAppBarWindowInsets
import io.androidmcp.ui.icon.McpIcons
import kotlinx.coroutines.launch

private const val MIN_INTERVAL_MS = 1
private const val MAX_INTERVAL_MS = 60000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TickerDebugScreen(app: AppContainer, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val metrics by UiTicker.metrics.collectAsState(initial = emptyMap())
    BackHandler(onBack = onBack)

    val logsIntervalMs by app.settings.tickerLogsIntervalMs.collectAsState(initial = SettingsRepository.DEFAULT_LOGS_INTERVAL_MS)
    val logsSuccess by app.settings.tickerLogsSuccessLog.collectAsState(initial = app.settings.tickerLogsSuccessLog.value)
    val logsSkip by app.settings.tickerLogsSkipLog.collectAsState(initial = app.settings.tickerLogsSkipLog.value)
    val deviceIntervalMs by app.settings.tickerDeviceIntervalMs.collectAsState(initial = SettingsRepository.DEFAULT_DEVICE_INTERVAL_MS)
    val deviceSuccess by app.settings.tickerDeviceSuccessLog.collectAsState(initial = app.settings.tickerDeviceSuccessLog.value)
    val deviceSkip by app.settings.tickerDeviceSkipLog.collectAsState(initial = app.settings.tickerDeviceSkipLog.value)

    // 外层 MainScreen Scaffold 已含状态栏内边距，内层不再叠加 window insets
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("节拍器调试", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(McpIcons.Back, contentDescription = "返回")
                    }
                },
                windowInsets = mcpAppBarWindowInsets(),
            )
        },
        contentWindowInsets = WindowInsets(0.dp),
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .semantics(mergeDescendants = true) {},
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SubscriberTunerSection(
                    title = "logs-refresh（日志页自动刷新）",
                    intervalMs = logsIntervalMs,
                    onIntervalChange = { scope.launch { app.settings.setTickerLogsIntervalMs(it) } },
                    successCode = logsSuccess,
                    onSuccessChange = { scope.launch { app.settings.setTickerLogsSuccessLog(it) } },
                    skipCode = logsSkip,
                    onSkipChange = { scope.launch { app.settings.setTickerLogsSkipLog(it) } },
                    metrics = metrics["logs-refresh"],
                )
            }
            item {
                SubscriberTunerSection(
                    title = "device-refresh（设备页通道状态刷新）",
                    intervalMs = deviceIntervalMs,
                    onIntervalChange = { scope.launch { app.settings.setTickerDeviceIntervalMs(it) } },
                    successCode = deviceSuccess,
                    onSuccessChange = { scope.launch { app.settings.setTickerDeviceSuccessLog(it) } },
                    skipCode = deviceSkip,
                    onSkipChange = { scope.launch { app.settings.setTickerDeviceSkipLog(it) } },
                    metrics = metrics["device-refresh"],
                )
            }
            item {
                WatchDogSection(app)
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("说明", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                    Text(
                        "间隔 $MIN_INTERVAL_MS..$MAX_INTERVAL_MS 毫秒，焦点离开输入框或按完成键后生效，非法输入回落到当前生效值；" +
                            "订阅者只在对应页面可见时注册（未注册时显示最近一次注册期间的最新 metrics，- 表示从未注册）；" +
                            "间隔/打印策略修改后立即生效（重新注册）。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchDogSection(app: AppContainer) {
    val scope = rememberCoroutineScope()
    val stalled by app.watchdog.stalled.collectAsState(initial = false)
    val stallCount by app.watchdog.stallCount.collectAsState(initial = 0)
    val restart by app.settings.watchdogRestart.collectAsState(initial = app.settings.watchdogRestart.value)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "WatchDog（全局失速检测）",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
        )
        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("状态", style = MaterialTheme.typography.titleMedium)
                MetricRow("失速判定", if (stalled) "失速" else "正常")
                MetricRow("失速计数", stallCount.toString())
                MetricRow("检测间隔", "10s（1000 ticks）")
                MetricRow("失速阈值", "5s（500 ticks）")
            }
        }
        ListItem(
            headlineContent = { Text("失速自动重启 MCP server") },
            supportingContent = {
                if (restart) {
                    Text(
                        "失速持续 3 轮后自动重启 MCP server，现有会话全部丢失",
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text("失速仅记录日志，不自动重启")
                }
            },
            trailingContent = {
                Switch(
                    checked = restart,
                    onCheckedChange = { want ->
                        scope.launch {
                            app.settings.setWatchdogRestart(want)
                            AppLogger.log("INFO", "WatchDog", "restart enabled=$want")
                        }
                    },
                )
            },
        )
    }
}

@Composable
private fun SubscriberTunerSection(
    title: String,
    intervalMs: Int,
    onIntervalChange: (Int) -> Unit,
    successCode: String,
    onSuccessChange: (String) -> Unit,
    skipCode: String,
    onSkipChange: (String) -> Unit,
    metrics: SubscriberMetrics?,
) {
    var text by rememberSaveable(title) { mutableStateOf(intervalMs.toString()) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    // 外部（DataStore）变更 → 回写文本框
    LaunchedEffect(intervalMs) {
        if (text.toIntOrNull() != intervalMs) text = intervalMs.toString()
    }

    // 提交：焦点离开或 IME 完成键（不在每次击键时写 DataStore，避免全屏重组打断输入）
    fun commit() {
        val value = text.toIntOrNull()
        if (value == null || value !in MIN_INTERVAL_MS..MAX_INTERVAL_MS) {
            text = intervalMs.toString()
        } else if (value != intervalMs) {
            onIntervalChange(value)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { input -> text = input.filter { it.isDigit() }.take(5) },
            label = { Text("刷新间隔（毫秒）") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    commit()
                    keyboard?.hide()
                },
            ),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { if (!it.isFocused) commit() },
        )
        PolicyRow(title = "成功打印", code = successCode, onChange = onSuccessChange)
        PolicyRow(title = "跳过打印", code = skipCode, onChange = onSkipChange)
        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("运行指标", style = MaterialTheme.typography.titleMedium)
                MetricRow("最近执行耗时", metrics?.lastCostMs?.let { "${it}ms" } ?: "-")
                MetricRow("错过到期点（引擎忙/订阅者慢）", metrics?.missedRuns?.toString() ?: "-")
                MetricRow("并发跳过（上一轮未结束）", metrics?.skippedRuns?.toString() ?: "-")
                MetricRow("超时次数（1s 预算）", metrics?.timeoutCount?.toString() ?: "-")
                MetricRow("最近超时时长", metrics?.lastTimeoutMs?.let { "${it}ms" } ?: "-")
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    }
}

@Composable
private fun PolicyRow(title: String, code: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("off" to "关闭", "every" to "每次", "first" to "仅首次").forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = code == value,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                ) { Text(label) }
            }
        }
    }
}
