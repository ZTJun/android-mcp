package io.androidmcp.ui.logs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.log.LogServerLauncher
import io.androidmcp.core.tick.LogVerbosity
import io.androidmcp.core.tick.SubscriberLogPolicy
import io.androidmcp.core.tick.UiTicker
import io.androidmcp.ui.components.FilledCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val MAX_CUSTOM_LINES = 5000

@Composable
fun LogsScreen(
    app: AppContainer,
    modifier: Modifier = Modifier,
    lineChoice: String,
    onLineChoiceChange: (String) -> Unit,
    customInput: String,
    onCustomInputChange: (String) -> Unit,
    autoRefresh: Boolean,
    onAutoRefreshChange: (Boolean) -> Unit,
    appBarRefreshTick: Int,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val logServerOn by app.settings.logServerEnabled.collectAsState(initial = app.settings.logServerEnabled.value)

    val logsIntervalMs by app.settings.tickerLogsIntervalMs.collectAsState(initial = app.settings.tickerLogsIntervalMs.value)
    val logsSuccessCode by app.settings.tickerLogsSuccessLog.collectAsState(initial = app.settings.tickerLogsSuccessLog.value)
    val logsSkipCode by app.settings.tickerLogsSkipLog.collectAsState(initial = app.settings.tickerLogsSkipLog.value)

    // 自动刷新由 UiTicker 驱动本地计数；AppBar 右上角刷新按钮经 appBarRefreshTick 触发
    var refreshTick by remember { mutableIntStateOf(0) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }

    val logFile = remember(context) { File(context.filesDir, "logs/latest.log") }

    val requestedLines = when (lineChoice) {
        "custom" -> customInput.toIntOrNull()?.takeIf { it in 1..MAX_CUSTOM_LINES } ?: 100
        else -> lineChoice.toIntOrNull() ?: 100
    }

    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        if (app.settings.logServerEnabled.first()) {
            LogServerLauncher.start(context, app.settings)
        }
    }

    LaunchedEffect(refreshTick, appBarRefreshTick, requestedLines) {
        lines = withContext(Dispatchers.IO) {
            AppLogger.readTailLines(logFile, requestedLines)
        }
    }

    // 间隔/打印策略变化 → DisposableEffect 重新注册，日志页可见期间即时生效
    DisposableEffect(autoRefresh, logsIntervalMs, logsSuccessCode, logsSkipCode) {
        val registration = if (autoRefresh) {
            UiTicker.register(
                "logs-refresh",
                intervalTicks = (logsIntervalMs.coerceIn(1, 60000) / 10L).coerceAtLeast(1L),
                logPolicy = SubscriberLogPolicy(
                    success = LogVerbosity.fromCode(logsSuccessCode),
                    skip = LogVerbosity.fromCode(logsSkipCode),
                ),
            ) {
                refreshTick++
            }
        } else {
            null
        }
        onDispose { registration?.close() }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 服务开关行（不用卡片）
        ListItem(
            headlineContent = { Text("日志服务", style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                Text(
                    if (logServerOn) "运行中（127.0.0.1:8081）" else "已停止",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                Switch(
                    checked = logServerOn,
                    onCheckedChange = { want ->
                        scope.launch {
                            app.settings.setLogServerEnabled(want)
                            if (want) {
                                LogServerLauncher.start(context, app.settings)
                            } else {
                                LogServerLauncher.stop(context)
                            }
                        }
                    },
                )
            },
        )

        // 端点信息（服务开启时展示）
        AnimatedVisibility(logServerOn) {
            FilledCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("端点", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "http://127.0.0.1:8081/logs?tail=100",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "http://127.0.0.1:8081/logs/stream（SSE 实时流）",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "curl -H \"Authorization: Bearer <token>\" \"http://127.0.0.1:8081/logs?tail=100\"",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "端口 8081 需通过 adb forward 或局域网直连访问",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 显示设置卡：行数 SegmentedButtons + 自定义输入；自动刷新经分割线与显示设置同卡分隔
        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("显示设置", style = MaterialTheme.typography.titleMedium)
                Text("显示行数", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(
                        "100" to "100",
                        "500" to "500",
                        "1000" to "1000",
                        "custom" to "自定义",
                    ).forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = lineChoice == value,
                            onClick = { onLineChoiceChange(value) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = 4),
                        ) { Text(label) }
                    }
                }
                if (lineChoice == "custom") {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { input -> onCustomInputChange(input.filter { it.isDigit() }.take(4)) },
                        label = { Text("行数（1-$MAX_CUSTOM_LINES）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text("自动刷新") },
                    supportingContent = {
                        if (autoRefresh) {
                            Text("日志列表自动更新")
                        } else {
                            Text("日志列表手动刷新")
                        }
                    },
                    trailingContent = {
                        Switch(
                            checked = autoRefresh,
                            onCheckedChange = { onAutoRefreshChange(it) },
                        )
                    },
                )
            }
        }

        if (lines.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("暂无日志", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                // 合并后代语义节点：a11y 开启时系统按节点查询语义树，
                // 逐行节点会与滚动形成"查询→失效→重布局"反馈循环（perfetto 实测 47 次/帧重布局）
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                itemsIndexed(lines, key = { index, _ -> index }) { _, line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
