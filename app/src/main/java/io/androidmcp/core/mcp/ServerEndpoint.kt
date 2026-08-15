package io.androidmcp.core.mcp

object ServerEndpoint {

    fun qrContent(
        tlsEnabled: Boolean,
        ip: String?,
        httpPort: Int,
        tlsPort: Int,
        token: String,
        fingerprint: String?,
    ): String? {
        if (ip == null) return null
        return if (tlsEnabled) {
            val fp = fingerprint?.let { "&fp=$it" } ?: ""
            "https://$ip:$tlsPort/mcp?token=$token$fp"
        } else {
            "http://$ip:$httpPort/mcp"
        }
    }
}
