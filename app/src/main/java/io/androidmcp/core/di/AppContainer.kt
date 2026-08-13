package io.androidmcp.core.di

import android.content.Context
import io.androidmcp.core.mcp.McpHttpServer
import io.androidmcp.core.settings.SettingsRepository

class AppContainer(context: Context) {
    val settings = SettingsRepository(context.applicationContext)
    val httpServer = McpHttpServer()

    // M3+ 逐步填充：registry、shizuku、controllers、router、benchmark、mcp server
    // M5: val router = ChannelRouter(a11yController, shizukuController, settings)
    // M6: val toolController = McpToolController(router, settings, registry)
    // M6: val httpServer = McpHttpServer(toolController, settings)
}
