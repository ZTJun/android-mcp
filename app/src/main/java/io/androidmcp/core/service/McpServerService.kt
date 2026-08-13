package io.androidmcp.core.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

object McpServerLauncher {
    fun start(context: Context) {
        ContextCompat.startForegroundService(
            context,
            Intent(context, McpServerService::class.java),
        )
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, McpServerService::class.java))
    }
}

class McpServerService : android.app.Service() {
    override fun onBind(intent: Intent?) = null
}
