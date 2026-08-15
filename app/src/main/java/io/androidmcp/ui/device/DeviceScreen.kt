package io.androidmcp.ui.device

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import io.androidmcp.ui.components.FilledCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.a11y.A11yGuidance
import io.androidmcp.core.a11y.McpAccessibilityService
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.core.tick.LogVerbosity
import io.androidmcp.core.tick.SubscriberLogPolicy
import io.androidmcp.core.tick.UiTicker
import io.androidmcp.ui.components.StatusBadge
import io.androidmcp.ui.components.operationLabels
import io.androidmcp.ui.icon.McpIcons
import kotlinx.coroutines.launch

@Composable
fun DeviceScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val latestSnapshot by app.registry.latest.collectAsStateWithLifecycle()
    val a11yConnected by app.a11yController.connected.collectAsStateWithLifecycle()
    val shizukuAlive by app.shizuku.binderAlive.collectAsStateWithLifecycle()
    val shizukuPermission by app.shizuku.permissionGranted.collectAsStateWithLifecycle()

    val deviceIntervalMs by app.settings.tickerDeviceIntervalMs.collectAsStateWithLifecycle(
        initialValue = SettingsRepository.DEFAULT_DEVICE_INTERVAL_MS,
    )
    val deviceSuccessCode by app.settings.tickerDeviceSuccessLog.collectAsStateWithLifecycle(initialValue = "off")
    val deviceSkipCode by app.settings.tickerDeviceSkipLog.collectAsStateWithLifecycle(initialValue = "off")

    val scope = rememberCoroutineScope()
    var benchmarking by remember { mutableStateOf(false) }

    var channelTick by remember { mutableIntStateOf(0) }
    // 间隔/打印策略/连接状态变化 → 重新注册，设备页可见期间即时生效
    DisposableEffect(deviceIntervalMs, deviceSuccessCode, deviceSkipCode, a11yConnected) {
        val registration = UiTicker.register(
            "device-refresh",
            intervalTicks = (deviceIntervalMs.coerceIn(1, 60000) / 10L).coerceAtLeast(1L),
            logPolicy = SubscriberLogPolicy(
                success = LogVerbosity.fromCode(deviceSuccessCode),
                skip = LogVerbosity.fromCode(deviceSkipCode),
            ),
        ) {
            app.shizuku.refreshState()
            // 本 App 前台时 a11y 事件被包过滤（零建树），registry.latest 会停滞——
            // 走 snapshot() 兜底：树龄 >400ms 时按需现建并 publish，"当前前台"卡片随 flow 自动刷新。
            if (a11yConnected) app.a11yController.snapshot()
            channelTick++
        }
        onDispose { registration.close() }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 基准测试：置于设备页最上方
        BenchmarkCard(
            app = app,
            scope = scope,
            benchmarking = benchmarking,
            onBenchmarkingChange = { benchmarking = it },
        )

        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("设备信息", style = MaterialTheme.typography.titleMedium)
                Text("${Build.MANUFACTURER} ${Build.MODEL}", style = MaterialTheme.typography.titleLarge)
                Text("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", style = MaterialTheme.typography.labelSmall)
                val dm = context.resources.displayMetrics
                Text("屏幕: ${dm.widthPixels} x ${dm.heightPixels} @ ${dm.densityDpi}dpi", style = MaterialTheme.typography.labelSmall)
            }
        }

        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("通道健康", style = MaterialTheme.typography.titleMedium)
                ChannelRow("AccessibilityService", a11yConnected)
                val a11yGuidance = remember(a11yConnected, channelTick) {
                    A11yGuidance.shouldGuide(
                        enabledServicesRaw = Settings.Secure.getString(
                            context.contentResolver,
                            "enabled_accessibility_services",
                        ),
                        accessibilityEnabled = Settings.Secure.getInt(
                            context.contentResolver,
                            "accessibility_enabled",
                            0,
                        ) == 1,
                        connected = a11yConnected,
                        componentName = ComponentName(context, McpAccessibilityService::class.java)
                            .flattenToString(),
                    )
                }
                if (a11yGuidance) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Text(
                            "辅助功能已断开（系统仍显示已开启），点击重新开启",
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                ChannelRow("Shizuku", shizukuAlive)
                if (shizukuAlive && !shizukuPermission) {
                    Button(onClick = { app.shizuku.requestPermission() }) { Text("请求 Shizuku 授权") }
                    Text("Shizuku 已运行但未授权本应用", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("当前应用", style = MaterialTheme.typography.titleMedium)
                Text(latestSnapshot.packageName ?: "未知", style = MaterialTheme.typography.titleLarge)
                Text(latestSnapshot.activity ?: "", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun ChannelRow(name: String, healthy: Boolean) {    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (healthy) {
            StatusBadge(
                text = "可用",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            StatusBadge(
                text = "不可用",
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun BenchmarkCard(
    app: AppContainer,
    scope: kotlinx.coroutines.CoroutineScope,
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
