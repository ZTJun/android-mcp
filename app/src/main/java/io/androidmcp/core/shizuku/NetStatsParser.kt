package io.androidmcp.core.shizuku

object NetStatsParser {
    fun parse(text: String): Map<Int, Pair<Long, Long>> {
        val result = LinkedHashMap<Int, Pair<Long, Long>>()
        var currentUid: Int? = null
        var rx = 0L
        var tx = 0L
        fun flush() {
            val uid = currentUid
            if (uid != null) {
                val prev = result[uid] ?: (0L to 0L)
                result[uid] = prev.first + rx to prev.second + tx
            }
            rx = 0L; tx = 0L
        }
        for (line in text.lineSequence()) {
            val uidMatch = Regex("""^\s*Uid:\s*(\d+)""").find(line)
            if (uidMatch != null) {
                flush()
                currentUid = uidMatch.groupValues[1].toIntOrNull()
                continue
            }
            if (currentUid != null) {
                Regex("""rxBytes=(\d+)""").find(line)?.let { rx += it.groupValues[1].toLong() }
                Regex("""txBytes=(\d+)""").find(line)?.let { tx += it.groupValues[1].toLong() }
            }
        }
        flush()
        return result
    }
}
