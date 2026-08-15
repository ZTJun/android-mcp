package io.androidmcp.ui.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.core.tick.SubscriberMetrics
import io.androidmcp.core.tick.UiTicker
import kotlinx.coroutines.launch

private const val MIN_INTERVAL_MS = 1
private const val MAX_INTERVAL_MS = 60000

@Composable
fun TickerDebugScreen(app: AppContainer, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val metrics by UiTicker.metrics.collectAsState(initial = emptyMap())

    val logsIntervalMs by app.settings.tickerLogsIntervalMs.collectAsState(initial = SettingsRepository.DEFAULT_LOGS_INTERVAL_MS)
    val logsSuccess by app.settings.tickerLogsSuccessLog.collectAsState(initial = "off")
    val logsSkip by app.settings.tickerLogsSkipLog.collectAsState(initial = "off")
    val deviceIntervalMs by app.settings.tickerDeviceIntervalMs.collectAsState(initial = SettingsRepository.DEFAULT_DEVICE_INTERVAL_MS)
    val deviceSuccess by app.settings.tickerDeviceSuccessLog.collectAsState(initial = "off")
    val deviceSkip by app.settings.tickerDeviceSkipLog.collectAsState(initial = "off")

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.width(12.dp))
            Text("节拍器调试", style = MaterialTheme.typography.titleMedium)
        }

        SubscriberTunerCard(
            title = "logs-refresh（日志页自动刷新）",
            intervalMs = logsIntervalMs,
            onIntervalChange = { scope.launch { app.settings.setTickerLogsIntervalMs(it) } },
            successCode = logsSuccess,
            onSuccessChange = { scope.launch { app.settings.setTickerLogsSuccessLog(it) } },
            skipCode = logsSkip,
            onSkipChange = { scope.launch { app.settings.setTickerLogsSkipLog(it) } },
            metrics = metrics["logs-refresh"],
        )

        SubscriberTunerCard(
            title = "device-refresh（设备页通道状态刷新）",
            intervalMs = deviceIntervalMs,
            onIntervalChange = { scope.launch { app.settings.setTickerDeviceIntervalMs(it) } },
            successCode = deviceSuccess,
            onSuccessChange = { scope.launch { app.settings.setTickerDeviceSuccessLog(it) } },
            skipCode = deviceSkip,
            onSkipChange = { scope.launch { app.settings.setTickerDeviceSkipLog(it) } },
            metrics = metrics["device-refresh"],
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("说明", style = MaterialTheme.typography.titleSmall)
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

@Composable
private fun SubscriberTunerCard(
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

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter { it.isDigit() }.take(5) },
                label = { Text("刷新间隔（毫秒）") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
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
            Text(
                "lastCostMs=${metrics?.lastCostMs ?: "-"}  missedRuns=${metrics?.missedRuns ?: "-"}" +
                    "  skippedRuns=${metrics?.skippedRuns ?: "-"}  timeoutCount=${metrics?.timeoutCount ?: "-"}" +
                    "  lastTimeoutMs=${metrics?.lastTimeoutMs ?: "-"}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun PolicyRow(title: String, code: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = code == "off",
                onClick = { onChange("off") },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
            ) { Text("关闭") }
            SegmentedButton(
                selected = code == "every",
                onClick = { onChange("every") },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
            ) { Text("每次") }
            SegmentedButton(
                selected = code == "first",
                onClick = { onChange("first") },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
            ) { Text("仅首次") }
        }
    }
}
