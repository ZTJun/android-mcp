package io.androidmcp.core.shizuku

/**
 * 持久 shell 的命令/响应标记协议（纯逻辑，供 JVM 单测）。
 *
 * 每个命令生成唯一 marker，shell 端脚本以 `echo "<marker> $?"` 收尾，
 * 客户端在输出流中定位 marker 并解析退出码。
 */
object ShellMarkerProtocol {

    /** 生成唯一结束标记（含随机盐，避免与命令输出撞车） */
    fun marker(seq: Long, salt: Long): String = "__MCP_END_${seq}_${salt.toString(16)}"

    /** 把用户命令包成单行脚本：合并 stderr，回显退出码 */
    fun script(command: String, marker: String): String =
        $$"{ $$command; } 2>&1; echo \"$$marker $?\""

    /**
     * 从完整响应中解析 (命令输出, 退出码)；未找到标记返回 null。
     * marker 之后到行尾的空白分隔数字即退出码。
     */
    fun parse(response: String, marker: String): Pair<String, Int>? {
        val idx = response.indexOf(marker)
        if (idx < 0) return null
        val output = response.substring(0, idx)
        val tail = response.substring(idx + marker.length).trim()
        val code = tail.takeWhile { it.isDigit() }.toIntOrNull() ?: -1
        return output to code
    }
}
