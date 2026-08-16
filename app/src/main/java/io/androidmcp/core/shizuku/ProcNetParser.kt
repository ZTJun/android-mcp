package io.androidmcp.core.shizuku

import io.androidmcp.core.model.TcpConnection

object ProcNetParser {
    private val TCP_STATES = mapOf(
        "01" to "ESTABLISHED", "02" to "SYN_SENT", "03" to "SYN_RECV",
        "04" to "FIN_WAIT1", "05" to "FIN_WAIT2", "06" to "TIME_WAIT",
        "07" to "CLOSE", "08" to "CLOSE_WAIT", "09" to "LAST_ACK",
        "0A" to "LISTEN", "0B" to "CLOSING",
    )

    fun parse(text: String): List<TcpConnection> =
        text.lineSequence()
            .mapNotNull { parseLine(it) }
            .toList()

    private fun parseLine(line: String): TcpConnection? {
        val cols = line.trim().split(Regex("\\s+"))
        if (cols.size < 8 || !cols[1].contains(':')) return null
        val local = decode(cols[1]) ?: return null
        val remote = decode(cols[2]) ?: return null
        val uid = cols[7].toIntOrNull() ?: return null
        val state = TCP_STATES[cols[3]] ?: cols[3]
        return TcpConnection(local.first, local.second, remote.first, remote.second, state, uid)
    }

    private fun decode(hex: String): Pair<String, Int>? {
        val idx = hex.lastIndexOf(':')
        if (idx <= 0) return null
        val addrHex = hex.substring(0, idx)
        val port = hex.substring(idx + 1).toIntOrNull(16) ?: return null
        val addr = when (addrHex.length) {
            8 -> { // IPv4 小端
                val v = addrHex.toLongOrNull(16) ?: return null
                listOf(v and 0xFF, (v shr 8) and 0xFF, (v shr 16) and 0xFF, (v shr 24) and 0xFF)
                    .joinToString(".")
            }
            32 -> addrHex.chunked(4).joinToString(":") // IPv6 直接分组
            else -> return null
        }
        return addr to port
    }
}
