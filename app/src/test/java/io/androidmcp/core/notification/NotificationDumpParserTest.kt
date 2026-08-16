package io.androidmcp.core.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationDumpParserTest {

    // ── fixture 1（简报给定）：record 行格式（cmd notification get 首行形态） ──
    private val recordLine = "NotificationRecord(0x07a36d82314ab2): pkg=com.example.user " +
        "UserHandle{0} id=7 tag=null key=0|com.example.user|7|null|10123: " +
        "Notification(channel=chat shortcut=null contentView=null ...)"

    // ── 真实样本：Android 14 模拟器 `cmd notification list` 输出（2026-08-16 实测） ──
    private val realListOutput = """
        0|io.androidmcp.app|1|null|10196
        0|com.android.shell|2020|mcp_tag2|2000
        -1|android|2147483647|ranker_group|1000|ranker_group
        -1|android|19|null|1000
    """.trimIndent()

    // ── 真实样本：`cmd notification get '0|com.android.shell|2020|mcp_tag2|2000'` 节选 ──
    private val realGetOutput = """
        NotificationRecord(0x0a36919d: pkg=com.android.shell user=UserHandle{0} id=2020 tag=mcp_tag2 importance=3 key=0|com.android.shell|2020|mcp_tag2|2000: Notification(channel=shell_cmd shortcut=null contentView=null vibrate=null sound=null defaults=0x0 flags=0x0 color=0x00000000 vis=PRIVATE))
          uid=2000 userId=0
          opPkg=com.android.shell
          key=0|com.android.shell|2020|mcp_tag2|2000
          notification=
            when=1786846583148
            extras={
                android.title=String (测试标题)
                android.reduced.images=Boolean (true)
                android.template=String (android.app.Notification${'$'}BigTextStyle)
                android.text=String (消息内容)
                android.appInfo=ApplicationInfo (ApplicationInfo{6080612 com.android.shell})
                android.bigText=String (长文本内容)
            }
    """.trimIndent()

    // ── fixture 2（简报给定）：单行 extras=Bundle[...] 形态 ──
    private val singleLineGet = "... extras=Bundle[{android.title=String (你好), " +
        "android.text=String (消息内容), android.bigText=String (长文本)}] when=1700000000000"

    @Test
    fun `parse list record format line extracts key pkg id tag`() {
        val result = NotificationDumpParser.parseListLine(recordLine)
        assertEquals("0|com.example.user|7|null|10123", result?.key)
        assertEquals("com.example.user", result?.packageName)
        assertEquals(7, result?.id)
        assertNull(result?.tag)
    }

    @Test
    fun `parse list real Android 14 output parses plain keys and skips ranker lines`() {
        val result = NotificationDumpParser.parseList(realListOutput)
        assertEquals(3, result.size)
        assertEquals(
            RawNotificationKey("0|io.androidmcp.app|1|null|10196", "io.androidmcp.app", 1, null),
            result[0],
        )
        assertEquals(
            RawNotificationKey("0|com.android.shell|2020|mcp_tag2|2000", "com.android.shell", 2020, "mcp_tag2"),
            result[1],
        )
        assertEquals(
            RawNotificationKey("-1|android|19|null|1000", "android", 19, null),
            result[2],
        )
    }

    @Test
    fun `parse get real multi line extras extracts title text bigText and postTime`() {
        val parsed = NotificationDumpParser.parseGet(realGetOutput)
        assertEquals("测试标题", parsed.title)
        assertEquals("消息内容", parsed.text)
        assertEquals("长文本内容", parsed.bigText)
        assertEquals(1786846583148L, parsed.postTime)
    }

    @Test
    fun `parse get single line extras bundle extracts fields`() {
        val parsed = NotificationDumpParser.parseGet(singleLineGet)
        assertEquals("你好", parsed.title)
        assertEquals("消息内容", parsed.text)
        assertEquals("长文本", parsed.bigText)
        assertEquals(1700000000000L, parsed.postTime)
    }

    @Test
    fun `parse get keeps first occurrence when field duplicated`() {
        val text = "extras=Bundle[{android.title=String (第一), android.text=String (甲)}]\n" +
            "  android.title=String (第二)"
        val parsed = NotificationDumpParser.parseGet(text)
        assertEquals("第一", parsed.title)
        assertEquals("甲", parsed.text)
    }

    @Test
    fun `parse get does not match template or appInfo extras`() {
        val text = "extras={android.template=String (android.app.Notification${'$'}BigTextStyle)\n" +
            "android.appInfo=ApplicationInfo (ApplicationInfo{6080612 com.android.shell})}"
        val parsed = NotificationDumpParser.parseGet(text)
        assertNull(parsed.title)
        assertNull(parsed.text)
        assertNull(parsed.bigText)
        assertNull(parsed.postTime)
    }

    @Test
    fun `parse get returns nulls for empty or unrelated input`() {
        val parsed = NotificationDumpParser.parseGet("")
        assertNull(parsed.title)
        assertNull(parsed.text)
        assertNull(parsed.bigText)
        assertNull(parsed.postTime)
    }

    @Test
    fun `parse list skips malformed lines without throwing`() {
        val text = """
            NotificationRecord(0xdeadbeef): pkg=broken id=xyz key=???
            not a notification line
            0|pkg.only
            error: permission denied
            0|com.example.user|7|null|10123
        """.trimIndent()
        val result = NotificationDumpParser.parseList(text)
        assertEquals(1, result.size)
        assertEquals("com.example.user", result[0].packageName)
    }

    @Test
    fun `parse list returns empty for blank input`() {
        assertEquals(0, NotificationDumpParser.parseList("").size)
        assertEquals(0, NotificationDumpParser.parseList("   \n\n").size)
    }
}
