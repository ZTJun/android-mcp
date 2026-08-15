package io.androidmcp.core.mcp

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.router.DeviceController
import io.androidmcp.core.router.Operation
import io.androidmcp.core.router.SettingsRepositoryDelegate
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitForElementTest {

    private val screen = ScreenInfo(1080, 2400, 3f)

    private fun node(id: Long, text: String?) = UiNode(
        id = id,
        role = "TextView",
        text = text,
        bounds = Bounds(0, 0, 100, 100),
    )

    private fun tree(texts: List<String?>): UiNode = UiNode(
        id = ElementRegistry.nodeId(0, "0"),
        role = "FrameLayout",
        bounds = Bounds(0, 0, 1080, 2400),
        children = texts.mapIndexed { i, t -> node(ElementRegistry.nodeId(0, "0/$i"), t) },
    )

    private fun snap(root: UiNode?): Snapshot = Snapshot(
        packageName = "com.x",
        activity = "A",
        screen = screen,
        timestamp = System.currentTimeMillis(),
        root = root,
    )

    private inner class FakeA11y(private val snapshotProvider: suspend () -> Snapshot) : DeviceController {
        override suspend fun snapshot(): Snapshot = snapshotProvider()
        override suspend fun tap(x: Int, y: Int) {}
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {}
        override suspend fun longPress(x: Int, y: Int, durationMs: Long) {}
        override suspend fun doubleTap(x: Int, y: Int) {}
        override suspend fun typeText(text: String, targetElementId: Long?) {}
        override suspend fun pressKey(keycode: Int): Boolean = true
        override suspend fun screenshot(): ByteArray = byteArrayOf(1)
    }

    private inner class FakeShizuku : DeviceController {
        override suspend fun snapshot(): Snapshot = snap(tree(listOf("shizuku")))
        override suspend fun tap(x: Int, y: Int) {}
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {}
        override suspend fun longPress(x: Int, y: Int, durationMs: Long) {}
        override suspend fun doubleTap(x: Int, y: Int) {}
        override suspend fun typeText(text: String, targetElementId: Long?) {}
        override suspend fun pressKey(keycode: Int): Boolean = true
        override suspend fun screenshot(): ByteArray = byteArrayOf(2)
    }

    private class FakeSettings : SettingsRepositoryDelegate {
        override suspend fun enabledChannels(operation: Operation): Set<Channel> =
            if (operation == Operation.SNAPSHOT) setOf(Channel.ACCESSIBILITY) else emptySet()
        override suspend fun preferredChannel(operation: Operation): Channel? = null
    }

    private fun router(snapshotProvider: suspend () -> Snapshot): ChannelRouter =
        ChannelRouter(FakeA11y(snapshotProvider), FakeShizuku(), FakeSettings())

    @Test
    fun `event driven hit returns immediately after matching publish`() = runBlocking {
        val registry = ElementRegistry()
        registry.publish(snap(tree(listOf("waiting"))))
        val start = System.currentTimeMillis()
        val deferred = async {
            WaitForElement.wait(
                router({ snap(tree(listOf("waiting"))) }),
                registry, "target", null, null, appear = true, timeoutMs = 3_000,
            )
        }
        delay(150)
        registry.publish(snap(tree(listOf("target"))))
        val result = deferred.await()
        val elapsed = System.currentTimeMillis() - start
        assertTrue(result.first)
        assertNotNull(result.second)
        assertEquals("target", result.second!!.text)
        assertTrue("事件驱动命中应远快于 timeout，实际 $elapsed ms", elapsed < 1_000)
    }

    @Test
    fun `polling fallback catches delayed match within single deadline`() = runBlocking {
        // 事件阶段未命中（version=0 时跳过，等同超时）→ 轮询兜底，且总耗时不超过 timeoutMs
        val timeoutMs = 1_200L
        val registry = ElementRegistry()
        val start = System.currentTimeMillis()
        val router = router({
            if (System.currentTimeMillis() - start > 350) snap(tree(listOf("target")))
            else snap(tree(listOf("waiting")))
        })
        val (found, node) = WaitForElement.wait(
            router, registry, "target", null, null, appear = true, timeoutMs = timeoutMs,
        )
        val elapsed = System.currentTimeMillis() - start
        assertTrue(found)
        assertEquals("target", node?.text)
        assertTrue("总耗时 $elapsed 应 <= timeoutMs $timeoutMs", elapsed <= timeoutMs)
    }

    @Test
    fun `returns not found within timeout plus polling granularity when no match`() = runBlocking {
        // version > 0：事件阶段占用预算后轮询兜底，总量不得越过 deadline（旧实现 2×timeout 会超过该上界）
        val timeoutMs = 600L
        val registry = ElementRegistry()
        registry.publish(snap(tree(listOf("waiting"))))
        val router = router({ snap(tree(listOf("waiting"))) })
        val start = System.currentTimeMillis()
        val (found, node) = WaitForElement.wait(
            router, registry, "target", null, null, appear = true, timeoutMs = timeoutMs,
        )
        val elapsed = System.currentTimeMillis() - start
        assertFalse(found)
        assertEquals(null, node)
        assertTrue("总耗时 $elapsed 应 <= timeoutMs+500（旧实现约 2×timeout=${timeoutMs * 2}）", elapsed <= timeoutMs + 500)
    }

    @Test
    fun `polling fallback catches match after event budget exhausted`() = runBlocking {
        // version > 0：事件阶段只占 timeoutMs-reserve 预算；事件预算耗尽后轮询在预留窗口内命中
        val timeoutMs = 1_500L
        val registry = ElementRegistry()
        registry.publish(snap(tree(listOf("waiting"))))
        val start = System.currentTimeMillis()
        val router = router({
            if (System.currentTimeMillis() - start > 950) snap(tree(listOf("target")))
            else snap(tree(listOf("waiting")))
        })
        val (found, node) = WaitForElement.wait(
            router, registry, "target", null, null, appear = true, timeoutMs = timeoutMs,
        )
        val elapsed = System.currentTimeMillis() - start
        assertTrue(found)
        assertEquals("target", node?.text)
        assertTrue("总耗时 $elapsed 应 <= timeoutMs $timeoutMs", elapsed <= timeoutMs)
    }

    @Test
    fun `appear false returns true when element disappears`() = runBlocking {
        val registry = ElementRegistry()
        registry.publish(snap(tree(listOf("gone-soon"))))
        val deferred = async {
            WaitForElement.wait(
                router({ snap(tree(listOf("gone-soon"))) }),
                registry, "gone-soon", null, null, appear = false, timeoutMs = 3_000,
            )
        }
        delay(150)
        registry.publish(snap(tree(listOf("other"))))
        val result = deferred.await()
        assertTrue(result.first)
        assertEquals(null, result.second)
    }

    @Test
    fun `stale event stream falls back to full deadline polling`() = runBlocking {
        // version > 0 但 publish 已超 5s（模拟 a11y 崩溃后事件停流）→ 跳过事件阶段，轮询获得完整 deadline
        val timeoutMs = 1_000L
        val registry = ElementRegistry()
        registry.publish(snap(tree(listOf("waiting"))))
        registry.lastPublishAt = System.currentTimeMillis() - 10_000
        val start = System.currentTimeMillis()
        val router = router({
            if (System.currentTimeMillis() - start > 450) snap(tree(listOf("target")))
            else snap(tree(listOf("waiting")))
        })
        val (found, node) = WaitForElement.wait(
            router, registry, "target", null, null, appear = true, timeoutMs = timeoutMs,
        )
        val elapsed = System.currentTimeMillis() - start
        assertTrue(found)
        assertEquals("target", node?.text)
        assertTrue("停流场景轮询应在 deadline 内命中，实际 $elapsed ms", elapsed <= timeoutMs + 200)
    }

    @Test
    fun `tiny timeout with version zero returns false without throwing`() = runBlocking {
        val registry = ElementRegistry()
        val router = router({ snap(tree(listOf("waiting"))) })
        val start = System.currentTimeMillis()
        val (found, node) = WaitForElement.wait(
            router, registry, "target", null, null, appear = true, timeoutMs = 100,
        )
        val elapsed = System.currentTimeMillis() - start
        assertFalse(found)
        assertEquals(null, node)
        assertTrue("100ms 超时应快速返回，实际 $elapsed ms", elapsed < 1_200)
    }
}
