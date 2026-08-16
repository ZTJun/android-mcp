package io.androidmcp.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.ui.components.FilledCard
import io.androidmcp.ui.components.mcpAppBarWindowInsets
import io.androidmcp.ui.icon.McpIcons
import kotlinx.coroutines.launch

private val SESSION_LIMIT_CHOICES = listOf(1, 2, 4, 8, 16, 32)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObservabilityScreen(app: AppContainer, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    val sessionCount by app.toolController.sessionCount.collectAsStateWithLifecycle(initialValue = 0)
    val sseCount by app.httpServer.sseConnectionCount.collectAsStateWithLifecycle(initialValue = 0)
    val maxSessions by app.settings.maxSessions.collectAsStateWithLifecycle(
        initialValue = SettingsRepository.DEFAULT_MAX_SESSIONS,
    )

    // 外层 MainScreen Scaffold 已含状态栏内边距，内层不再叠加 window insets
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("可观测性", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(McpIcons.Back, contentDescription = "返回")
                    }
                },
                windowInsets = mcpAppBarWindowInsets(),
            )
        },
        contentWindowInsets = WindowInsets(0.dp),
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .semantics(mergeDescendants = true) {},
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "实时统计",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                    )
                    FilledCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            StatRow(
                                label = "会话数",
                                value = sessionCount.toString(),
                                note = "会话无 TTL：server 重启后旧会话失效",
                            )
                            HorizontalDivider()
                            StatRow(
                                label = "SSE 连接数",
                                value = sseCount.toString(),
                                note = "客户端与 /mcp 之间的活跃事件流连接",
                            )
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "会话上限",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                    )
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SESSION_LIMIT_CHOICES.forEachIndexed { index, value ->
                            SegmentedButton(
                                selected = maxSessions == value,
                                onClick = {
                                    scope.launch {
                                        app.settings.setMaxSessions(value)
                                        AppLogger.log("INFO", "Settings", "max sessions=$value")
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = SESSION_LIMIT_CHOICES.size,
                                ),
                            ) { Text(value.toString()) }
                        }
                    }
                    Text(
                        "会话数达到上限后，不带 Mcp-Session-Id 的新请求将被拒绝（429）；" +
                            "既有会话不受影响。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String, note: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.Monospace,
        )
    }
}
