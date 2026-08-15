package io.androidmcp.core.mcp

object AccessAuth {

    fun authorized(header: String?, token: String): Boolean =
        token.isNotBlank() && header == "Bearer $token"

    fun authorized(header: String?, queryToken: String?, token: String, allowQueryToken: Boolean): Boolean {
        if (authorized(header, token)) return true
        return allowQueryToken && token.isNotBlank() && queryToken == token
    }

    fun sha256Fingerprint(der: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(der)
        return digest.joinToString(":") { byte -> "%02X".format(byte.toInt() and 0xFF) }
    }
}
