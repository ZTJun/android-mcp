package io.androidmcp.core.service

import android.app.Service
import android.content.Intent
import android.os.IBinder

class McpServerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
