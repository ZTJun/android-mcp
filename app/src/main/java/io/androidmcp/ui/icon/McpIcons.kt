package io.androidmcp.ui.icon

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import io.androidmcp.R

/**
 * 全项目图标唯一入口（UI-GUIDELINES.md 第 6 条）。
 * core 图标（material-icons-core）用 ImageVector 直接引用；
 * core 缺失的图标来自 res/drawable 的手工 vector（Material Symbols 24dp 路径），经 painterResource 引用。
 * RTL 敏感图标一律用 AutoMirrored 变体。
 */
object McpIcons {

    // ---- material-icons-core ----
    val SettingsTab: ImageVector get() = Icons.Filled.Settings
    val InfoTab: ImageVector get() = Icons.Filled.Info
    val Refresh: ImageVector get() = Icons.Filled.Refresh
    val Lock: ImageVector get() = Icons.Filled.Lock
    val Build: ImageVector get() = Icons.Filled.Build

    // RTL 敏感（AutoMirrored 变体）
    val Back: ImageVector get() = Icons.AutoMirrored.Filled.ArrowBack
    val ChevronRight: ImageVector get() = Icons.AutoMirrored.Filled.KeyboardArrowRight

    // ---- 手工 vector（Material Symbols 24dp）----
    val ServerTab: Painter @Composable get() = painterResource(R.drawable.ic_storage)
    val DeviceTab: Painter @Composable get() = painterResource(R.drawable.ic_smartphone)
    val LogsTab: Painter @Composable get() = painterResource(R.drawable.ic_terminal)
    val QrCode: Painter @Composable get() = painterResource(R.drawable.ic_qr_code_2)
    val Speed: Painter @Composable get() = painterResource(R.drawable.ic_speed)
}
