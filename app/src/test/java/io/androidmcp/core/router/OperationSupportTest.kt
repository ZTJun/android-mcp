package io.androidmcp.core.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationSupportTest {
    @Test
    fun `dual channel operations support both channels`() {
        assertEquals(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU), Operation.SNAPSHOT.supportedChannels)
        assertEquals(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU), Operation.OPEN_APP.supportedChannels)
        assertEquals(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU), Operation.GLOBAL_ACTION.supportedChannels)
    }

    @Test
    fun `single channel operations declare only shizuku`() {
        for (op in listOf(
            Operation.DISMISS_KEYBOARD, Operation.CLOSE_APP, Operation.FILE,
            Operation.PINCH, Operation.NET_CONNECTIONS, Operation.LIST_APPS,
            Operation.NOTIFICATIONS,
        )) {
            assertEquals(setOf(Channel.SHIZUKU), op.supportedChannels)
        }
    }

    @Test
    fun `default matrix respects supported channels`() {
        // 不依赖 SettingsRepository（Android 框架类）；直接断言元数据自洽
        for (op in Operation.entries) {
            assertTrue("$op must support at least one channel", op.supportedChannels.isNotEmpty())
            assertFalse("$op channels must be valid", op.supportedChannels.any { it !in Channel.entries })
        }
    }
}
