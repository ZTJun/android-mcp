package io.androidmcp.core.mcp.tools

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.mcp.ToolDefinition
import io.androidmcp.core.model.AppNetUsage
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Calendar

internal object ToolsNetwork {

    private const val NOTE_USAGE =
        "Android 14+ 的 dumpsys 路径无数据：请在系统设置→使用情况访问中授予本应用权限"
    private const val NOTE_FALLBACK =
        "无法获取网络用量：请授予使用情况访问权限（系统设置→使用情况访问），或启用 Shizuku 通道"

    private fun usageGranted(): Boolean {
        val app = AndroidMcpApp.instance
        val appOps = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun startOfMonth(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun appsJson(apps: List<AppNetUsage>) = buildJsonArray {
        apps.forEach { a ->
            add(buildJsonObject {
                put("package", a.packageName)
                put("rxBytes", a.rxBytes)
                put("txBytes", a.txBytes)
            })
        }
    }

    /** 有使用情况授权时的主路径：NetworkStatsManager（公开 SDK 无 INTERVAL 常量，
     *  以当前自然月 [startOfMonth, now] 时间窗实现；WIFI/MOBILE 分片聚合 uid） */
    private fun queryViaNetworkStats(): Pair<List<AppNetUsage>, Pair<Long, Long>> {
        val app = AndroidMcpApp.instance
        val nsm = app.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val start = startOfMonth()
        val end = System.currentTimeMillis()
        val pm = app.packageManager
        var deviceRx = 0L
        var deviceTx = 0L
        val perUid = mutableMapOf<Int, Pair<Long, Long>>()
        for (netType in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
            val device = nsm.querySummaryForDevice(netType, null, start, end)
            deviceRx += device.rxBytes
            deviceTx += device.txBytes
            nsm.querySummary(netType, null, start, end).use { stats ->
                val bucket = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(bucket)
                    if (bucket.uid == NetworkStats.Bucket.UID_ALL ||
                        bucket.uid == NetworkStats.Bucket.UID_REMOVED) continue
                    val prev = perUid[bucket.uid]
                    perUid[bucket.uid] = if (prev == null) {
                        bucket.rxBytes to bucket.txBytes
                    } else {
                        (prev.first + bucket.rxBytes) to (prev.second + bucket.txBytes)
                    }
                }
            }
        }
        val apps = perUid.mapNotNull { (uid, bytes) ->
            if (bytes.first == 0L && bytes.second == 0L) return@mapNotNull null
            val pkg = pm.getPackagesForUid(uid)?.firstOrNull() ?: return@mapNotNull null
            AppNetUsage(pkg, bytes.first, bytes.second)
        }.sortedByDescending { it.rxBytes + it.txBytes }
        return apps to (deviceRx to deviceTx)
    }

    /** 无授权 fallback：dumpsys 路径（Android 14+ 实测空数据，属预期）；daemon 死/失败时同样不抛错 */
    private suspend fun fallbackBody(): String {
        val app = AndroidMcpApp.instance
        val shizukuAlive = runCatching { app.container.shizuku.pingBinder() }.getOrDefault(false)
        var apps: List<AppNetUsage> = emptyList()
        var failed = !shizukuAlive
        if (shizukuAlive) {
            try {
                apps = app.container.shizukuController.netUsage().apps
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                AppLogger.log("WARN", "Net", "shizuku netUsage 失败: ${e.message}")
            }
        }
        val note = when {
            failed -> NOTE_FALLBACK
            apps.isEmpty() -> NOTE_USAGE
            else -> "数据来自 dumpsys 路径（可能不完整）：完整数据请在系统设置→使用情况访问中授予本应用权限"
        }
        return buildJsonObject {
            put("granted", false)
            put("apps", appsJson(apps))
            put("note", note)
        }.toString()
    }

    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "get_network_usage",
            description = "获取设备网络用量（当前自然月，按应用聚合 rx/tx 字节）。级联：有使用情况访问授权走 NetworkStatsManager；否则走 dumpsys 路径（Android 14+ 为空，属预期）。此工具恒可用、不抛错",
            operation = null,
            schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
        ) { _, _ ->
            val body = if (usageGranted()) {
                try {
                    val (apps, deviceTotal) = queryViaNetworkStats()
                    buildJsonObject {
                        put("granted", true)
                        put("apps", appsJson(apps))
                        put("deviceTotal", buildJsonObject {
                            put("rxBytes", deviceTotal.first)
                            put("txBytes", deviceTotal.second)
                        })
                    }.toString()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLogger.log("WARN", "Net", "NetworkStatsManager 失败，转 dumpsys fallback: ${e.message}")
                    fallbackBody()
                }
            } else {
                fallbackBody()
            }
            CallToolResult(content = listOf(ToolKit.text(body)))
        },

        ToolDefinition(
            name = "list_tcp_connections",
            description = "列出设备当前 TCP 连接（瞬时快照，Shizuku 专属）。含 localAddr/localPort/remoteAddr/remotePort/state/uid",
            operation = Operation.NET_CONNECTIONS,
            schema = ToolKit.schemaOf(buildJsonObject { }, emptyList()),
        ) { router, _ ->
            val connections = router.tcpConnections()
            val body = buildJsonObject {
                put("connections", buildJsonArray {
                    connections.forEach { c ->
                        add(buildJsonObject {
                            put("localAddr", c.localAddr)
                            put("localPort", c.localPort)
                            put("remoteAddr", c.remoteAddr)
                            put("remotePort", c.remotePort)
                            put("state", c.state)
                            put("uid", c.uid)
                        })
                    }
                })
                put("count", connections.size)
            }.toString()
            CallToolResult(content = listOf(ToolKit.text(body)))
        },
    )
}
