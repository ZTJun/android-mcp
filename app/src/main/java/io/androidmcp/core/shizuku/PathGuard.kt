package io.androidmcp.core.shizuku

object PathGuard {
    val allowPrefixes: List<String> = listOf(
        "/sdcard/", "/storage/emulated/0/", "/data/local/tmp/",
    )

    private val SHELL_META = Regex("[';`$|&<>\\n\\r\\\\]")

    fun normalize(raw: String): String {
        val parts = raw.split('/').filter { it.isNotEmpty() && it != "." }
        val out = ArrayDeque<String>()
        for (p in parts) {
            if (p == "..") {
                if (out.isNotEmpty()) out.removeLast()
            } else {
                out.addLast(p)
            }
        }
        return "/" + out.joinToString("/")
    }

    fun resolve(raw: String, prefixes: List<String> = allowPrefixes): String? {
        if (raw.isBlank() || raw.contains('\u0000')) return null
        if (!raw.startsWith("/")) return null
        val normalized = normalize(raw)
        val hit = prefixes.any { normalized == it.removeSuffix("/") || normalized.startsWith(it) }
        return if (hit) normalized else null
    }

    fun assertSafeShellToken(raw: String) {
        require(raw.isNotEmpty()) { "路径为空" }
        require(!SHELL_META.containsMatchIn(raw)) { "路径包含非法字符: $raw" }
        require(!raw.contains('\u0000')) { "路径包含空字节" }
    }
}
