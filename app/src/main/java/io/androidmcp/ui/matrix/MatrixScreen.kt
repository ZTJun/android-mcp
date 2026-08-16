package io.androidmcp.ui.matrix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.ui.components.operationLabels
import kotlinx.coroutines.launch

@Composable
fun MatrixScreen(
    app: AppContainer,
    modifier: Modifier = Modifier,
    onNavigateToDevice: () -> Unit,
    onNavigateToNotificationAccess: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val matrix by app.settings.featureMatrix.collectAsStateWithLifecycle(initialValue = app.settings.featureMatrix.value)
    val a11yConnected by app.a11yController.connected.collectAsStateWithLifecycle()
    val listenerGranted by app.notificationProvider.listenerGranted.collectAsStateWithLifecycle()

    // 各通道"全选"状态：仅统计 supportedChannels 含该通道的操作
    val a11yOps = Operation.entries.filter { Channel.ACCESSIBILITY in it.supportedChannels }
    val shizukuOps = Operation.entries.filter { Channel.SHIZUKU in it.supportedChannels }
    val a11yAllOn = a11yOps.isNotEmpty() && a11yOps.all { Channel.ACCESSIBILITY in (matrix[it] ?: emptySet()) }
    val shizukuAllOn = shizukuOps.isNotEmpty() && shizukuOps.all { Channel.SHIZUKU in (matrix[it] ?: emptySet()) }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .semantics(mergeDescendants = true) {},
            contentPadding = PaddingValues(bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "勾选启用的通道实现\n均不勾选则该功能不暴露为 MCP 工具",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val headerStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                    Text("功能", Modifier.weight(1f), style = headerStyle)
                    Text("a11y", Modifier.width(72.dp), style = headerStyle, textAlign = TextAlign.Center)
                    Text("Shizuku", Modifier.width(72.dp), style = headerStyle, textAlign = TextAlign.Center)
                }
            }
            item {
                // 各通道全选行：与列对齐，一键启用/停用该通道的全部支持操作
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "全选",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Checkbox(
                        checked = a11yAllOn,
                        onCheckedChange = { want ->
                            if (!want || a11yConnected) {
                                scope.launch {
                                    app.settings.setChannelEnabled(Channel.ACCESSIBILITY, want)
                                    AppLogger.log("INFO", "Features", "a11y setAll=$want")
                                }
                            } else {
                                scope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = "辅助功能未开启，无法启用该通道",
                                        actionLabel = "去开启",
                                    )
                                    if (result == SnackbarResult.ActionPerformed) onNavigateToDevice()
                                }
                            }
                        },
                        modifier = Modifier.width(72.dp),
                    )
                    Checkbox(
                        checked = shizukuAllOn,
                        onCheckedChange = { want ->
                            if (want) {
                                scope.launch {
                                    app.shizuku.refreshState()
                                    val alive = app.shizuku.binderAlive.value
                                    val granted = app.shizuku.permissionGranted.value
                                    if (!alive) {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "Shizuku 未运行，无法启用该通道",
                                            actionLabel = "去开启",
                                        )
                                        if (result == SnackbarResult.ActionPerformed) onNavigateToDevice()
                                    } else if (!granted) {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "Shizuku 未授权本应用，无法启用该通道",
                                            actionLabel = "去开启",
                                        )
                                        if (result == SnackbarResult.ActionPerformed) onNavigateToDevice()
                                    } else {
                                        app.settings.setChannelEnabled(Channel.SHIZUKU, true)
                                        AppLogger.log("INFO", "Features", "shizuku setAll=true")
                                    }
                                }
                            } else {
                                scope.launch {
                                    app.settings.setChannelEnabled(Channel.SHIZUKU, false)
                                    AppLogger.log("INFO", "Features", "shizuku setAll=false")
                                }
                            }
                        },
                        modifier = Modifier.width(72.dp),
                    )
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
                    if (op == Operation.NOTIFICATIONS) {
                        // 特殊行：a11y 列 = NLS 授权状态（不可编辑，点击跳系统通知使用权设置）
                        Row(
                            Modifier
                                .width(72.dp)
                                .clickable { onNavigateToNotificationAccess() },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = listenerGranted,
                                enabled = false,
                                onCheckedChange = null,
                                modifier = Modifier.width(72.dp),
                            )
                        }
                    } else {
                        Checkbox(
                            checked = Channel.ACCESSIBILITY in enabled,
                            enabled = Channel.ACCESSIBILITY in op.supportedChannels,
                            onCheckedChange = { checked ->
                                if (!checked || a11yConnected) {
                                    scope.launch {
                                        app.settings.setEnabled(op, Channel.ACCESSIBILITY, checked)
                                        AppLogger.log("INFO", "Features", "${op.name} a11y=$checked")
                                    }
                                } else {
                                    scope.launch {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "辅助功能未开启，无法启用该通道",
                                            actionLabel = "去开启",
                                        )
                                        if (result == SnackbarResult.ActionPerformed) onNavigateToDevice()
                                    }
                                }
                            },
                            modifier = Modifier.width(72.dp),
                        )
                    }
                    Checkbox(
                        checked = Channel.SHIZUKU in enabled,
                        enabled = Channel.SHIZUKU in op.supportedChannels,
                        onCheckedChange = { checked ->
                            if (checked) {
                                // 点击时主动监测通道状态（异步，不阻塞主线程）
                                scope.launch {
                                    app.shizuku.refreshState()
                                    val alive = app.shizuku.binderAlive.value
                                    val granted = app.shizuku.permissionGranted.value
                                    if (!alive) {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "Shizuku 未运行，无法启用该通道",
                                            actionLabel = "去开启",
                                        )
                                        if (result == SnackbarResult.ActionPerformed) onNavigateToDevice()
                                    } else if (!granted) {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "Shizuku 未授权本应用，无法启用该通道",
                                            actionLabel = "去开启",
                                        )
                                        if (result == SnackbarResult.ActionPerformed) onNavigateToDevice()
                                    } else {
                                        app.settings.setEnabled(op, Channel.SHIZUKU, true)
                                        AppLogger.log("INFO", "Features", "${op.name} shizuku=true")
                                    }
                                }
                            } else {
                                scope.launch {
                                    app.settings.setEnabled(op, Channel.SHIZUKU, false)
                                    AppLogger.log("INFO", "Features", "${op.name} shizuku=false")
                                }
                            }
                        },
                        modifier = Modifier.width(72.dp),
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
