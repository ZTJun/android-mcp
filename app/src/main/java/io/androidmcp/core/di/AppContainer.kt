package io.androidmcp.core.di

import android.content.Context
import io.androidmcp.core.a11y.AccessibilityController
import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.mcp.McpHttpServer
import io.androidmcp.core.mcp.McpToolController
import io.androidmcp.core.mcp.TlsCertManager
import io.androidmcp.core.notification.NotificationProvider
import io.androidmcp.core.router.BenchmarkRunner
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.settings.SettingsRepository
import io.androidmcp.core.shizuku.ShizukuController
import io.androidmcp.core.shizuku.ShizukuManager

class AppContainer(context: Context) {
    val settings = SettingsRepository(context.applicationContext)

    val registry = ElementRegistry()
    val a11yController = AccessibilityController(registry)
    val shizuku = ShizukuManager(context.applicationContext)
    val shizukuController = ShizukuController(shizuku)

    val router = ChannelRouter(a11yController, shizukuController, settings)
    val benchmark = BenchmarkRunner(router, settings)
    val notificationProvider = NotificationProvider(context.applicationContext)
    val toolController = McpToolController(router, settings, notificationProvider)
    val tlsCert = TlsCertManager(context.applicationContext)
    val httpServer = McpHttpServer(toolController, settings, tlsCert)

    // M6: val toolController = McpToolController(router, settings, registry)
    // M6: val httpServer = McpHttpServer(toolController, settings)
}
