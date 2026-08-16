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
            put("battery", buildJson {
                try {
                    val bm = app.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager
                    val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    val status = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_STATUS)
                    put("level", level)
                    put("charging", status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == android.os.BatteryManager.BATTERY_STATUS_FULL)
                } catch (e: Exception) { put("level", null as Int?); put("charging", null as Boolean?) }
            })
            put("network", buildJson {
                try {
                    val cm = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                    val cap = cm.getNetworkCapabilities(cm.activeNetwork)
                    put("connected", cap != null)
                    put("transport", cap?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?.let { "wifi" }
                        ?: cap?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)?.let { "cellular" }
                        ?: "other")
                } catch (e: Exception) { put("connected", null as Boolean?); put("transport", null as String?) }
            })
            put("orientation", buildJson {
                try {
                    val dm = app.getSystemService(android.content.Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager
                    val rotation = when (dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation) {
                        android.view.Surface.ROTATION_0 -> 0
                        android.view.Surface.ROTATION_90 -> 90
                        android.view.Surface.ROTATION_180 -> 180
                        android.view.Surface.ROTATION_270 -> 270
                        else -> null
                    }
                    val orient = app.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
                    put("value", if (orient) "portrait" else "landscape")
                    put("rotationDegrees", rotation)
                } catch (e: Exception) { put("value", null as String?); put("rotationDegrees", null as Int?) }
            })
        }
    }
}

private fun buildJson(block: JsonObjectBuilder.() -> Unit): String =
    buildJsonObject(block).toString()
