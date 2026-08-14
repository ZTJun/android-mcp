package io.androidmcp.ui.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.service.McpServerLauncher
import kotlinx.coroutines.launch

@Composable
fun ServerScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host by app.settings.bindHost.collectAsState(initial = "127.0.0.1")
    val port by app.settings.serverPort.collectAsState(initial = 8080)
    val token by app.settings.accessToken.collectAsState(initial = "")
    val running by app.httpServer.running.collectAsState(initial = false)

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MCP Server", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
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
                Text(
                    if (running) "运行中" else "已停止",
                    color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("监听", style = MaterialTheme.typography.titleSmall)
                Text("http://$host:$port/mcp")
                Text("绑定: ${if (host == "127.0.0.1") "仅本机" else "局域网"}", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("访问令牌", style = MaterialTheme.typography.titleSmall)
                Text(token.ifBlank { "（未生成）" })
                OutlinedButton(onClick = {
                    scope.launch {
                        app.settings.setAccessToken(app.settings.generateToken())
                        AppLogger.log("INFO", "Server", "token rotated")
                    }
                }) { Text("重新生成") }
            }
        }

        if (host != "127.0.0.1" && token.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("局域网接入（扫码）", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    QrCode("http://$host:$port/mcp?token=$token")
                }
            }
        }
    }
}
