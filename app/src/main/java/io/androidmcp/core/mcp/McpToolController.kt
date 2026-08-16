package io.androidmcp.core.mcp

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.notification.NotificationProvider
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.router.Operation
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.core.tick.UiTicker
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 持有 MCP Server 实例，根据功能矩阵动态注册/注销工具。
 * 矩阵变化时调用 [syncTools]；已注册工具集合由内部 [registeredNames] 跟踪
 * （不依赖 SDK 查询已注册列表的 API）。
 */
class McpToolController(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
    private val notificationProvider: NotificationProvider,
) {

    private val definitions = ToolDefinitions.all()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // NLS 授权状态变化也影响 NOTIFICATIONS 工具注册（矩阵无关的注册条件）
        scope.launch {
            notificationProvider.listenerGranted.drop(1).collect {
                AppLogger.log("INFO", "Mcp", "notification listener grant changed: $it")
                syncTools()
            }
        }
    }

    val server = Server(
        serverInfo = Implementation(name = "android-mcp", version = "0.1.0"),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = true),
            ),
        ),
    )

    private val _sessionCount = MutableStateFlow(0)
    val sessionCount: StateFlow<Int> = _sessionCount.asStateFlow()

    init {
        UiTicker.register("mcp-session-count", 200) {  // 2s
            _sessionCount.value = server.sessions.size
        }
    }

    private val registeredNames = mutableSetOf<String>()

    /** 按当前矩阵同步工具列表；幂等 */
    suspend fun syncTools() {
        val desired = definitions.filter { def ->
            when {
                def.operation == null -> true
                // NOTIFICATIONS 特殊分支：NLS 已授权（主通道）或矩阵启用 shizuku 副通道
                def.operation == Operation.NOTIFICATIONS ->
                    notificationProvider.listenerGranted.value || settings.hasAnyChannel(def.operation)
                else -> settings.hasAnyChannel(def.operation)
            }
        }
        val desiredNames = desired.map { it.name }.toSet()

        val removed = registeredNames - desiredNames
        removed.forEach { server.removeTool(it) }
        registeredNames.removeAll(removed)
        removed.forEach { AppLogger.log("INFO", "Mcp", "tool removed: $it") }

        desired.filter { it.name !in registeredNames }.forEach { def ->
            server.addTool(
                name = def.name,
                description = def.description,
                inputSchema = def.schema,
            ) { request ->
                handle(def, request.arguments)
            }
            registeredNames.add(def.name)
            AppLogger.log("INFO", "Mcp", "tool registered: ${def.name}")
        }
        AppLogger.log("INFO", "Mcp", "tool sync done: ${registeredNames.size} tools")
    }

    private suspend fun handle(def: ToolDefinition, args: JsonObject?): CallToolResult {
        val start = System.currentTimeMillis()
        return try {
            val result = def.execute(router, args)
            AppLogger.log(
                "INFO", "Mcp",
                "${def.name} ok (${System.currentTimeMillis() - start}ms)",
            )
            result
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.log("ERROR", "Mcp", "${def.name} failed: ${e.message}")
            CallToolResult(
                content = listOf(
                    TextContent(
                        text = buildJsonObject {
                            put("error", JsonPrimitive(e.message ?: "unknown"))
                        }.toString(),
                    ),
                ),
                isError = true,
            )
        }
    }
}
