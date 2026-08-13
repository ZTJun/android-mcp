package io.androidmcp.core.router

import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceControllerTest {
    @Test
    fun `interface defines core operations`() {
        // 编译期验证接口存在（实现由各 Controller 提供）
        val ops = listOf(
            "snapshot", "tap", "swipe", "longPress", "doubleTap", "typeText", "pressKey", "screenshot", "listInstalledApps",
        )
        val methods = DeviceController::class.java.methods.map { it.name }
        assertTrue(ops.all { it in methods })
    }
}
