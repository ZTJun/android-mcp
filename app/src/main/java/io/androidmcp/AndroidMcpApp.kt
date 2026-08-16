package io.androidmcp

import android.app.Application
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.mcp.TlsCertManager
import io.androidmcp.core.tick.UiTicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AndroidMcpApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // :log 等子进程不初始化 container（getProcessName 可能为 null，兜底按主进程处理）
        val processName = getProcessName() ?: packageName
        if (processName != packageName) return
        instance = this
        AppLogger.init(this)
        UiTicker.start()
        container = AppContainer(this)
        // 打包 Conscrypt 需在平台 provider 前注册（修 KTOR-5065 ALPN 断言），早于任何 server 启动
        TlsCertManager.ensureConscryptProvider()
        appScope.launch {
            try {
                container.settings.ensureToken()
            } catch (e: Exception) {
                AppLogger.log("WARN", "Startup", "ensureToken failed: ${e.message}")
            }
            // 等待双通道就绪（最长 30s），若尚未测过基准则自动测试
            val bothReady = withTimeoutOrNull(30_000) {
                while (!(container.a11yController.connected.value && container.shizuku.pingBinder())) {
                    delay(500)
                }
                true
            }
            if (bothReady == true &&
                container.settings.benchmarkResults.first().isEmpty() &&
                container.settings.featureMatrix.first().values.any { it.isNotEmpty() }
            ) {
                AppLogger.log("INFO", "Startup", "running initial benchmark")
                container.benchmark.run()
            } else if (bothReady != true) {
                AppLogger.log("INFO", "Startup", "channels not ready, skip auto benchmark")
            }
        }
    }

    companion object {
        lateinit var instance: AndroidMcpApp
            private set
    }
}
