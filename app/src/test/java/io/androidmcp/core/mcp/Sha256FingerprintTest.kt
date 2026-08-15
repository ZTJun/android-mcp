package io.androidmcp.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Test

class Sha256FingerprintTest {
    @Test
    fun `sha256 of hello matches known vector`() {
        val expected = "2C:F2:4D:BA:5F:B0:A3:0E:26:E8:3B:2A:C5:B9:E2:9E:1B:16:1E:5C:1F:A7:42:5E:73:04:33:62:93:8B:98:24"
        assertEquals(expected, AccessAuth.sha256Fingerprint("hello".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `sha256 of abc matches known vector`() {
        val expected = "BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD"
        assertEquals(expected, AccessAuth.sha256Fingerprint("abc".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `sha256 of empty array matches known vector`() {
        val expected = "E3:B0:C4:42:98:FC:1C:14:9A:FB:F4:C8:99:6F:B9:24:27:AE:41:E4:64:9B:93:4C:A4:95:99:1B:78:52:B8:55"
        assertEquals(expected, AccessAuth.sha256Fingerprint(ByteArray(0)))
    }
}
