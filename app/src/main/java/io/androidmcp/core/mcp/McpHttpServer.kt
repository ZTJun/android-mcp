package io.androidmcp.core.mcp

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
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
) {

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    @Volatile
    private var currentToken: String = ""

    /** 启动快照：调试模式下免 token 放行；变更走 McpServerService 重启（token 热更新不受影响） */
    @Volatile
    private var noTokenAllowed = false

    private val scope = CoroutineScope(SupervisorJob())
    private var tokenCollector: Job? = null

    suspend fun start() {
        stop()
        val debugMode = settings.debugMode.first()
        val host = if (debugMode) settings.debugBind.first() else settings.bindHost.first()
        val port = settings.serverPort.first()
        currentToken = settings.ensureToken()
        noTokenAllowed = debugMode && settings.debugNoTokenMCP.first()

        toolController.syncTools()

        engine = embeddedServer(CIO, host = host, port = port) {
            intercept(ApplicationCallPipeline.Setup) {
                if (call.request.path() == "/mcp" &&
                    call.request.httpMethod != HttpMethod.Options &&
                    !noTokenAllowed &&
                    !authorized(call.request.header(HttpHeaders.Authorization), currentToken)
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
                enableDnsRebindingProtection = host == "127.0.0.1",
            ) {
                toolController.server
            }
        }
        engine?.start(wait = false)
        _running.value = true
        AppLogger.log("INFO", "Http", "MCP server listening on $host:$port")

        tokenCollector?.cancel()
        tokenCollector = scope.launch {
            settings.accessToken.collect { currentToken = it }
        }
    }

    suspend fun stop() {
        tokenCollector?.cancel()
        tokenCollector = null
        engine?.stop(100, 500)
        engine = null
        if (_running.value) {
            _running.value = false
            AppLogger.log("INFO", "Http", "MCP server stopped")
        }
    }

    companion object {
        /** 纯函数便于单测 */
        fun authorized(header: String?, token: String): Boolean =
            token.isNotBlank() && header == "Bearer $token"
    }
}
