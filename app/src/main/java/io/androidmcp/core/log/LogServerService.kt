package io.androidmcp.core.log

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import io.androidmcp.core.settings.SettingsRepository
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.withCharset
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import java.io.File
import java.io.RandomAccessFile

object LogServerLauncher {
    fun stop(context: Context) {
        context.stopService(Intent(context, LogServerService::class.java))
    }

    /**
     * 启动/热更新日志服务：配置全部由主进程 DataStore（实时）读出并经 intent extra 下发。
     * 不要走无 extra 的 startService——:log 进程内 DataStore 是多进程实例、非实时，
     * 同进程重读会拿到陈旧快照（曾实测把危险调试配置"恢复"回去）。
     */
    suspend fun start(context: Context, settings: SettingsRepository) {
        context.startService(configIntent(context, settings))
    }

    /** 主进程配置（token/调试快照）变更后推送；服务未运行则拉起 */
    suspend fun pushConfig(context: Context, settings: SettingsRepository) {
        context.startService(configIntent(context, settings))
    }

    suspend fun restart(context: Context, settings: SettingsRepository) {
        stop(context)
        context.startService(configIntent(context, settings))
    }

    private suspend fun configIntent(context: Context, settings: SettingsRepository): Intent =
        Intent(context, LogServerService::class.java).apply {
            putExtra(LogServerService.EXTRA_TOKEN, settings.accessToken.first())
            val mode = settings.debugMode.first()
            putExtra(LogServerService.EXTRA_DEBUG_MODE, mode)
            if (mode) {
                putExtra(LogServerService.EXTRA_NO_TOKEN_LOGS, settings.debugNoTokenLogs.first())
                putExtra(LogServerService.EXTRA_DEBUG_BIND, settings.debugBind.first())
            }
        }
}

class LogServerService : Service() {

    companion object {
        const val PORT = 8081
        const val DEFAULT_TAIL = 100
        const val MAX_TAIL = 5000
        const val STREAM_INITIAL_LINES = 100
        const val STREAM_POLL_MS = 500L
        const val EXTRA_TOKEN = "extra_token"
        const val EXTRA_DEBUG_MODE = "extra_debug_mode"
        const val EXTRA_NO_TOKEN_LOGS = "extra_no_token_logs"
        const val EXTRA_DEBUG_BIND = "extra_debug_bind"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    @Volatile
    private var started = false

    @Volatile
    private var token: String = ""

    /** 启动快照：主进程调试配置变更会重启本服务；401 拦截按快照放行，token 热推送不变 */
    @Volatile
    private var noToken = false

    @Volatile
    private var host = SettingsRepository.BIND_LOCALHOST

    private val logFile: File
        get() = File(filesDir, "logs/latest.log")

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val hasConfig = intent?.hasExtra(EXTRA_DEBUG_MODE) == true
        scope.launch {
            try {
                intent?.getStringExtra(EXTRA_TOKEN)?.let { token = it }
                val (debugMode, newNoToken, newHost) = if (hasConfig) {
                    val mode = intent.getBooleanExtra(EXTRA_DEBUG_MODE, false)
                    Triple(
                        mode,
                        mode && intent.getBooleanExtra(EXTRA_NO_TOKEN_LOGS, false),
                        if (mode) {
                            intent.getStringExtra(EXTRA_DEBUG_BIND) ?: SettingsRepository.BIND_LOCALHOST
                        } else {
                            SettingsRepository.BIND_LOCALHOST
                        },
                    )
                } else if (!started) {
                    // 无 extra 且首次启动（START_STICKY 重启/旧调用方）：进程新鲜，DataStore 读值可信
                    val settings = SettingsRepository(applicationContext)
                    if (token.isBlank()) token = settings.accessToken.first()
                    val mode = settings.debugMode.first()
                    Triple(
                        mode,
                        mode && settings.debugNoTokenLogs.first(),
                        if (mode) settings.debugBind.first() else SettingsRepository.BIND_LOCALHOST,
                    )
                } else {
                    // 已运行且无配置 extra：保持现有配置，绝不重读 DataStore（陈旧快照会重放危险配置）
                    if (token.isBlank()) {
                        token = SettingsRepository(applicationContext).accessToken.first()
                    }
                    return@launch
                }
                if (!started || newNoToken != noToken || newHost != host) {
                    noToken = newNoToken
                    host = newHost
                    android.util.Log.i("LogServer", "starting engine host=$host noToken=$noToken debugMode=$debugMode")
                    startEngine()
                    started = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("LogServer", "start failed", e)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            engine?.stop(100, 500)
            engine = null
        }
        super.onDestroy()
    }

    private fun startEngine() {
        engine?.stop(100, 500)
        engine = null
        val file = logFile
        engine = embeddedServer(CIO, host = host, port = PORT) {
            intercept(ApplicationCallPipeline.Setup) {
                if (!noToken && !authorized(call.request.header(HttpHeaders.Authorization), token)) {
                    call.respond(HttpStatusCode.Unauthorized, """{"error":"unauthorized"}""")
                }
            }
            routing {
                get("/logs") {
                    val raw = call.request.queryParameters["tail"]?.toIntOrNull() ?: DEFAULT_TAIL
                    val n = if (raw in 1..MAX_TAIL) raw else DEFAULT_TAIL
                    val lines = AppLogger.readTailLines(file, n)
                    call.respondText(
                        lines.joinToString("\n").let { if (lines.isEmpty()) it else "$it\n" },
                        ContentType.Text.Plain.withCharset(Charsets.UTF_8),
                    )
                }
                get("/logs/stream") {
                    call.respond(HttpStatusCode.OK, object : OutgoingContent.WriteChannelContent() {
                        override val contentType = ContentType.Text.EventStream

                        override suspend fun writeTo(channel: ByteWriteChannel) {
                            try {
                                for (line in AppLogger.readTailLines(file, STREAM_INITIAL_LINES)) {
                                    channel.writeFully("data: $line\n\n".toByteArray())
                                }
                                channel.flush()
                                var offset = file.length()
                                val pending = StringBuilder()
                                while (!channel.isClosedForWrite) {
                                    delay(STREAM_POLL_MS.milliseconds)
                                    val len = file.length()
                                    if (len < offset) {
                                        offset = 0
                                        pending.setLength(0)
                                    }
                                    if (len > offset) {
                                        val chunk = readRange(file, offset, len) ?: continue
                                        offset = len
                                        pending.append(chunk)
                                        while (true) {
                                            val nl = pending.indexOf('\n')
                                            if (nl < 0) break
                                            val line = pending.substring(0, nl)
                                            pending.delete(0, nl + 1)
                                            channel.writeFully("data: $line\n\n".toByteArray())
                                        }
                                        channel.flush()
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                            }
                        }
                    })
                }
            }
        }
        engine?.start(wait = false)
    }

    private fun readRange(file: File, from: Long, to: Long): String? =
        try {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(from)
                val size = (to - from).toInt()
                val buf = ByteArray(size)
                var read = 0
                while (read < size) {
                    val r = raf.read(buf, read, size - read)
                    if (r < 0) break
                    read += r
                }
                String(buf, 0, read, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }

    private fun authorized(header: String?, token: String): Boolean =
        token.isNotBlank() && header == "Bearer $token"
}
