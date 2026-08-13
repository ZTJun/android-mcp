package io.androidmcp.core.di

import android.content.Context
import io.androidmcp.core.a11y.AccessibilityController
import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.mcp.McpHttpServer
import io.androidmcp.core.router.BenchmarkRunner
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.core.shizuku.ShizukuController
import io.androidmcp.core.shizuku.ShizukuManager

class AppContainer(context: Context) {
    val settings = SettingsRepository(context.applicationContext)
    val httpServer = McpHttpServer()

    val registry = ElementRegistry()
    val a11yController = AccessibilityController(registry)
    val shizuku = ShizukuManager(context.applicationContext)
    val shizukuController = ShizukuController(shizuku)

    val router = ChannelRouter()
    val benchmark = BenchmarkRunner(router, settings)

    // M3+ 逐步填充：registry、shizuku、controllers、router、benchmark、mcp server
    // M5: val router = ChannelRouter(a11yController, shizukuController, settings)
    // M6: val toolController = McpToolController(router, settings, registry)
    // M6: val httpServer = McpHttpServer(toolController, settings)
}
