package io.androidmcp.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.service.McpServerLauncher
import io.androidmcp.ui.about.AboutScreen
import io.androidmcp.ui.device.DeviceScreen
import io.androidmcp.ui.features.FeaturesScreen
import io.androidmcp.ui.icon.McpIcons
import io.androidmcp.ui.logs.LogsScreen
import io.androidmcp.ui.server.ServerScreen
import kotlinx.coroutines.flow.first

private class Tab(
    val label: String,
    val vectorIcon: ImageVector? = null,
    val painterIcon: (@Composable () -> Painter)? = null,
)

private val tabs = listOf(
    Tab("Server", painterIcon = { McpIcons.ServerTab }),
    Tab("设备", painterIcon = { McpIcons.DeviceTab }),
    Tab("功能", vectorIcon = McpIcons.SettingsTab),
    Tab("日志", painterIcon = { McpIcons.LogsTab }),
    Tab("关于", vectorIcon = McpIcons.InfoTab),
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

    // 功能页子页状态提升到 MainScreen：功能 Tab 显示子页时隐藏顶层 AppBar（避免双 AppBar）
    var featuresShowTickerDebug by rememberSaveable { mutableStateOf(false) }

    // force-stop/OEM 划掉杀后重开 App：期望状态为开且 server 未运行 → 自动拉起
    LaunchedEffect(Unit) {
        if (app.settings.serverEnabled.first() && !app.httpServer.running.value) {
            McpServerLauncher.start(context)
        }
    }

    // 设备 Tab 为无 AppBar 仪表盘（页面自带 headlineMedium 大标题）；功能 Tab 子页自带 TopAppBar
    val showTopBar = selected != 1 && !(selected == 2 && featuresShowTickerDebug)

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
                            val vector = tab.vectorIcon
                            if (vector != null) {
                                Icon(vector, contentDescription = tab.label)
                            } else {
                                Icon(tab.painterIcon!!(), contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        when (selected) {
            0 -> ServerScreen(app, contentModifier)
            1 -> DeviceScreen(app, contentModifier)
            2 -> FeaturesScreen(
                app = app,
                modifier = contentModifier,
                showTickerDebug = featuresShowTickerDebug,
                onShowTickerDebugChange = { featuresShowTickerDebug = it },
            )
            3 -> LogsScreen(
                app = app,
                modifier = contentModifier,
                lineChoice = logLineChoice,
                onLineChoiceChange = { logLineChoice = it },
                customInput = logCustomInput,
                onCustomInputChange = { logCustomInput = it },
                autoRefresh = logAutoRefresh,
                onAutoRefreshChange = { logAutoRefresh = it },
            )
            else -> AboutScreen(contentModifier)
        }
    }
}
