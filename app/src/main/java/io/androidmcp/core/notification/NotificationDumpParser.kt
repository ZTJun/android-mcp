package io.androidmcp.core.notification

/**
 * `cmd notification`（NotificationShellCmd）shell 输出解析——Shizuku 副通道的免授权只读路径。
 *
 * 纯逻辑、JVM 可测；解析失败的行静默跳过（dump 文本格式随版本/OEM 而异）。
 *
 * 支持的形态（均来自实测与 AOSP 源码）：
 * - list：Android 12+ 为纯 key 行 `0|com.android.shell|2020|mcp_tag2|2000`（key = user|pkg|id|tag|uid）；
 *   部分 dump 形态首行为 `NotificationRecord(0x…): pkg=… UserHandle{…} id=… tag=… key=…: Notification(`；
 *   ranker 伪记录行（6 段）不匹配、被跳过。
 * - get：extras 多行块（每行 `android.title=String (…)`）或单行 `extras=Bundle[{…}]`，
 *   提取 android.title / android.text / android.bigText（同名取第一个）；`when=<毫秒>` 作 postTime。
 */
data class RawNotificationKey(
    val key: String,
    val packageName: String,
    val id: Int,
    val tag: String?,
)

data class ParsedNotification(
    val title: String?,
    val text: String?,
    val bigText: String?,
    val postTime: Long?,
)

object NotificationDumpParser {

    /** record 首行：兼容 `UserHandle{0}`（简报 fixture）与 `user=UserHandle{0}`（实测 A14） */
    private val recordLine = Regex(
        """NotificationRecord\(0x[0-9a-fA-F]+\): pkg=(\S+)\s+(?:user=)?UserHandle\{-?\d+\}.*?id=(\d+)\s+tag=(\S+).*?key=([^\s:]+):""",
    )

    /** Android 12+ `cmd notification list` 纯 key 行（实测 A14） */
    private val plainKeyLine = Regex("""^(-?\d+)\|([^|]+)\|(\d+)\|([^|]*)\|(\d+)$""")

    /** extras 字段：`(?:^|[\s{,])` 边界防误匹配（如 android.template / android.appInfo） */
    private val extrasField = Regex(
        """(?:^|[\s{,])android\.(title|text|bigText)=(\S+) \(([^)]*)\)""",
        RegexOption.MULTILINE,
    )

    private val whenField = Regex("""(?:^|\s)when=(\d+)""", RegexOption.MULTILINE)

    fun parseList(text: String): List<RawNotificationKey> =
        text.lineSequence().mapNotNull(::parseListLine).toList()

    fun parseListLine(line: String): RawNotificationKey? {
        val trimmed = line.trim()
        recordLine.find(trimmed)?.let { m ->
            val id = m.groupValues[2].toIntOrNull() ?: return null
            return RawNotificationKey(
                key = m.groupValues[4],
                packageName = m.groupValues[1],
                id = id,
                tag = m.groupValues[3].let { if (it == "null") null else it },
            )
        }
        plainKeyLine.matchEntire(trimmed)?.let { m ->
            val id = m.groupValues[3].toIntOrNull() ?: return null
            return RawNotificationKey(
                key = trimmed,
                packageName = m.groupValues[2],
                id = id,
                tag = m.groupValues[4].let { if (it == "null" || it.isEmpty()) null else it },
            )
        }
        return null
    }

    fun parseGet(text: String): ParsedNotification {
        val fields = mutableMapOf<String, String>()
        extrasField.findAll(text).forEach { m ->
            fields.putIfAbsent(m.groupValues[1], m.groupValues[3])
        }
        return ParsedNotification(
            title = fields["title"],
            text = fields["text"],
            bigText = fields["bigText"],
            postTime = whenField.find(text)?.groupValues?.get(1)?.toLongOrNull(),
        )
    }
}
