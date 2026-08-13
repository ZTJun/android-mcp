package io.androidmcp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.ui.MainScreen
import io.androidmcp.ui.theme.AndroidMcpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndroidMcpTheme {
                val app = (applicationContext as AndroidMcpApp).container
                val onboarding by app.settings.onboardingComplete.collectAsStateWithLifecycle(initialValue = false)
                if (onboarding) MainScreen(app) else {
                    TextPlaceholder("Onboarding（M2 后续实现）")
                }
            }
        }
    }
}

@Composable
private fun TextPlaceholder(text: String) {
    Text(text, modifier = Modifier.padding(24.dp))
}
