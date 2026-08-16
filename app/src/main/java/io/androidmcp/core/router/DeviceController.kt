package io.androidmcp.core.router

import io.androidmcp.core.model.FileEntry
import io.androidmcp.core.model.FileRead
import io.androidmcp.core.model.NetUsage
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.TcpConnection

interface DeviceController {
    suspend fun snapshot(): Snapshot
    suspend fun tap(x: Int, y: Int)
    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long)
    suspend fun longPress(x: Int, y: Int, durationMs: Long)
    suspend fun doubleTap(x: Int, y: Int)
    suspend fun typeText(text: String, targetElementId: Long? = null)
    /** 返回 false 表示该通道不支持该按键（触发 router fallback） */
    suspend fun pressKey(keycode: Int): Boolean
    suspend fun screenshot(): ByteArray
    /** 默认不支持（a11y 通道无法列应用），由 Shizuku 通道实现 */
    suspend fun listInstalledApps(): List<String> =
        throw UnsupportedOperationException("当前通道不支持应用列表")

    suspend fun openApp(packageName: String): Unit =
        throw UnsupportedOperationException("当前通道不支持打开应用")

    suspend fun globalAction(action: String): Unit =
        throw UnsupportedOperationException("当前通道不支持全局动作")

    suspend fun dismissKeyboard(): Unit =
        throw UnsupportedOperationException("当前通道不支持收起键盘")

    suspend fun closeApp(packageName: String): Unit =
        throw UnsupportedOperationException("当前通道不支持关闭应用")

    suspend fun listFiles(path: String, recursive: Boolean): List<FileEntry> =
        throw UnsupportedOperationException("当前通道不支持文件列表")

    suspend fun readFile(path: String, maxBytes: Int): FileRead =
        throw UnsupportedOperationException("当前通道不支持读取文件")

    suspend fun writeFile(path: String, content: String, append: Boolean): Unit =
        throw UnsupportedOperationException("当前通道不支持写入文件")

    suspend fun deleteFile(path: String): Unit =
        throw UnsupportedOperationException("当前通道不支持删除文件")

    suspend fun downloadFile(url: String, destPath: String): Unit =
        throw UnsupportedOperationException("当前通道不支持下载文件")

    suspend fun pinch(scale: Float, centerX: Int, centerY: Int, durationMs: Long): Unit =
        throw UnsupportedOperationException("当前通道不支持捏合")

    suspend fun netUsage(): NetUsage =
        throw UnsupportedOperationException("当前通道不支持网络用量")

    suspend fun tcpConnections(): List<TcpConnection> =
        throw UnsupportedOperationException("当前通道不支持连接列表")
}
