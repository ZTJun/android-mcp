package io.androidmcp.ui.features

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import io.androidmcp.ui.components.FilledCard
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.ui.icon.McpIcons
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
fun FeaturesScreen(
    app: AppContainer,
    modifier: Modifier = Modifier,
    showTickerDebug: Boolean = false,
    onShowTickerDebugChange: (Boolean) -> Unit = {},
) {
    // 功能 Tab 内状态切换子页（MainScreen 顶层 Tab 结构不动，子页切换更简单且状态自包含）
    if (showTickerDebug) {
        TickerDebugScreen(app = app, onBack = { onShowTickerDebugChange(false) }, modifier = modifier)
        return
    }

    val scope = rememberCoroutineScope()
    val matrix by app.settings.featureMatrix.collectAsStateWithLifecycle(initialValue = emptyMap())
    val benchmark by app.settings.benchmarkResults.collectAsStateWithLifecycle(initialValue = emptyMap())
    var benchmarking by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .semantics(mergeDescendants = true) {},
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // ---- 外观 ----
        item { SectionTitle("外观") }
        item {
            AppearanceRow(
                app = app,
                scope = scope,
            )
        }

        // ---- 调试 ----
        item { SectionTitle("调试") }
        item {
            DebugSection(
                app = app,
                scope = scope,
                onOpenTickerDebug = { onShowTickerDebugChange(true) },
            )
        }

        // ---- 功能矩阵 ----
        item { SectionTitle("功能矩阵") }
        item {
            Text(
                "勾选启用的通道实现；均不勾选则该功能不暴露为 MCP 工具。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("功能", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("a11y", Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
                Text("shizuku", Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
        items(Operation.entries) { op ->
            val enabled = matrix[op] ?: emptySet()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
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
                    modifier = Modifier.width(72.dp),
                )
                Checkbox(
                    checked = Channel.SHIZUKU in enabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            app.settings.setEnabled(op, Channel.SHIZUKU, checked)
                            AppLogger.log("INFO", "Features", "${op.name} shizuku=$checked")
                        }
                    },
                    modifier = Modifier.width(72.dp),
                )
            }
        }

        // ---- 基准测试 ----
        item { SectionTitle("基准测试") }
        item {
            BenchmarkCard(
                app = app,
                scope = scope,
                benchmarking = benchmarking,
                onBenchmarkingChange = { benchmarking = it },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun AppearanceRow(app: AppContainer, scope: CoroutineScope) {
    val useDynamicColor by app.settings.useDynamicColor.collectAsStateWithLifecycle(initialValue = true)
    ListItem(
        headlineContent = { Text("动态取色") },
        supportingContent = { Text("跟随壁纸（Android 12+）；关闭后使用基线配色") },
        trailingContent = {
            Switch(
                checked = useDynamicColor,
                onCheckedChange = { want ->
                    scope.launch {
                        app.settings.setUseDynamicColor(want)
                        AppLogger.log("INFO", "Features", "dynamic color=$want")
                    }
                },
            )
        },
    )
    val uiAnimations by app.settings.uiAnimations.collectAsStateWithLifecycle(initialValue = false)
    ListItem(
        headlineContent = { Text("界面过渡动画") },
        supportingContent = { Text("开启后：切换页面时显示淡入淡出动画") },
        trailingContent = {
            Switch(
                checked = uiAnimations,
                onCheckedChange = { want ->
                    scope.launch {
                        app.settings.setUiAnimations(want)
                        AppLogger.log("INFO", "Features", "ui animations=$want")
                    }
                },
            )
        },
    )
}

@Composable
private fun DebugSection(app: AppContainer, scope: CoroutineScope, onOpenTickerDebug: () -> Unit) {
    val debugMode by app.settings.debugMode.collectAsStateWithLifecycle(initialValue = false)
    val noTokenMCP by app.settings.debugNoTokenMCP.collectAsStateWithLifecycle(initialValue = false)
    val noTokenLogs by app.settings.debugNoTokenLogs.collectAsStateWithLifecycle(initialValue = false)
    val bindChoice by app.settings.debugBindLabel.collectAsStateWithLifecycle(initialValue = 0)
    val lanTls by app.settings.lanTlsEnabled.collectAsStateWithLifecycle(initialValue = true)

    val warnNoAuth = bindChoice != 0 && (noTokenMCP || noTokenLogs)

    Column {
        ListItem(
            headlineContent = { Text("调试模式") },
            supportingContent = { Text("开启后：免令牌验证与监听地址选项生效；配置变更会重启 MCP/日志服务（会话丢失）") },
            trailingContent = {
                Switch(
                    checked = debugMode,
                    onCheckedChange = { want ->
                        scope.launch {
                            app.settings.setDebugMode(want)
                            AppLogger.log("INFO", "Features", "debug mode=$want")
                        }
                    },
                )
            },
        )

        Text(
            "免令牌验证",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
        )
        ListItem(
            headlineContent = { Text("MCP 端点") },
            supportingContent = {
                if (noTokenMCP) {
                    Text("MCP 端点无需 Bearer Token 验证", color = MaterialTheme.colorScheme.error)
                } else {
                    Text("MCP 端点需要 Bearer Token 验证")
                }
            },
            trailingContent = {
                Switch(
                    checked = noTokenMCP,
                    enabled = debugMode,
                    onCheckedChange = { scope.launch { app.settings.setDebugNoTokenMCP(it) } },
                )
            },
        )
        ListItem(
            headlineContent = { Text("日志端点") },
            supportingContent = {
                if (noTokenLogs) {
                    Text("日志端点无需 Bearer Token 验证", color = MaterialTheme.colorScheme.error)
                } else {
                    Text("日志端点需要 Bearer Token 验证")
                }
            },
            trailingContent = {
                Switch(
                    checked = noTokenLogs,
                    enabled = debugMode,
                    onCheckedChange = { scope.launch { app.settings.setDebugNoTokenLogs(it) } },
                )
            },
        )

        Text(
            "监听地址",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SegmentedButton(
                selected = bindChoice == 0,
                onClick = {
                    scope.launch {
                        app.settings.setDebugBind(SettingsRepository.BIND_LOCALHOST)
                        app.settings.setDebugBindLabel(0)
                    }
                },
                enabled = debugMode,
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
            ) { Text("仅本地") }
            SegmentedButton(
                selected = bindChoice == 1,
                onClick = {
                    scope.launch {
                        app.settings.setDebugBind(SettingsRepository.BIND_DUAL_STACK)
                        app.settings.setDebugBindLabel(1)
                    }
                },
                enabled = debugMode,
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
            ) { Text("局域网") }
            SegmentedButton(
                selected = bindChoice == 2,
                onClick = {
                    scope.launch {
                        app.settings.setDebugBind(SettingsRepository.BIND_DUAL_STACK)
                        app.settings.setDebugBindLabel(2)
                    }
                },
                enabled = debugMode,
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
            ) { Text("公共网络") }
        }
        Text(
            "公共网络（危险）：服务暴露到公网；局域网/公共网络均绑定双栈 ::（IPv4+IPv6）。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        ListItem(
            headlineContent = { Text("局域网 HTTPS（自签证书）") },
            supportingContent = {
                if (lanTls) {
                    Text("局域网服务使用 TLS 加密传输")
                } else {
                    Text("局域网服务使用明文 HTTP，token 可被嗅探", color = MaterialTheme.colorScheme.error)
                }
            },
            trailingContent = {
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
            },
        )

        if (warnNoAuth) {
            Text(
                "局域网内任何设备可无凭据访问",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        ListItem(
            modifier = Modifier.clickable(onClick = onOpenTickerDebug),
            headlineContent = { Text("节拍器调试") },
            supportingContent = { Text("订阅者间隔/打印策略/metrics 实时查看与调参") },
            leadingContent = {
                Icon(
                    McpIcons.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingContent = {
                Icon(
                    McpIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
        )
    }
}

@Composable
private fun BenchmarkCard(
    app: AppContainer,
    scope: CoroutineScope,
    benchmarking: Boolean,
    onBenchmarkingChange: (Boolean) -> Unit,
) {
    val benchmark by app.settings.benchmarkResults.collectAsStateWithLifecycle(initialValue = emptyMap())
    FilledCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    McpIcons.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("通道延迟基准 (ms)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Button(
                    enabled = !benchmarking,
                    onClick = {
                        scope.launch {
                            onBenchmarkingChange(true)
                            try {
                                app.benchmark.run()
                                AppLogger.log("INFO", "Benchmark", "benchmark completed")
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                AppLogger.log("ERROR", "Benchmark", e.message ?: "failed")
                            } finally {
                                onBenchmarkingChange(false)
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
