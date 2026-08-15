package io.androidmcp.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.service.McpServerLauncher
import io.androidmcp.ui.about.AboutScreen
import io.androidmcp.ui.device.DeviceScreen
import io.androidmcp.ui.features.FeaturesScreen
import io.androidmcp.ui.logs.LogsScreen
import io.androidmcp.ui.server.ServerScreen
import kotlinx.coroutines.flow.first

private data class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("Server", Icons.Filled.Storage),
    Tab("设备", Icons.Filled.Smartphone),
    Tab("功能", Icons.Filled.Settings),
    Tab("日志", Icons.Filled.List),
    Tab("关于", Icons.Filled.Info),
)

@Composable
fun MainScreen(app: AppContainer) {
    var selected by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    // 日志页 UI 状态提升到 MainScreen：切 Tab/回退 Activity 不丢选择
    var logLineChoice by rememberSaveable { mutableStateOf("100") }
    var logCustomInput by rememberSaveable { mutableStateOf("") }
    var logAutoRefresh by rememberSaveable { mutableStateOf(true) }

    // force-stop/OEM 划掉杀后重开 App：期望状态为开且 server 未运行 → 自动拉起
    LaunchedEffect(Unit) {
        if (app.settings.serverEnabled.first() && !app.httpServer.running.value) {
            McpServerLauncher.start(context)
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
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
            2 -> FeaturesScreen(app, contentModifier)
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
