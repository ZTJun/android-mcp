package io.androidmcp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.provider.Settings
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.service.McpServerLauncher
import io.androidmcp.ui.components.mcpAppBarWindowInsets
import io.androidmcp.ui.device.DeviceScreen
import io.androidmcp.ui.matrix.MatrixScreen
import io.androidmcp.ui.settings.SettingsScreen
import io.androidmcp.ui.icon.McpIcons
import io.androidmcp.ui.logs.LogsScreen
import io.androidmcp.ui.server.ServerScreen
import kotlinx.coroutines.flow.first

private class Tab(
    val label: String,
    val painterIcon: @Composable () -> Painter,
)

private val tabs = listOf(
    Tab("MCP") { McpIcons.ServerTab },
    Tab("设备") { McpIcons.DeviceTab },
    Tab("功能") { McpIcons.FeaturesTab },
    Tab("日志") { McpIcons.LogsTab },
    Tab("设置") { McpIcons.SettingsTab },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(app: AppContainer) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current

    // 日志页 UI 状态提升到 MainScreen：切 Tab/回退 Activity 不丢选择
    var logLineChoice by rememberSaveable { mutableStateOf("100") }
    var logCustomInput by rememberSaveable { mutableStateOf("") }
    var logAutoRefresh by rememberSaveable { mutableStateOf(true) }
    var logRefreshTick by remember { mutableIntStateOf(0) }

    // 设置页子页状态提升到 MainScreen：设置 Tab 显示子页时隐藏顶层 AppBar（避免双 AppBar）
    var settingsShowTickerDebug by rememberSaveable { mutableStateOf(false) }
    var settingsShowObservability by rememberSaveable { mutableStateOf(false) }
    var settingsShowAbout by rememberSaveable { mutableStateOf(false) }

    // force-stop/OEM 划掉杀后重开 App：期望状态为开且 server 未运行 → 自动拉起
    LaunchedEffect(Unit) {
        if (app.settings.serverEnabled.first() && !app.httpServer.running.value) {
            McpServerLauncher.start(context)
        }
    }

    // 全部 Tab 统一 AppBar；设置页子页自带 TopAppBar 时隐藏顶层（避免双 AppBar）
    val showTopBar = !(selected == 4 && (settingsShowTickerDebug || settingsShowObservability || settingsShowAbout))

    val onNavigateToNotificationAccess = {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    Scaffold(
        topBar = {
            if (showTopBar) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            tabs[selected].label,
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    windowInsets = mcpAppBarWindowInsets(),
                    actions = {
                        if (selected == 3) {
                            IconButton(onClick = { logRefreshTick++ }) {
                                Icon(McpIcons.Refresh, contentDescription = "刷新")
                            }
                        }
                        if (selected != 4) {
                            IconButton(onClick = { selected = 4 }) {
                                Icon(McpIcons.SettingsTab, contentDescription = "设置")
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = {
                            Icon(tab.painterIcon(), contentDescription = tab.label)
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        val uiAnimations by app.settings.uiAnimations.collectAsState(initial = app.settings.uiAnimations.value)
        if (uiAnimations) {
            AnimatedContent(
                targetState = selected,
                transitionSpec = {
                    fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(160))
                },
                label = "tab-switch",
            ) { tab ->
                TabContent(tab, contentModifier, app, logLineChoice, { logLineChoice = it }, logCustomInput, { logCustomInput = it }, logAutoRefresh, { logAutoRefresh = it }, logRefreshTick, settingsShowTickerDebug, { settingsShowTickerDebug = it }, settingsShowObservability, { settingsShowObservability = it }, settingsShowAbout, { settingsShowAbout = it }, onNavigateToDevice = { selected = 1 }, onNavigateToNotificationAccess = onNavigateToNotificationAccess)
            }
        } else {
            TabContent(selected, contentModifier, app, logLineChoice, { logLineChoice = it }, logCustomInput, { logCustomInput = it }, logAutoRefresh, { logAutoRefresh = it }, logRefreshTick, settingsShowTickerDebug, { settingsShowTickerDebug = it }, settingsShowObservability, { settingsShowObservability = it }, settingsShowAbout, { settingsShowAbout = it }, onNavigateToDevice = { selected = 1 }, onNavigateToNotificationAccess = onNavigateToNotificationAccess)
        }
    }
}

@Composable
private fun TabContent(
    selected: Int,
    modifier: Modifier,
    app: AppContainer,
    logLineChoice: String,
    onLogLineChoiceChange: (String) -> Unit,
    logCustomInput: String,
    onLogCustomInputChange: (String) -> Unit,
    logAutoRefresh: Boolean,
    onLogAutoRefreshChange: (Boolean) -> Unit,
    logRefreshTick: Int,
    settingsShowTickerDebug: Boolean,
    onSettingsShowTickerDebugChange: (Boolean) -> Unit,
    settingsShowObservability: Boolean,
    onSettingsShowObservabilityChange: (Boolean) -> Unit,
    settingsShowAbout: Boolean,
    onSettingsShowAboutChange: (Boolean) -> Unit,
    onNavigateToDevice: () -> Unit,
    onNavigateToNotificationAccess: () -> Unit,
) {
    when (selected) {
        0 -> ServerScreen(app, modifier)
        1 -> DeviceScreen(app, modifier)
        2 -> MatrixScreen(app, modifier, onNavigateToDevice, onNavigateToNotificationAccess)
        3 -> LogsScreen(app, modifier, logLineChoice, onLogLineChoiceChange, logCustomInput, onLogCustomInputChange, logAutoRefresh, onLogAutoRefreshChange, logRefreshTick)
        else -> SettingsScreen(app, modifier, settingsShowTickerDebug, onSettingsShowTickerDebugChange, settingsShowObservability, onSettingsShowObservabilityChange, settingsShowAbout, onSettingsShowAboutChange)
    }
}
