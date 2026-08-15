package io.androidmcp.core.mcp

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.netty.handler.ssl.SslHandler
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class McpHttpServer(
    private val toolController: McpToolController,
    private val settings: SettingsRepository,
    private val tlsCert: TlsCertManager,
) {

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private var engines: List<EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>> = emptyList()

    @Volatile
    private var currentToken: String = ""

    /** 启动快照：调试模式下免 token 放行；变更走 McpServerService 重启（token 热更新不受影响） */
    @Volatile
    private var noTokenAllowed = false

    private val scope = CoroutineScope(SupervisorJob())
    private var tokenCollector: Job? = null

    private data class EngineSpec(
        val engine: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>,
        val listen: String,
    )

    suspend fun start() {
        stop()
        val debugMode = settings.debugMode.first()
        val host = if (debugMode) settings.debugBind.first() else settings.bindHost.first()
        val port = settings.serverPort.first()
        val tlsOn = settings.lanTlsEnabled.first() && host == SettingsRepository.BIND_DUAL_STACK
        val tlsPort = settings.tlsPort.first()
        currentToken = settings.ensureToken()
        noTokenAllowed = debugMode && settings.debugNoTokenMCP.first()

        toolController.syncTools()

        val candidates = mutableListOf<EngineSpec>()
        when {
            host == SettingsRepository.BIND_LOCALHOST -> {
                // 本机模式：仅 loopback plain
                candidates += plain(SettingsRepository.BIND_LOCALHOST, port)
            }
            !tlsOn -> {
                // 局域网且 TLS 关闭：单 plain 引擎（现状）
                candidates += plain(host, port)
            }
            else -> {
                // 局域网且 TLS 开启：plain loopback + TLS 双栈；TLS 材料缺失时回退 plain loopback
                if (tlsPort != port) {
                    candidates += plain(SettingsRepository.BIND_LOCALHOST, port)
                } else {
                    AppLogger.log("WARN", "Http", "tlsPort equals serverPort, plain engine skipped (TLS preferred)")
                }
                val tlsEngine = tls(tlsPort)
                if (tlsEngine != null) {
                    candidates += tlsEngine
                } else if (tlsPort == port) {
                    // TLS 引擎不可用且 plain 已跳过：回退 plain loopback 保底
                    AppLogger.log("ERROR", "Http", "TLS engine unavailable, falling back to plain localhost")
                    candidates += plain(SettingsRepository.BIND_LOCALHOST, port)
                }
            }
        }

        val started = mutableListOf<EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>>()
        for (spec in candidates) {
            try {
                spec.engine.start(wait = false)
                started += spec.engine
                AppLogger.log("INFO", "Http", "MCP engine listening on ${spec.listen}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.log("ERROR", "Http", "engine start failed (${spec.listen}): ${e.message}")
            }
        }
        engines = started
        _running.value = started.isNotEmpty()

        tokenCollector?.cancel()
        tokenCollector = scope.launch {
            settings.accessToken.collect { currentToken = it }
        }
    }

    suspend fun stop() {
        tokenCollector?.cancel()
        tokenCollector = null
        for (engine in engines) {
            try {
                engine.stop(100, 500)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.log("ERROR", "Http", "engine stop failed: ${e.message}")
            }
        }
        engines = emptyList()
        if (_running.value) {
            _running.value = false
            AppLogger.log("INFO", "Http", "MCP server stopped")
        }
    }

    private fun plain(host: String, port: Int): EngineSpec {
        val engine = buildEngine(host, port, isTls = false)
            ?: error("plain engine build must not fail")
        return EngineSpec(engine, "$host:$port")
    }

    private fun tls(tlsPort: Int): EngineSpec? {
        val engine = buildEngine(SettingsRepository.BIND_DUAL_STACK, tlsPort, isTls = true)
            ?: return null
        return EngineSpec(engine, "TLS ${SettingsRepository.BIND_DUAL_STACK}:$tlsPort")
    }

    private fun buildEngine(
        host: String,
        port: Int,
        isTls: Boolean,
    ): EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? {
        val server = embeddedServer(Netty, host = host, port = port) {
            module(host, isTls, allowQueryToken = isTls)
        }
        if (isTls) {
            // 软件密钥 + PKCS12（可导出），走 Ktor 标准 sslConnector 路径（Netty 内存 keystore 拷贝不再受限）
            val material = tlsCert.tlsMaterial()
            if (material == null) {
                AppLogger.log("ERROR", "Http", "TLS material unavailable, TLS engine skipped")
                return null
            }
            server.engineConfig.connectors.clear()
            server.engineConfig.sslConnector(
                keyStore = material.keyStore,
                keyAlias = material.alias,
                keyStorePassword = { material.password },
                privateKeyPassword = { material.password },
            ) {
                this.host = host
                this.port = port
                enabledProtocols = listOf("TLSv1.3", "TLSv1.2")
            }
            // 握手可观测性：Ktor 已先挂好 "ssl" handler，此处补超时与成败日志
            server.engineConfig.channelPipelineConfig = { pipeline ->
                val ssl = pipeline.get(SslHandler::class.java)
                if (ssl != null) {
                    ssl.setHandshakeTimeout(10, TimeUnit.SECONDS)
                    ssl.handshakeFuture().addListener { f ->
                        if (f.isSuccess) {
                            AppLogger.log("INFO", "Http", "TLS handshake OK")
                        } else {
                            AppLogger.log("WARN", "Http", "TLS handshake failed: ${f.cause()}")
                        }
                    }
                }
            }
        }
        return server
    }

    private fun Application.module(host: String, isTls: Boolean, allowQueryToken: Boolean) {
        intercept(ApplicationCallPipeline.Setup) {
            if (call.request.path() == "/mcp" &&
                call.request.httpMethod != HttpMethod.Options &&
                !noTokenAllowed &&
                !AccessAuth.authorized(
                    call.request.header(HttpHeaders.Authorization),
                    call.request.queryParameters["token"],
                    currentToken,
                    allowQueryToken,
                )
            ) {
                call.respond(HttpStatusCode.Unauthorized, """{"error":"unauthorized"}""")
            }
        }
        install(CORS) {
            anyHost()
            allowMethod(HttpMethod.Options)
            allowMethod(HttpMethod.Get)
            allowMethod(HttpMethod.Post)
            allowMethod(HttpMethod.Delete)
            allowNonSimpleContentTypes = true
            allowHeader("Mcp-Session-Id")
            allowHeader("Mcp-Protocol-Version")
            allowHeader(HttpHeaders.Authorization)
            exposeHeader("Mcp-Session-Id")
            exposeHeader("Mcp-Protocol-Version")
        }
        mcpStreamableHttp(
            path = "/mcp",
            enableDnsRebindingProtection = !isTls && host == SettingsRepository.BIND_LOCALHOST,
        ) {
            toolController.server
        }
    }
}
