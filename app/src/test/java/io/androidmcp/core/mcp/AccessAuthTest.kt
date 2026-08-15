package io.androidmcp.core.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessAuthTest {
    @Test
    fun `header auth accepts matching bearer token`() {
        assertTrue(AccessAuth.authorized("Bearer abc123", "abc123"))
    }

    @Test
    fun `header auth rejects wrong or missing header`() {
        assertFalse(AccessAuth.authorized("Bearer wrong", "abc123"))
        assertFalse(AccessAuth.authorized(null, "abc123"))
        assertFalse(AccessAuth.authorized("abc123", "abc123"))
    }

    @Test
    fun `header auth rejects blank token`() {
        assertFalse(AccessAuth.authorized("Bearer x", ""))
        assertFalse(AccessAuth.authorized("Bearer x", "  "))
    }

    @Test
    fun `query token accepted when header invalid and allowed`() {
        assertTrue(AccessAuth.authorized("Bearer wrong", "abc123", "abc123", true))
        assertTrue(AccessAuth.authorized(null, "abc123", "abc123", true))
    }

    @Test
    fun `query token rejected when disallowed`() {
        assertFalse(AccessAuth.authorized(null, "abc123", "abc123", false))
        assertFalse(AccessAuth.authorized("Bearer wrong", "abc123", "abc123", false))
    }

    @Test
    fun `query token rejected when token blank`() {
        assertFalse(AccessAuth.authorized(null, "abc123", "", true))
    }

    @Test
    fun `null query token is handled`() {
        assertFalse(AccessAuth.authorized(null, null, "abc123", true))
    }
}
