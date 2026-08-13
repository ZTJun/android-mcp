package io.androidmcp.core.mcp

import android.os.Build
import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.model.Snapshot
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object DeviceStateBuilder {
    fun build(snapshot: Snapshot?): String {
        val app = AndroidMcpApp.instance
        val a11yConnected = app.container.a11yController.connected.value
        val shizukuAlive = app.container.shizuku.pingBinder()
        val dm = android.content.res.Resources.getSystem().displayMetrics
        return buildJson {
            put("device", buildJson {
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("brand", Build.BRAND)
                put("androidVersion", Build.VERSION.RELEASE)
                put("sdkInt", Build.VERSION.SDK_INT)
            })
            put("screen", buildJson {
                put("width", dm.widthPixels)
                put("height", dm.heightPixels)
                put("density", dm.density.toDouble())
            })
            put("foreground", buildJson {
                put("package", snapshot?.packageName)
                put("activity", snapshot?.activity)
            })
            put("channels", buildJson {
                put("accessibility", a11yConnected)
                put("shizuku", shizukuAlive)
            })
        }
    }
}

private fun buildJson(block: JsonObjectBuilder.() -> Unit): String =
    buildJsonObject(block).toString()
