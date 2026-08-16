package io.androidmcp.core.settings

import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.router.toCodec
import io.androidmcp.core.router.toMatrix
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class MatrixCodecTest {
    @Test
    fun `matrix encodes and decodes round-trip`() {
        val matrix = mapOf(
            Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU),
            Operation.TYPE_TEXT to setOf(Channel.ACCESSIBILITY),
        )
        val encoded = matrix.toCodec()
        val decoded = encoded.toMatrix()
        assertEquals(matrix, decoded)
    }

    @Test
    fun `empty channels decode to empty set`() {
        val matrix = mapOf(Operation.TAP to emptySet<Channel>())
        val decoded = matrix.toCodec().toMatrix()
        assertEquals(emptySet<Channel>(), decoded[Operation.TAP])
    }

    @Test
    fun `new operations round-trip through codec`() {
        val matrix = Operation.entries.associateWith { it.supportedChannels }
        val decoded = matrix.toCodec().toMatrix()
        assertEquals(matrix, decoded)
    }
}
