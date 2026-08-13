package io.androidmcp

import android.app.Application
import io.androidmcp.core.di.AppContainer

class AndroidMcpApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
