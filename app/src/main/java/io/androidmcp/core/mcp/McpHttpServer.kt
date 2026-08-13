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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

class McpHttpServer(
    private val toolController: McpToolController,
    private val settings: SettingsRepository,
) {

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    suspend fun start() {
        stop()
        val host = settings.bindHost.first()
        val port = settings.serverPort.first()
        val token = settings.ensureToken()

        toolController.syncTools()

        engine = embeddedServer(CIO, host = host, port = port) {
            intercept(ApplicationCallPipeline.Setup) {
                if (call.request.path() == "/mcp" &&
                    call.request.httpMethod != HttpMethod.Options &&
                    !authorized(call.request.header(HttpHeaders.Authorization), token)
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
    }

    suspend fun stop() {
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
