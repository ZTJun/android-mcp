package io.androidmcp.ui.icon

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import io.androidmcp.R

/**
 * 全项目图标唯一入口（UI-GUIDELINES.md 第 6 条）。
 * 统一 outlined（Material Symbols 24dp 手工 vector），经 painterResource 引用。
 * RTL 敏感图标（arrow_back/chevron_right）XML 带 autoMirrored=true。
 */
object McpIcons {

    // ---- 统一 outlined（Material Symbols 24dp 手工 vector）----
    val SettingsTab: Painter @Composable get() = painterResource(R.drawable.ic_settings)
    val InfoTab: Painter @Composable get() = painterResource(R.drawable.ic_info)
    val Refresh: Painter @Composable get() = painterResource(R.drawable.ic_refresh)
    val Lock: Painter @Composable get() = painterResource(R.drawable.ic_lock)
    val Build: Painter @Composable get() = painterResource(R.drawable.ic_build)
    val Back: Painter @Composable get() = painterResource(R.drawable.ic_arrow_back)
    val ChevronRight: Painter @Composable get() = painterResource(R.drawable.ic_chevron_right)
    val ExpandLess: Painter @Composable get() = painterResource(R.drawable.ic_expand_less)
    val ExpandMore: Painter @Composable get() = painterResource(R.drawable.ic_expand_more)
    val FeaturesTab: Painter @Composable get() = painterResource(R.drawable.ic_apps)
    val ServerTab: Painter @Composable get() = painterResource(R.drawable.ic_storage)
    val DeviceTab: Painter @Composable get() = painterResource(R.drawable.ic_smartphone)
    val LogsTab: Painter @Composable get() = painterResource(R.drawable.ic_terminal)
    val QrCode: Painter @Composable get() = painterResource(R.drawable.ic_qr_code_2)
    val Speed: Painter @Composable get() = painterResource(R.drawable.ic_speed)
}
