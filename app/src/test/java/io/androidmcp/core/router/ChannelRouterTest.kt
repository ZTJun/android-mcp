package io.androidmcp.core.router

import io.androidmcp.core.model.FileEntry
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.TcpConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class ChannelRouterTest {

    private val screen = ScreenInfo(1080, 2400, 3f)
    private val snap = Snapshot(screen = screen, timestamp = 1L)

    private inner open class FakeA11y(var healthy: Boolean = true) : DeviceController {
        val calls = mutableListOf<String>()
        override suspend fun snapshot(): Snapshot {
            calls += "snapshot"
            if (!healthy) throw IllegalStateException("a11y down")
            return snap
        }
        override suspend fun tap(x: Int, y: Int) { if (!healthy) throw IllegalStateException("a11y down") }
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {}
        override suspend fun longPress(x: Int, y: Int, durationMs: Long) {}
        override suspend fun doubleTap(x: Int, y: Int) {}
        override suspend fun typeText(text: String, targetElementId: Long?) {}
        override suspend fun pressKey(keycode: Int): Boolean = true
        override suspend fun screenshot(): ByteArray = byteArrayOf(1)
        override suspend fun openApp(packageName: String) {
            calls += "openApp:$packageName"
            throw IllegalStateException("a11y openApp unsupported")
        }
    }

    private inner open class FakeShizuku(var healthy: Boolean = true) : DeviceController {
        val calls = mutableListOf<String>()
        override suspend fun snapshot(): Snapshot {
            if (!healthy) throw IllegalStateException("shizuku down")
            return snap
        }
        override suspend fun tap(x: Int, y: Int) { if (!healthy) throw IllegalStateException("shizuku down") }
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {}
        override suspend fun longPress(x: Int, y: Int, durationMs: Long) {}
        override suspend fun doubleTap(x: Int, y: Int) {}
        override suspend fun typeText(text: String, targetElementId: Long?) {}
        override suspend fun pressKey(keycode: Int): Boolean = true
        override suspend fun screenshot(): ByteArray = byteArrayOf(2)
        override suspend fun openApp(packageName: String) { calls += "openApp:$packageName" }
        override suspend fun dismissKeyboard() { calls += "dismissKeyboard" }
        override suspend fun closeApp(packageName: String) { calls += "closeApp:$packageName" }
        override suspend fun listFiles(path: String, recursive: Boolean): List<FileEntry> {
            calls += "listFiles:$path"
            return emptyList()
        }
        override suspend fun tcpConnections(): List<TcpConnection> {
            calls += "tcpConnections"
            return emptyList()
        }
    }

    private class FakeSettings(
        private val matrix: Map<Operation, Set<Channel>>,
        private val benchmark: Map<Operation, Map<Channel, Long>> = emptyMap(),
    ) : SettingsRepositoryDelegate {
        override suspend fun enabledChannels(operation: Operation): Set<Channel> =
            matrix[operation] ?: emptySet()
        override suspend fun preferredChannel(operation: Operation): Channel? =
            benchmark[operation]?.minByOrNull { it.value }?.key
    }

    @Test
    fun `uses preferred channel from benchmark`() = runBlocking {
        val a11y = FakeA11y()
        val router = ChannelRouter(a11y, FakeShizuku(), FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
            mapOf(Operation.SNAPSHOT to mapOf(Channel.ACCESSIBILITY to 10L, Channel.SHIZUKU to 2000L)),
        ))
        val result = router.snapshot()
        assertEquals(snap, result)
        assertEquals(listOf("snapshot"), a11y.calls)
    }

    @Test
    fun `falls back when preferred channel fails`() = runBlocking {
        val a11y = FakeA11y(healthy = false)
        val shizuku = FakeShizuku()
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
            mapOf(Operation.SNAPSHOT to mapOf(Channel.ACCESSIBILITY to 10L, Channel.SHIZUKU to 2000L)),
        ))
        val result = router.snapshot()
        assertEquals(snap, result)
    }

    @Test
    fun `benchmark preferred ignored when channel disabled in matrix`() = runBlocking {
        val a11y = FakeA11y()
        val shizuku = FakeShizuku()
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.SHIZUKU)),
            mapOf(Operation.SNAPSHOT to mapOf(Channel.ACCESSIBILITY to 10L, Channel.SHIZUKU to 2000L)),
        ))
        val result = router.snapshot()
        assertEquals(snap, result)
        assertEquals(emptyList<String>(), a11y.calls)
    }

    @Test
    fun `forced channel bypasses benchmark`() = runBlocking {
        val a11y = FakeA11y()
        val shizuku = FakeShizuku(healthy = false)
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
        ))
        assertThrows(ChannelFailureException::class.java) {
            runBlocking { router.snapshot(forced = Channel.SHIZUKU) }
        }
        Unit
    }

    @Test
    fun `feature disabled when no channels enabled`() = runBlocking {
        val router = ChannelRouter(FakeA11y(), FakeShizuku(), FakeSettings(
            mapOf(Operation.SNAPSHOT to emptySet()),
        ))
        assertThrows(FeatureDisabledException::class.java) {
            runBlocking { router.snapshot() }
        }
        Unit
    }

    @Test
    fun `pressKey falls back when a11y returns false`() = runBlocking {
        val a11y = object : FakeA11y() {
            override suspend fun pressKey(keycode: Int): Boolean = false
        }
        val shizuku = object : FakeShizuku() {
            var called = false
            override suspend fun pressKey(keycode: Int): Boolean {
                called = true
                return true
            }
        }
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.PRESS_KEY to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
            mapOf(Operation.PRESS_KEY to mapOf(Channel.ACCESSIBILITY to 5L, Channel.SHIZUKU to 1000L)),
        ))
        assertTrue(router.pressKey(android.view.KeyEvent.KEYCODE_ENTER))
        assertTrue(shizuku.called)
    }

    @Test
    fun `dismiss keyboard requires shizuku enabled`() = runBlocking {
        val shizuku = FakeShizuku()
        val a11yOnly = ChannelRouter(FakeA11y(), shizuku, FakeSettings(
            mapOf(Operation.DISMISS_KEYBOARD to setOf(Channel.ACCESSIBILITY)),
        ))
        assertThrows(FeatureDisabledException::class.java) {
            runBlocking { a11yOnly.dismissKeyboard() }
        }
        assertTrue(shizuku.calls.isEmpty())

        val enabled = ChannelRouter(FakeA11y(), shizuku, FakeSettings(
            mapOf(Operation.DISMISS_KEYBOARD to setOf(Channel.SHIZUKU)),
        ))
        enabled.dismissKeyboard()
        assertEquals(listOf("dismissKeyboard"), shizuku.calls)
    }

    @Test
    fun `openApp falls back to shizuku when a11y fails`() = runBlocking {
        val a11y = FakeA11y()
        val shizuku = FakeShizuku()
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.OPEN_APP to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
        ))
        router.openApp("com.example.app")
        assertEquals(listOf("openApp:com.example.app"), a11y.calls)
        assertEquals(listOf("openApp:com.example.app"), shizuku.calls)
    }

    @Test
    fun `closeApp throws when shizuku disabled`() = runBlocking {
        val shizuku = FakeShizuku()
        val router = ChannelRouter(FakeA11y(), shizuku, FakeSettings(
            mapOf(Operation.CLOSE_APP to setOf(Channel.ACCESSIBILITY)),
        ))
        assertThrows(FeatureDisabledException::class.java) {
            runBlocking { router.closeApp("com.example.app") }
        }
        assertTrue(shizuku.calls.isEmpty())
    }

    @Test
    fun `listFiles returns shizuku result when enabled`() = runBlocking {
        val shizuku = FakeShizuku()
        val router = ChannelRouter(FakeA11y(), shizuku, FakeSettings(
            mapOf(Operation.FILE to setOf(Channel.SHIZUKU)),
        ))
        assertEquals(emptyList<FileEntry>(), router.listFiles("/sdcard", false))
        assertEquals(listOf("listFiles:/sdcard"), shizuku.calls)
    }
}
