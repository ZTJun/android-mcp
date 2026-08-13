package io.androidmcp.core.shizuku

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

class ShizukuManager(private val context: Context) {
    val binderAlive = MutableStateFlow(false)
}
