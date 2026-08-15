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
import io.ktor.server.application.install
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
import java.io.File
import java.io.RandomAccessFile

object LogServerLauncher {
    fun start(context: Context) {
        context.startService(Intent(context, LogServerService::class.java))
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, LogServerService::class.java))
    }

    /** 主进程 token 轮换后推送新值；服务未运行则忽略（启动时会自读） */
    fun pushToken(context: Context, token: String) {
        context.startService(
            Intent(context, LogServerService::class.java).putExtra(LogServerService.EXTRA_TOKEN, token),
        )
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
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var started = false

    @Volatile
    private var token: String = ""

    private val logFile: File
        get() = File(filesDir, "logs/latest.log")

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 主进程推送的 token 热更新（DataStore 多进程实例非实时，不能靠重读）
        intent?.getStringExtra(EXTRA_TOKEN)?.let { token = it }
        if (!started) {
            started = true
            scope.launch {
                try {
                    if (token.isBlank()) {
                        token = SettingsRepository(applicationContext).accessToken.first()
                    }
                    startEngine()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("LogServer", "start failed", e)
                    stopSelf()
                }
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
        val file = logFile
        engine = embeddedServer(CIO, host = "127.0.0.1", port = PORT) {
            intercept(ApplicationCallPipeline.Setup) {
                if (!authorized(call.request.header(HttpHeaders.Authorization), token)) {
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
                                    delay(STREAM_POLL_MS)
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
