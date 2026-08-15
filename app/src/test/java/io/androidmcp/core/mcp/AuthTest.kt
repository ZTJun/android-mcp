package io.androidmcp.core.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {
    @Test
    fun `authorized accepts matching bearer token`() {
        assertTrue(AccessAuth.authorized("Bearer abc123", "abc123"))
    }

    @Test
    fun `authorized rejects wrong or missing header`() {
        assertFalse(AccessAuth.authorized("Bearer wrong", "abc123"))
        assertFalse(AccessAuth.authorized(null, "abc123"))
        assertFalse(AccessAuth.authorized("abc123", "abc123"))
    }

    @Test
    fun `authorized rejects empty token config`() {
        assertFalse(AccessAuth.authorized("Bearer x", ""))
    }
}
