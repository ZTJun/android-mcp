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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.net.toUri
import io.androidmcp.core.a11y.A11yGuidance
import io.androidmcp.core.a11y.A11yStatus
import io.androidmcp.core.a11y.McpAccessibilityService
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.shizuku.ShizukuStatus
import io.androidmcp.core.shizuku.deriveShizukuStatus
import io.androidmcp.core.tick.LogVerbosity
import io.androidmcp.core.tick.SubscriberLogPolicy
import io.androidmcp.core.tick.UiTicker
import io.androidmcp.ui.components.FilledCard
import io.androidmcp.ui.components.StatusBadge
import io.androidmcp.ui.components.operationLabels
import io.androidmcp.ui.icon.McpIcons

@Composable
fun DeviceScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val latestSnapshot by app.registry.latest.collectAsStateWithLifecycle()
    val a11yConnected by app.a11yController.connected.collectAsStateWithLifecycle()
    val shizukuAlive by app.shizuku.binderAlive.collectAsStateWithLifecycle()
    val shizukuPermission by app.shizuku.permissionGranted.collectAsStateWithLifecycle()

    val deviceIntervalMs by app.settings.tickerDeviceIntervalMs.collectAsStateWithLifecycle(
        initialValue = app.settings.tickerDeviceIntervalMs.value,
    )
    val deviceSuccessCode by app.settings.tickerDeviceSuccessLog.collectAsStateWithLifecycle(initialValue = app.settings.tickerDeviceSuccessLog.value)
    val deviceSkipCode by app.settings.tickerDeviceSkipLog.collectAsStateWithLifecycle(initialValue = app.settings.tickerDeviceSkipLog.value)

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

    // 单一状态源：三态派生（与系统设置语义一致），系统设置读取随 channelTick 周期刷新
    val a11yStatus = remember(a11yConnected, channelTick) {
        A11yGuidance.derive(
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
    val shizukuStatus = deriveShizukuStatus(shizukuAlive, shizukuPermission)

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 基准测试：置于设备页最上方
        BenchmarkCard(app)

        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("设备信息", style = MaterialTheme.typography.titleMedium)
                Text("${Build.MANUFACTURER} ${Build.MODEL}", style = MaterialTheme.typography.titleLarge)
                Text("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", style = MaterialTheme.typography.labelSmall)
                val dm = LocalResources.current.displayMetrics
                Text("屏幕: ${dm.widthPixels} x ${dm.heightPixels} @ ${dm.densityDpi}dpi", style = MaterialTheme.typography.labelSmall)
            }
        }

        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("通道健康", style = MaterialTheme.typography.titleMedium)
                when (a11yStatus) {
                    A11yStatus.CONNECTED -> ChannelRow("AccessibilityService", "可用", good = true)
                    A11yStatus.ENABLED_DISCONNECTED -> ChannelRow("AccessibilityService", "已开启·未连接", good = false)
                    A11yStatus.DISABLED -> ChannelRow("AccessibilityService", "未开启", good = false)
                }
                when (a11yStatus) {
                    A11yStatus.ENABLED_DISCONNECTED -> {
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
                    A11yStatus.DISABLED -> {
                        Text(
                            "未开启，点击前往系统设置开启",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                .padding(vertical = 4.dp),
                        )
                    }
                    A11yStatus.CONNECTED -> Unit
                }
                when (shizukuStatus) {
                    ShizukuStatus.READY -> ChannelRow("Shizuku", "可用", good = true)
                    ShizukuStatus.RUNNING_UNAUTHORIZED -> ChannelRow("Shizuku", "已运行·未授权", good = false)
                    ShizukuStatus.NOT_RUNNING -> ChannelRow("Shizuku", "未运行", good = false)
                }
                when (shizukuStatus) {
                    ShizukuStatus.RUNNING_UNAUTHORIZED -> {
                        Button(onClick = { app.shizuku.requestPermission() }) { Text("请求 Shizuku 授权") }
                        Text("Shizuku 已运行但未授权本应用", style = MaterialTheme.typography.bodySmall)
                    }
                    ShizukuStatus.NOT_RUNNING -> {
                        Text(
                            "未运行，点击前往启动 Shizuku",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    context.startActivity(
                                        context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                                            ?: Intent(Intent.ACTION_VIEW, "https://shizuku.rikka.app/download/".toUri()),
                                    )
                                }
                                .padding(vertical = 4.dp),
                        )
                    }
                    ShizukuStatus.READY -> Unit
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
private fun ChannelRow(name: String, statusText: String, good: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (good) {
            StatusBadge(
                text = statusText,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            StatusBadge(
                text = statusText,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun BenchmarkCard(app: AppContainer) {
    val benchmark by app.settings.benchmarkResults.collectAsStateWithLifecycle(initialValue = app.settings.benchmarkResults.value)
    val running by app.benchmark.running.collectAsStateWithLifecycle()
    val lastRunFailed by app.benchmark.lastRunFailed.collectAsStateWithLifecycle()
    val matrix by app.settings.featureMatrix.collectAsStateWithLifecycle(initialValue = app.settings.featureMatrix.value)
    val anyChannelEnabled = matrix.values.any { it.isNotEmpty() }
    // 定稿字号：标题 22/500、按钮 16/600、表头 15/500、数据 13/400
    val cardTitleStyle = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Medium)
    val cardButtonStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    val cardHeaderStyle = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp)
    val cardDataStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)

    FilledCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("通道延迟基准", Modifier.weight(1f), style = cardTitleStyle)
                Button(enabled = !running && anyChannelEnabled, onClick = { app.benchmark.start() }) {
                    Text(
                        if (running) "测试中" else "测试",
                        style = cardButtonStyle,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("操作", Modifier.weight(1f), style = cardHeaderStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "a11y",
                    Modifier.width(64.dp),
                    style = cardHeaderStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
                Text(
                    "shizuku",
                    Modifier.width(64.dp),
                    style = cardHeaderStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
            }
            Spacer(Modifier.height(4.dp))
            // 只读基准固定两行，缺数据显示 "-"：未测过时也有可见结构
            listOf(Operation.SNAPSHOT, Operation.SCREENSHOT).forEach { op ->
                val byChannel = benchmark[op] ?: emptyMap()
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        operationLabels[op] ?: op.name,
                        Modifier.weight(1f),
                        style = cardDataStyle,
                    )
                    Text(
                        byChannel[Channel.ACCESSIBILITY]?.let { "${it}ms" } ?: "-",
                        Modifier.width(64.dp),
                        style = cardDataStyle,
                        textAlign = TextAlign.End,
                    )
                    Text(
                        byChannel[Channel.SHIZUKU]?.let { "${it}ms" } ?: "-",
                        Modifier.width(64.dp),
                        style = cardDataStyle,
                        textAlign = TextAlign.End,
                    )
                }
            }
            val caption = when {
                !anyChannelEnabled -> "请先在功能页启用至少一个通道"
                benchmark.isEmpty() && lastRunFailed -> "上次测试所有通道均失败，请到日志页查看原因"
                benchmark.isEmpty() -> "点击测试测量各通道延迟"
                else -> "数值为最近一次测试结果"
            }
            if (caption != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (lastRunFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
