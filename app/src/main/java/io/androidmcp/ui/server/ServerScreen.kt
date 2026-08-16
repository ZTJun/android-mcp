package io.androidmcp.ui.server

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ElevatedCard
import io.androidmcp.ui.components.FilledCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.mcp.ServerEndpoint
import io.androidmcp.core.net.LanIp
import io.androidmcp.core.service.McpServerLauncher
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.ui.components.StatusBadge
import io.androidmcp.ui.icon.McpIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ServerScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host by app.settings.bindHost.collectAsState(initial = app.settings.bindHost.value)
    val port by app.settings.serverPort.collectAsState(initial = app.settings.serverPort.value)
    val token by app.settings.accessToken.collectAsState(initial = app.settings.accessToken.value)
    val running by app.httpServer.running.collectAsState(initial = false)
    val debugMode by app.settings.debugMode.collectAsState(initial = app.settings.debugMode.value)
    val debugBind by app.settings.debugBind.collectAsState(initial = SettingsRepository.BIND_LOCALHOST)
    val debugBindLabel by app.settings.debugBindLabel.collectAsState(initial = app.settings.debugBindLabel.value)
    val lanTlsEnabled by app.settings.lanTlsEnabled.collectAsState(initial = app.settings.lanTlsEnabled.value)
    val tlsPort by app.settings.tlsPort.collectAsState(initial = SettingsRepository.DEFAULT_TLS_PORT)

    // 与 McpHttpServer 一致：调试模式用 debugBind，否则用 bindHost；局域网（::）+ 开关 = TLS
    val effectiveHost = if (debugMode) debugBind else host
    val lanTls = effectiveHost == SettingsRepository.BIND_DUAL_STACK && lanTlsEnabled
    // 监听地址档位（0=仅本机 1=局域网 2=公共网络）：与功能页分段按钮同源（debugBindLabel）
    val bindLabel = if (debugMode) debugBindLabel else if (host == SettingsRepository.BIND_LOCALHOST) 0 else 1
    val bindLabelText = when (bindLabel) {
        0 -> "仅本机"
        1 -> "局域网"
        else -> "公共网络"
    }
    // 局域网 IP：网络可能晚就绪，有限重试避免一次性 remember 拿到 null 后永久失效
    val lanIp by produceState<String?>(initialValue = null) {
        var attempt = 0
        while (value == null && attempt < 10) {
            value = withContext(Dispatchers.IO) { LanIp.current() }
            if (value == null) {
                attempt++
                delay(1_000.milliseconds)
            }
        }
    }
    // 首次调用可能触发证书生成/加载，放 IO 线程避免主线程卡顿
    val fingerprint by produceState<String?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { app.tlsCert.fingerprint() }
    }
    // 安全信息分区展开状态：仅页面内记忆，离开页面回折叠（隐私默认）
    var fingerprintExpanded by rememberSaveable { mutableStateOf(false) }
    var tokenExpanded by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    /** 长按复制到剪贴板 + Snackbar 反馈 */
    fun copySecret(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        scope.launch { snackbarHostState.showSnackbar("已复制：$label") }
    }

    Box(modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 状态总览：ElevatedCard（主视觉）
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MCP Server", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Switch(
                        checked = running,
                        onCheckedChange = { want ->
                            scope.launch {
                                app.settings.setServerEnabled(want)
                                if (want) {
                                    McpServerLauncher.start(context)
                                } else {
                                    McpServerLauncher.stop(context)
                                }
                            }
                        },
                    )
                }
                if (running) {
                    StatusBadge(
                        text = "运行中",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else {
                    StatusBadge(
                        text = "已停止",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 监听信息：FilledCard
        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("监听地址", style = MaterialTheme.typography.titleMedium)
                when {
                    effectiveHost == SettingsRepository.BIND_LOCALHOST -> {
                        Text("http://127.0.0.1:$port/mcp", style = MaterialTheme.typography.bodyLarge)
                        Text("绑定: $bindLabelText", style = MaterialTheme.typography.bodySmall)
                    }
                    !lanTls -> {
                        Text("http://$effectiveHost:$port/mcp", style = MaterialTheme.typography.bodyLarge)
                        Text("绑定: $bindLabelText", style = MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        if (tlsPort != port) {
                            Text("http://127.0.0.1:$port/mcp（本机）", style = MaterialTheme.typography.bodyLarge)
                        }
                        Text(
                            "https://${lanIp ?: "IP 获取失败"}:$tlsPort/mcp",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text("绑定: $bindLabelText", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // 安全信息：证书指纹 + 访问令牌合并（点击展开，长按复制；disclosure 无障碍模式）
        FilledCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SecretSection(
                    title = "证书指纹",
                    expanded = fingerprintExpanded,
                    onToggle = { fingerprintExpanded = !fingerprintExpanded },
                ) {
                    val fp = fingerprint
                    if (fp != null) {
                        Text(
                            fp,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { fingerprintExpanded = false },
                                    onLongClick = { copySecret("证书指纹", fp) },
                                ),
                        )
                    } else {
                        Text(
                            "（证书未生成）",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
                SecretSection(
                    title = "访问令牌",
                    expanded = tokenExpanded,
                    onToggle = { tokenExpanded = !tokenExpanded },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            token.ifBlank { "（未生成）" },
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.combinedClickable(
                                enabled = token.isNotBlank(),
                                onClick = { tokenExpanded = false },
                                onLongClick = { copySecret("访问令牌", token) },
                            ),
                        )
                        OutlinedButton(onClick = {
                            scope.launch {
                                app.settings.setAccessToken(app.settings.generateToken())
                                AppLogger.log("INFO", "Server", "token rotated")
                            }
                        }) {
                            Icon(McpIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("重新生成令牌")
                        }
                    }
                }
            }
        }

        // 扫码接入：FilledCard（三档位共用一张卡，标题统一；档位注释在二维码下方按状态显示/隐藏）
        if (token.isNotBlank()) {
            val qrIp = if (effectiveHost == SettingsRepository.BIND_LOCALHOST) "127.0.0.1" else lanIp
            FilledCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            McpIcons.QrCode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("扫码接入", style = MaterialTheme.typography.titleMedium)
                    }
                    val qrContent = ServerEndpoint.qrContent(
                        tlsEnabled = lanTls,
                        ip = qrIp,
                        httpPort = port,
                        tlsPort = tlsPort,
                        token = token,
                        fingerprint = fingerprint,
                    )
                    if (qrContent != null) {
                        Box(
                            Modifier.combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    scope.launch {
                                        val saved = withContext(Dispatchers.IO) {
                                            generateQrBitmap(qrContent, 1024)
                                                ?.let { saveQrPng(context, it, "android-mcp-qr.png") }
                                        }
                                        snackbarHostState.showSnackbar(
                                            if (saved != null) "二维码已保存到相册 Pictures/Android MCP" else "保存失败",
                                        )
                                    }
                                },
                            ),
                        ) {
                            QrCode(qrContent)
                        }
                    } else {
                        Text(
                            "未获取到局域网 IP，无法生成二维码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (bindLabel == 0) {
                        Text(
                            "当前仅绑定本机（127.0.0.1），其他设备无法访问该地址",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (bindLabel != 0) {
                        // 与「局域网 HTTPS（自签证书）」设置项警告保持一致（复读，不新增语义）
                        if (lanTls) {
                            Text(
                                "局域网服务使用 TLS 加密传输",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                "局域网服务使用明文 HTTP，token 可被嗅探",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
    SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier.align(Alignment.BottomCenter),
    )
    }
}

/** 安全信息分区：标题持久显示、点击展开/收起（disclosure 无障碍模式） */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SecretSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .semantics { stateDescription = if (expanded) "已展开" else "已收起" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(
                if (expanded) McpIcons.ExpandLess else McpIcons.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            content()
        } else {
            Text(
                "点按显示",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
