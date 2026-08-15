package io.androidmcp.core.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import io.androidmcp.AndroidMcpApp
import io.androidmcp.MainActivity
import io.androidmcp.R
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.log.LogServerLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object McpServerLauncher {
    fun start(context: Context) {
        ContextCompat.startForegroundService(
            context,
            Intent(context, McpServerService::class.java),
        )
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, McpServerService::class.java))
    }
}

private data class DebugConfig(
    val mode: Boolean,
    val noTokenMCP: Boolean,
    val noTokenLogs: Boolean,
    val bind: String,
)

private data class ServerConfig(
    val bindHost: String,
    val serverPort: Int,
    val lanTlsEnabled: Boolean,
    val tlsPort: Int,
)

class McpServerService : Service() {

    companion object {
        private const val CHANNEL_ID = "mcp_server"
        private const val NOTIF_ID = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var collectorsStarted = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as AndroidMcpApp
        val server = app.container.httpServer
        val settings = app.container.settings

        scope.launch {
            if (settings.serverEnabled.first()) {
                server.start()
            } else {
                // 期望状态为关（例如进程被杀前刚关闭开关）：不启动并终止服务
                stopSelf()
            }
        }

        if (!collectorsStarted) {
            collectorsStarted = true

            // 配置变化（host/port/TLS）→ 自动重启 server；token 变更走热更新，不重启
            scope.launch {
                combine(
                    settings.bindHost,
                    settings.serverPort,
                    settings.lanTlsEnabled,
                    settings.tlsPort,
                ) { host, port, tls, tlsPort -> ServerConfig(host, port, tls, tlsPort) }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect {
                        if (server.running.value) {
                            AppLogger.log("INFO", "Service", "settings changed, restarting server")
                            server.stop()
                            server.start()
                        }
                    }
            }

            // 功能矩阵变化 → 重同步工具列表
            scope.launch {
                settings.featureMatrix.drop(1).collect {
                    if (server.running.value) {
                        AppLogger.log("INFO", "Service", "feature matrix changed, syncing tools")
                        app.container.toolController.syncTools()
                    }
                }
            }

            // token 变更 → 热推送给 :log 日志服务（主 server 不重启，见 McpHttpServer 热更新；
            // 配置整包下发，避免 :log 进程读陈旧 DataStore 快照）
            scope.launch {
                settings.accessToken.drop(1).collect {
                    if (settings.logServerEnabled.first()) {
                        LogServerLauncher.pushConfig(this@McpServerService, settings)
                    }
                }
            }

            // 调试配置（模式/免 token/绑定）→ 重启 MCP server 与日志服务
            // （两者都在启动时读快照；会话丢失是已知行为；日志服务快照走 intent extra，
            // 因为 :log 进程的 DataStore 多进程实例读不到主进程刚写入的值）
            scope.launch {
                combine(
                    settings.debugMode,
                    settings.debugNoTokenMCP,
                    settings.debugNoTokenLogs,
                    settings.debugBind,
                ) { mode, noMCP, noLogs, bind -> DebugConfig(mode, noMCP, noLogs, bind) }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect {
                        AppLogger.log("INFO", "Service", "debug config changed, restarting servers")
                        if (server.running.value) {
                            server.stop()
                            server.start()
                        }
                        if (settings.logServerEnabled.first()) {
                            LogServerLauncher.restart(this@McpServerService, settings)
                        }
                    }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        val app = application as AndroidMcpApp
        scope.cancel()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            app.container.httpServer.stop()
        }
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mcp)
            .setContentTitle("Android MCP")
            .setContentText("MCP server 运行中")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "MCP Server",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }
}
