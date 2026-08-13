package io.androidmcp.core.router

import io.androidmcp.core.model.Snapshot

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
}
