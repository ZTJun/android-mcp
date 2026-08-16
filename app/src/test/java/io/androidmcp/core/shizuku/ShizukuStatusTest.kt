package io.androidmcp.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Test

class ShizukuStatusTest {

    @Test
    fun `binder dead means not running regardless of permission flag`() {
        assertEquals(ShizukuStatus.NOT_RUNNING, deriveShizukuStatus(binderAlive = false, permissionGranted = true))
        assertEquals(ShizukuStatus.NOT_RUNNING, deriveShizukuStatus(binderAlive = false, permissionGranted = false))
    }

    @Test
    fun `alive without permission means running unauthorized`() {
        assertEquals(ShizukuStatus.RUNNING_UNAUTHORIZED, deriveShizukuStatus(binderAlive = true, permissionGranted = false))
    }

    @Test
    fun `alive with permission means ready`() {
        assertEquals(ShizukuStatus.READY, deriveShizukuStatus(binderAlive = true, permissionGranted = true))
    }
}
