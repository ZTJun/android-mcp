package io.androidmcp.core.router

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.FileEntry
import io.androidmcp.core.model.FileRead
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.TcpConnection

class ChannelFailureException(
    val operation: Operation,
    cause: Throwable?,
) : Exception("所有通道均失败: ${operation.name} (${cause?.message})", cause)

class FeatureDisabledException(
    val operation: Operation,
) : Exception("功能未启用: ${operation.name}（请在设置中至少勾选一个通道实现）")

/** 供 ChannelRouter 单测注入假设置；SettingsRepository 实现本接口 */
interface SettingsRepositoryDelegate {
    suspend fun enabledChannels(operation: Operation): Set<Channel>
    suspend fun preferredChannel(operation: Operation): Channel?
}

class ChannelRouter(
    private val a11y: DeviceController,
    private val shizuku: DeviceController,
    private val settings: SettingsRepositoryDelegate,
) {

    suspend fun snapshot(forced: Channel? = null): Snapshot =
        execute(Operation.SNAPSHOT, forced, { a11y.snapshot() }, { shizuku.snapshot() })

    suspend fun tap(x: Int, y: Int, forced: Channel? = null): Unit =
        execute(Operation.TAP, forced, { a11y.tap(x, y) }, { shizuku.tap(x, y) })

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long, forced: Channel? = null): Unit =
        execute(Operation.SWIPE, forced, { a11y.swipe(x1, y1, x2, y2, durationMs) }, { shizuku.swipe(x1, y1, x2, y2, durationMs) })

    suspend fun longPress(x: Int, y: Int, durationMs: Long, forced: Channel? = null): Unit =
        execute(Operation.LONG_PRESS, forced, { a11y.longPress(x, y, durationMs) }, { shizuku.longPress(x, y, durationMs) })

    suspend fun doubleTap(x: Int, y: Int, forced: Channel? = null): Unit =
        execute(Operation.DOUBLE_TAP, forced, { a11y.doubleTap(x, y) }, { shizuku.doubleTap(x, y) })

    suspend fun typeText(text: String, targetElementId: Long? = null, forced: Channel? = null): Unit =
        execute(Operation.TYPE_TEXT, forced, { a11y.typeText(text, targetElementId) }, { shizuku.typeText(text, targetElementId) })

    suspend fun pressKey(keycode: Int, forced: Channel? = null): Boolean =
        execute(Operation.PRESS_KEY, forced, { a11y.pressKey(keycode) }, { shizuku.pressKey(keycode) }, isSuccess = { it })

    suspend fun screenshot(forced: Channel? = null): ByteArray =
        execute(Operation.SCREENSHOT, forced, { a11y.screenshot() }, { shizuku.screenshot() })

    /** 应用列表为 Shizuku 专属操作；a11y 无实现，仅校验矩阵是否启用 SHIZUKU */
    suspend fun listInstalledApps(): List<String> =
        shizukuOnly(Operation.LIST_APPS) { shizuku.listInstalledApps() }

    suspend fun openApp(pkg: String, forced: Channel? = null): Unit =
        execute(Operation.OPEN_APP, forced, { a11y.openApp(pkg) }, { shizuku.openApp(pkg) })

    suspend fun globalAction(action: String, forced: Channel? = null): Unit =
        execute(Operation.GLOBAL_ACTION, forced, { a11y.globalAction(action) }, { shizuku.globalAction(action) })

    suspend fun dismissKeyboard(): Unit =
        shizukuOnly(Operation.DISMISS_KEYBOARD) { shizuku.dismissKeyboard() }

    suspend fun closeApp(pkg: String): Unit =
        shizukuOnly(Operation.CLOSE_APP) { shizuku.closeApp(pkg) }

    suspend fun listFiles(path: String, recursive: Boolean): List<FileEntry> =
        shizukuOnly(Operation.FILE) { shizuku.listFiles(path, recursive) }

    suspend fun readFile(path: String, maxBytes: Int): FileRead =
        shizukuOnly(Operation.FILE) { shizuku.readFile(path, maxBytes) }

    suspend fun writeFile(path: String, content: String, append: Boolean): Unit =
        shizukuOnly(Operation.FILE) { shizuku.writeFile(path, content, append) }

    suspend fun deleteFile(path: String): Unit =
        shizukuOnly(Operation.FILE) { shizuku.deleteFile(path) }

    suspend fun downloadFile(url: String, destPath: String): Unit =
        shizukuOnly(Operation.FILE) { shizuku.downloadFile(url, destPath) }

    suspend fun pinch(scale: Float, centerX: Int, centerY: Int, durationMs: Long): Unit =
        shizukuOnly(Operation.PINCH) { shizuku.pinch(scale, centerX, centerY, durationMs) }

    suspend fun tcpConnections(): List<TcpConnection> =
        shizukuOnly(Operation.NET_CONNECTIONS) { shizuku.tcpConnections() }

    private suspend fun <T> shizukuOnly(operation: Operation, block: suspend () -> T): T {
        if (Channel.SHIZUKU !in settings.enabledChannels(operation)) {
            throw FeatureDisabledException(operation)
        }
        return block()
    }

    private suspend fun <T> execute(
        operation: Operation,
        forced: Channel?,
        a11yImpl: suspend () -> T,
        shizukuImpl: suspend () -> T,
        isSuccess: (T) -> Boolean = { true },
    ): T {
        val enabled = settings.enabledChannels(operation)
        if (enabled.isEmpty()) throw FeatureDisabledException(operation)

        val order = when {
            forced != null && forced in enabled -> listOf(forced)
            forced != null -> listOf(forced) + enabled
            else -> {
                val benchmarkPreferred = settings.preferredChannel(operation)
                val preferred = when {
                    benchmarkPreferred != null && benchmarkPreferred in enabled -> benchmarkPreferred
                    else -> enabled.first()
                }
                buildList {
                    add(preferred)
                    enabled.filter { it != preferred }.forEach { add(it) }
                }
            }
        }

        var lastError: Throwable? = null
        for (channel in order) {
            try {
                val value = when (channel) {
                    Channel.ACCESSIBILITY -> a11yImpl()
                    Channel.SHIZUKU -> shizukuImpl()
                }
                if (!isSuccess(value)) {
                    AppLogger.log("WARN", "Router", "${operation.name} -> ${channel.name} declined")
                    continue
                }
                AppLogger.log("INFO", "Router", "${operation.name} -> ${channel.name} ok")
                return value
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                AppLogger.log("WARN", "Router", "${operation.name} -> ${channel.name} failed: ${e.message}")
            }
        }
        throw ChannelFailureException(operation, lastError)
    }
}
