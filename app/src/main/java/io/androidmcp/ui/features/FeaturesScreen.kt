package io.androidmcp.ui.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val operationLabels = mapOf(
    Operation.SNAPSHOT to "UI 快照",
    Operation.TAP to "点击",
    Operation.SWIPE to "滑动",
    Operation.LONG_PRESS to "长按",
    Operation.DOUBLE_TAP to "双击",
    Operation.TYPE_TEXT to "文本输入",
    Operation.PRESS_KEY to "按键",
    Operation.SCREENSHOT to "截屏",
    Operation.LIST_APPS to "应用列表",
)

@Composable
fun FeaturesScreen(app: AppContainer, modifier: Modifier = Modifier) {
    // 功能 Tab 内状态切换子页（MainScreen 顶层 Tab 结构不动，子页切换更简单且状态自包含）
    var showTickerDebug by rememberSaveable { mutableStateOf(false) }
    if (showTickerDebug) {
        TickerDebugScreen(app = app, onBack = { showTickerDebug = false }, modifier = modifier)
        return
    }

    val scope = rememberCoroutineScope()
    val matrix by app.settings.featureMatrix.collectAsStateWithLifecycle(initialValue = emptyMap())
    val benchmark by app.settings.benchmarkResults.collectAsStateWithLifecycle(initialValue = emptyMap())
    var benchmarking by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            DebugCard(app = app, scope = scope, onOpenTickerDebug = { showTickerDebug = true })
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("功能矩阵", style = MaterialTheme.typography.titleMedium)
                    Text("勾选启用的通道实现；均不勾选则该功能不暴露为 MCP 工具。", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("功能", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("a11y", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelLarge)
                Text("shizuku", style = MaterialTheme.typography.labelLarge)
            }
        }
        items(Operation.entries) { op ->
            val enabled = matrix[op] ?: emptySet()
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        operationLabels[op] ?: op.name,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Checkbox(
                        checked = Channel.ACCESSIBILITY in enabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                app.settings.setEnabled(op, Channel.ACCESSIBILITY, checked)
                                AppLogger.log("INFO", "Features", "${op.name} a11y=$checked")
                            }
                        },
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Checkbox(
                        checked = Channel.SHIZUKU in enabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                app.settings.setEnabled(op, Channel.SHIZUKU, checked)
                                AppLogger.log("INFO", "Features", "${op.name} shizuku=$checked")
                            }
                        },
                    )
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("通道延迟基准 (ms)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Button(
                            enabled = !benchmarking,
                            onClick = {
                                scope.launch {
                                    benchmarking = true
                                    try {
                                        app.benchmark.run()
                                        AppLogger.log("INFO", "Benchmark", "benchmark completed")
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        AppLogger.log("ERROR", "Benchmark", e.message ?: "failed")
                                    } finally {
                                        benchmarking = false
                                    }
                                }
                            },
                        ) { Text(if (benchmarking) "测试中…" else "重新测试") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Operation.entries.forEach { op ->
                        val byChannel = benchmark[op] ?: return@forEach
                        if (byChannel.isEmpty()) return@forEach
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                operationLabels[op] ?: op.name,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                byChannel[Channel.ACCESSIBILITY]?.let { "${it}ms" } ?: "-",
                                Modifier.padding(horizontal = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                byChannel[Channel.SHIZUKU]?.let { "${it}ms" } ?: "-",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugCard(app: AppContainer, scope: CoroutineScope, onOpenTickerDebug: () -> Unit) {
    val debugMode by app.settings.debugMode.collectAsStateWithLifecycle(initialValue = false)
    val noTokenMCP by app.settings.debugNoTokenMCP.collectAsStateWithLifecycle(initialValue = false)
    val noTokenLogs by app.settings.debugNoTokenLogs.collectAsStateWithLifecycle(initialValue = false)
    val debugBind by app.settings.debugBind.collectAsStateWithLifecycle(initialValue = SettingsRepository.BIND_LOCALHOST)
    val lanTls by app.settings.lanTlsEnabled.collectAsStateWithLifecycle(initialValue = true)

    // 0=仅本地 1=局域网 2=公共网络；局域网与公共网络代码层同绑双栈 "::"（UI 文案区分风险等级）
    var bindChoice by rememberSaveable {
        mutableIntStateOf(if (debugBind == SettingsRepository.BIND_DUAL_STACK) 1 else 0)
    }

    val warnNoAuth = bindChoice != 0 && (noTokenMCP || noTokenLogs)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("调试", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(
                    checked = debugMode,
                    onCheckedChange = { want ->
                        scope.launch {
                            app.settings.setDebugMode(want)
                            AppLogger.log("INFO", "Features", "debug mode=$want")
                        }
                    },
                )
            }
            Text(
                "开启后下方选项生效；配置变更会重启 MCP/日志服务（会话丢失）。",
                style = MaterialTheme.typography.bodySmall,
            )

            Text("免 token", style = MaterialTheme.typography.titleSmall)
            DebugToggleRow(
                label = "MCP 端点",
                enabled = debugMode,
                checked = noTokenMCP,
                onChange = { scope.launch { app.settings.setDebugNoTokenMCP(it) } },
            )
            DebugToggleRow(
                label = "日志端点",
                enabled = debugMode,
                checked = noTokenLogs,
                onChange = { scope.launch { app.settings.setDebugNoTokenLogs(it) } },
            )
            DebugToggleRow(label = "其他", enabled = false, checked = false, onChange = {})

            Text("监听地址", style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = bindChoice == 0,
                    onClick = {
                        bindChoice = 0
                        scope.launch { app.settings.setDebugBind(SettingsRepository.BIND_LOCALHOST) }
                    },
                    enabled = debugMode,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                ) { Text("仅本地") }
                SegmentedButton(
                    selected = bindChoice == 1,
                    onClick = {
                        bindChoice = 1
                        scope.launch { app.settings.setDebugBind(SettingsRepository.BIND_DUAL_STACK) }
                    },
                    enabled = debugMode,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                ) { Text("局域网") }
                SegmentedButton(
                    selected = bindChoice == 2,
                    onClick = {
                        bindChoice = 2
                        scope.launch { app.settings.setDebugBind(SettingsRepository.BIND_DUAL_STACK) }
                    },
                    enabled = debugMode,
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                ) { Text("公共网络") }
            }
            Text(
                "公共网络（危险）：服务暴露到公网；局域网/公共网络均绑定双栈 ::（IPv4+IPv6）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "局域网 HTTPS（自签证书）",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(
                    checked = lanTls,
                    enabled = debugMode && bindChoice != 0,
                    onCheckedChange = {
                        scope.launch {
                            app.settings.setLanTlsEnabled(it)
                            AppLogger.log("INFO", "Features", "lan tls=$it")
                        }
                    },
                )
            }
            Text(
                "开启后局域网服务走 TLS（自签证书，指纹见 Server Tab）；关闭则退回明文 HTTP。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (bindChoice != 0 && !lanTls) {
                Text(
                    "局域网 HTTP 明文：token 可被嗅探",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (warnNoAuth) {
                Text(
                    "局域网内任何设备可无凭据访问",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            FilledTonalButton(onClick = onOpenTickerDebug) { Text("节拍器调试") }
        }
    }
}

@Composable
private fun DebugToggleRow(
    label: String,
    enabled: Boolean,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = onChange)
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
