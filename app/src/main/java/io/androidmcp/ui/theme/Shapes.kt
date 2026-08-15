package io.androidmcp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// M3 baseline Shapes（UI-GUIDELINES.md 方案选型：手写四件套之 Shapes.kt）。
// 5 级显式写出，值与 material3 Shapes() 默认值一致；full 由按钮/FAB/Switch 自行使用。
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
