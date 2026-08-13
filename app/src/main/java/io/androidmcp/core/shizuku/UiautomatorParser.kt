package io.androidmcp.core.shizuku

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.UiNode

/**
 * 解析 `uiautomator dump` 输出的固定格式 XML。
 * 格式稳定（class 属性集合 + 自闭合节点），用手写扫描器避免 Android XmlPullParser 在 JVM 单测不可用的问题。
 */
object UiautomatorParser {

    private val boundsRegex = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")
    private val attrRegex = Regex("""(?:^|\s)(text|resource-id|class|content-desc|clickable|focused|selected|enabled|bounds)="([^"]*)"""")

    fun parse(xml: String, windowId: Int = 0): UiNode? {
        if (xml.isBlank()) return null
        val start = xml.indexOf("<node")
        if (start < 0) return null
        return parseNodeAt(xml, start, windowId, "0").first
    }

    private fun parseNodeAt(xml: String, start: Int, windowId: Int, path: String): Pair<UiNode, Int> {
        val tagEnd = xml.indexOf('>', start)
        require(tagEnd > 0) { "malformed node tag" }
        val tag = xml.substring(start + 5, tagEnd)
        val attrs = parseAttrs(tag)
        val selfClosing = xml[tagEnd - 1] == '/'
        val bounds = parseBounds(attrs["bounds"])

        val children = mutableListOf<UiNode>()
        var cursor = tagEnd + 1
        if (!selfClosing) {
            var childIndex = 0
            while (true) {
                val nextChild = xml.indexOf("<node", cursor)
                val closeIdx = xml.indexOf("</node>", cursor)
                if (nextChild < 0 || (closeIdx in 0 until nextChild)) break
                val (child, after) = parseNodeAt(xml, nextChild, windowId, "$path/$childIndex")
                children.add(child)
                childIndex++
                cursor = after
            }
        }

        val node = UiNode(
            id = ElementRegistry.nodeId(windowId, path),
            role = (attrs["class"] ?: "Unknown").substringAfterLast('.'),
            text = attrs["text"]?.takeIf { it.isNotBlank() && it != "null" },
            contentDesc = attrs["content-desc"]?.takeIf { it.isNotBlank() && it != "null" },
            resourceId = attrs["resource-id"]?.takeIf { it.isNotBlank() && it != "null" },
            clickable = attrs["clickable"] == "true",
            focused = attrs["focused"] == "true",
            selected = attrs["selected"] == "true",
            enabled = attrs["enabled"] != "false",
            visible = true,
            bounds = bounds ?: Bounds(0, 0, 0, 0),
            children = children,
        )
        return node to cursor
    }

    private fun parseAttrs(tag: String): Map<String, String> =
        attrRegex.findAll(tag).associate { m -> m.groupValues[1] to decode(m.groupValues[2]) }

    private fun parseBounds(raw: String?): Bounds? {
        if (raw == null) return null
        val m = boundsRegex.find(raw) ?: return null
        return Bounds(
            m.groupValues[1].toInt(),
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
            m.groupValues[4].toInt(),
        )
    }

    private fun decode(value: String): String =
        value
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
}
