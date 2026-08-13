package io.androidmcp.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class UiModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `snapshot serializes and deserializes round-trip`() {
        val snap = Snapshot(
            packageName = "com.example",
            activity = "MainActivity",
            screen = ScreenInfo(1080, 2400, 3.0f),
            timestamp = 123L,
            root = UiNode(
                id = 1L,
                role = "Button",
                text = "发送",
                clickable = true,
                bounds = Bounds(280, 450, 720, 530),
                children = emptyList(),
            ),
        )
        val encoded = json.encodeToString(Snapshot.serializer(), snap)
        val decoded = json.decodeFromString(Snapshot.serializer(), encoded)
        assertEquals(snap, decoded)
    }

    @Test
    fun `bounds center and size`() {
        val b = Bounds(280, 450, 720, 530)
        assertEquals(440, b.width)
        assertEquals(80, b.height)
        assertEquals(500, b.centerX())
        assertEquals(490, b.centerY())
    }
}
