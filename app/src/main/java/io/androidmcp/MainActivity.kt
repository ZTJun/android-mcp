package io.androidmcp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.ui.MainScreen
import io.androidmcp.ui.onboarding.OnboardingScreen
import io.androidmcp.ui.theme.AndroidMcpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = android.graphics.Color.TRANSPARENT,
                darkScrim = android.graphics.Color.TRANSPARENT,
            ),
        )
        window.setNavigationBarContrastEnforced(false)
        setContent {
            val app = (applicationContext as AndroidMcpApp).container
            val onboarding by app.settings.onboardingComplete.collectAsStateWithLifecycle(initialValue = app.settings.onboardingComplete.value)
            val useDynamicColor by app.settings.useDynamicColor.collectAsStateWithLifecycle(initialValue = app.settings.useDynamicColor.value)
            AndroidMcpTheme(
                darkTheme = isSystemInDarkTheme(),
                useDynamicColor = useDynamicColor,
            ) {
                if (onboarding) MainScreen(app) else OnboardingScreen(app)
            }
        }
    }
}
