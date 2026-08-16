package io.androidmcp.core.mcp.tools

import android.annotation.SuppressLint
import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.router.Operation
import io.androidmcp.core.shizuku.PathGuard
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// 白名单按 shell uid 的字面路径设计（PathGuard 三前缀），故意硬编码 /sdcard/ 系路径
@SuppressLint("SdCardPath")
internal object ToolsFile {

    private const val MAX_CONTENT_BYTES = 65_536
    private const val DEFAULT_READ_BYTES = 65_536
    private const val WHITELIST_TEXT = "/sdcard/、/storage/emulated/0/、/data/local/tmp/"

    /** 白名单（PathGuard 三个前缀）解析 + shell 元字符校验，失败抛 IllegalArgumentException */
    private fun resolvePath(args: JsonObject?): String {
        val raw = ToolArgs.str(args, "path") ?: throw IllegalArgumentException("缺少 path")
        val resolved = PathGuard.resolve(raw)
            ?: throw IllegalArgumentException("路径不在允许范围（$WHITELIST_TEXT）")
        PathGuard.assertSafeShellToken(resolved)
        return resolved
    }

    /** content 必填且 ≤64KB（字节），否则抛 IllegalArgumentException */
    private fun contentOf(args: JsonObject?): String {
        val content = ToolArgs.str(args, "content") ?: throw IllegalArgumentException("缺少 content")
        require(content.encodeToByteArray().size <= MAX_CONTENT_BYTES) { "内容超过 64KB 上限" }
        return content
    }

    private fun defaultDestName(url: String): String {
        val tail = url.substringAfterLast('/', url).substringBefore('?').substringBefore('#')
        return tail.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "download.bin" }
    }

    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "list_files",
            description = "列出目录内容（Shizuku 专属）。路径限定白名单（$WHITELIST_TEXT）；recursive=true 时递归列出子目录",
            operation = Operation.FILE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("path", ToolKit.strProp("目录绝对路径（白名单内）"))
                    put("recursive", ToolKit.boolProp("是否递归列出子目录（默认 false）"))
                },
                listOf("path"),
            ),
        ) { router, args ->
            val path = resolvePath(args)
            val entries = router.listFiles(path, ToolArgs.bool(args, "recursive") ?: false)
            val body = buildJsonObject {
                put("entries", buildJsonArray {
                    entries.forEach { e ->
                        add(buildJsonObject {
                            put("name", e.name)
                            put("path", e.path)
                            put("isDirectory", e.isDirectory)
                            put("size", e.size)
                        })
                    }
                })
                put("count", entries.size)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "read_file",
            description = "读取文本文件（Shizuku 专属，UTF-8）。路径限定白名单（$WHITELIST_TEXT）；默认最多读 64KB，超出截断（truncated=true）",
            operation = Operation.FILE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("path", ToolKit.strProp("文件绝对路径（白名单内）"))
                    put("maxBytes", ToolKit.intProp("读取字节上限（默认 65536）"))
                },
                listOf("path"),
            ),
        ) { router, args ->
            val path = resolvePath(args)
            val maxBytes = ToolArgs.int(args, "maxBytes") ?: DEFAULT_READ_BYTES
            require(maxBytes > 0) { "maxBytes 必须为正数" }
            val read = router.readFile(path, maxBytes)
            val body = buildJsonObject {
                put("content", read.content)
                put("truncated", read.truncated)
                put("totalBytes", read.totalBytes)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "write_file",
            description = "写入文本文件（Shizuku 专属，覆盖写入，父目录自动创建）。路径限定白名单（$WHITELIST_TEXT）；content 上限 64KB",
            operation = Operation.FILE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("path", ToolKit.strProp("文件绝对路径（白名单内）"))
                    put("content", ToolKit.strProp("写入内容（UTF-8，≤64KB）"))
                },
                listOf("path", "content"),
            ),
        ) { router, args ->
            val path = resolvePath(args)
            val content = contentOf(args)
            router.writeFile(path, content, append = false)
            val body = buildJsonObject {
                put("ok", true)
                put("path", path)
                put("bytes", content.encodeToByteArray().size)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "append_file",
            description = "追加文本到文件（Shizuku 专属，文件不存在则创建）。路径限定白名单（$WHITELIST_TEXT）；content 上限 64KB",
            operation = Operation.FILE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("path", ToolKit.strProp("文件绝对路径（白名单内）"))
                    put("content", ToolKit.strProp("追加内容（UTF-8，≤64KB）"))
                },
                listOf("path", "content"),
            ),
        ) { router, args ->
            val path = resolvePath(args)
            val content = contentOf(args)
            router.writeFile(path, content, append = true)
            val body = buildJsonObject {
                put("ok", true)
                put("path", path)
                put("bytes", content.encodeToByteArray().size)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "delete_file",
            description = "删除文件或目录（Shizuku 专属，目录递归删除）。路径限定白名单（$WHITELIST_TEXT）",
            operation = Operation.FILE,
            schema = ToolKit.schemaOf(
                buildJsonObject { put("path", ToolKit.strProp("文件或目录绝对路径（白名单内）")) },
                listOf("path"),
            ),
        ) { router, args ->
            val path = resolvePath(args)
            router.deleteFile(path)
            val body = buildJsonObject {
                put("ok", true)
                put("path", path)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "download_file",
            description = "下载 http(s) 文件到设备（Shizuku 专属，进程内下载：20MB 上限、30s 超时）。destPath 默认 /sdcard/Download/<URL 文件名>；路径限定白名单（$WHITELIST_TEXT）",
            operation = Operation.FILE,
            schema = ToolKit.schemaOf(
                buildJsonObject {
                    put("url", ToolKit.strProp("http/https 下载地址"))
                    put("destPath", ToolKit.strProp("目标路径（可选，默认 /sdcard/Download/<文件名>）"))
                },
                listOf("url"),
            ),
        ) { router, args ->
            val url = ToolArgs.str(args, "url") ?: throw IllegalArgumentException("缺少 url")
            require(url.startsWith("http://") || url.startsWith("https://")) { "仅支持 http/https URL" }
            val dest = ToolArgs.str(args, "destPath") ?: "/sdcard/Download/${defaultDestName(url)}"
            val destSafe = PathGuard.resolve(dest)
                ?: throw IllegalArgumentException("路径不在允许范围（$WHITELIST_TEXT）")
            PathGuard.assertSafeShellToken(destSafe)
            router.downloadFile(url, destSafe)
            val body = buildJsonObject {
                put("ok", true)
                put("path", destSafe)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },
    )
}
