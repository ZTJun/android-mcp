package io.androidmcp.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerEndpointTest {
    @Test
    fun `tls url includes token and fingerprint`() {
        val url = ServerEndpoint.qrContent(
            tlsEnabled = true,
            ip = "192.168.1.10",
            httpPort = 8080,
            tlsPort = 8443,
            token = "tok",
            fingerprint = "AB:CD",
        )
        assertEquals("https://192.168.1.10:8443/mcp?token=tok&fp=AB:CD", url)
    }

    @Test
    fun `tls url omits fp parameter when fingerprint null`() {
        val url = ServerEndpoint.qrContent(
            tlsEnabled = true,
            ip = "192.168.1.10",
            httpPort = 8080,
            tlsPort = 8443,
            token = "tok",
            fingerprint = null,
        )
        assertEquals("https://192.168.1.10:8443/mcp?token=tok", url)
    }

    @Test
    fun `plain http url contains no token`() {
        val url = ServerEndpoint.qrContent(
            tlsEnabled = false,
            ip = "192.168.1.10",
            httpPort = 8080,
            tlsPort = 8443,
            token = "tok",
            fingerprint = "AB:CD",
        )
        assertEquals("http://192.168.1.10:8080/mcp", url)
    }

    @Test
    fun `null ip returns null`() {
        assertNull(ServerEndpoint.qrContent(true, null, 8080, 8443, "tok", "AB:CD"))
        assertNull(ServerEndpoint.qrContent(false, null, 8080, 8443, "tok", null))
    }
}
