package io.androidmcp.ui.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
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
    val scope = rememberCoroutineScope()
    val matrix by app.settings.featureMatrix.collectAsStateWithLifecycle(initialValue = emptyMap())
    val benchmark by app.settings.benchmarkResults.collectAsStateWithLifecycle(initialValue = emptyMap())
    var benchmarking by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
