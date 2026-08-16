package io.androidmcp.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp

/**
 * 全 App 统一 AppBar windowInsets：M3 默认状态栏避让 + 额外 8dp 下移
 * （刘海机型与视觉拥挤场景下 AppBar 显得过高，2026-08-17 统一）。
 * 注意：WindowInsets.union 取各边最大值（非相加），故此处显式按边重建。
 */
@Composable
fun mcpAppBarWindowInsets(): WindowInsets {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val base = TopAppBarDefaults.windowInsets
    val extraTop = with(density) { 8.dp.roundToPx() }
    return WindowInsets(
        left = base.getLeft(density, layoutDirection),
        top = base.getTop(density) + extraTop,
        right = base.getRight(density, layoutDirection),
        bottom = 0,
    )
}
