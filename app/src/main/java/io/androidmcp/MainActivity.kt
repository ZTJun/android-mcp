package io.androidmcp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.androidmcp.ui.theme.AndroidMcpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndroidMcpTheme {
                // TODO: M2 替换为 AppRoot（onboarding 分流）
            }
        }
    }
}
