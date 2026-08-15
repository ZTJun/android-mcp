package io.androidmcp.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * 主题入口（UI-GUIDELINES.md 方案选型：手写四件套之 Theme.kt）。
 * when 三分支：动态色（Android 12+ 且开关开启）→ 深色固定 → 浅色固定；
 * 深色跟随系统；Typography/Shapes 用 AppTypography/AppShapes（与 M3 默认一致，显式可控）。
 */
@Composable
fun AndroidMcpTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    useDynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> BaselineDarkScheme
        else -> BaselineLightScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
