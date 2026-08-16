package io.androidmcp.ui.onboarding

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STEP_COUNT = 3

@Composable
fun OnboardingScreen(app: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 0 = 欢迎页；1..3 = 三个设置步骤
    var step by remember { mutableIntStateOf(0) }

    // 仅 Android 13+ 请求通知权限（前台服务需要）
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val isNotificationEnabled = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            // API 33 以下（31/32）：检查通知是否被系统全局关闭
            androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    val a11yConnected by app.a11yController.connected.collectAsState(initial = false)
    val shizukuAlive by app.shizuku.binderAlive.collectAsState(initial = false)
    val shizukuPermission by app.shizuku.permissionGranted.collectAsState(initial = false)
    val shizukuReady = shizukuAlive && shizukuPermission

    // step 2 期间轮询重查：外部（Shizuku 管理器）授权无回调通知，只能主动查，就绪即停
    LaunchedEffect(step) {
        if (step != 2) return@LaunchedEffect
        while (!(app.shizuku.binderAlive.value && app.shizuku.permissionGranted.value)) {
            app.shizuku.refreshState()
            delay(1_000)
        }
    }

    fun next() { if (step < STEP_COUNT) step++ }

    fun complete() {
        scope.launch {
            app.settings.setOnboardingComplete()
            AppLogger.log("INFO", "Onboarding", "completed")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 进度指示（仅 3 个设置步骤；欢迎页不显示）
        if (step > 0) {
            Spacer(Modifier.height(12.dp))
            // drawStopIndicator={}：M3 1.4.0 默认会把停止圆点画到轨道最右端（1.4.0 起该参数改为 DrawScope lambda）
            LinearProgressIndicator(
                progress = { step / STEP_COUNT.toFloat() },
                modifier = Modifier.fillMaxWidth(0.6f),
                drawStopIndicator = {},
            )
            Spacer(Modifier.height(8.dp))
            Text("步骤 $step/$STEP_COUNT", style = MaterialTheme.typography.labelMedium)
        }

        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when (step) {
                    0 -> {
                        Text("Android MCP", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "让 AI 实时操控你的手机：UI 快照、点击、输入、截图\n通过标准 MCP 协议对外提供。",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    1 -> {
                        Text("辅助功能权限", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text("用于实时读取UI快照以及手势注入等功能", style = MaterialTheme.typography.bodyMedium)
                    }
                    2 -> {
                        Text("Shizuku", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "用于给应用提供 shell 权限\n需安装 Shizuku 并开启服务",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                    3 -> {
                        Text("完成设置", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text("通知权限用于显示前台服务状态，建议开启。", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // 按钮层级：主 Filled（下一步/完成）、次 FilledTonal（次路径）、最低 Text（跳过）
        when (step) {
            0 -> Button(onClick = ::next) { Text("开始设置") }
            1 -> Button(onClick = {
                if (a11yConnected) next()
                else context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text(if (a11yConnected) "已开启，下一步" else "去开启") }
            2 -> Button(onClick = {
                if (shizukuReady) {
                    next()
                } else {
                    context.startActivity(
                        context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                            ?: Intent(Intent.ACTION_VIEW, "https://shizuku.rikka.app/download/".toUri()),
                    )
                }
            }) { Text(if (shizukuReady) "已启动，下一步" else "打开 Shizuku") }
            3 -> Button(onClick = {
                if (!isNotificationEnabled) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        // API 33 以下：引导至应用通知设置页手动开启
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }
                }
                complete()
            }) { Text("完成") }
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = ::complete) { Text("跳过") }
    }
}
