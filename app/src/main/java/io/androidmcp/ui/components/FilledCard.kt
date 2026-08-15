package io.androidmcp.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * FilledCard（subtle 分组卡片）。
 * material3 1.4.0 尚无 FilledCard 组件（1.5.0 才加入），
 * 按 M3 规范实现：容器色 = surfaceContainerHighest（与官方 FilledCardTokens 一致）。
 * 用法与 Card 相同；需自定义颜色（如 errorContainer）时用 CardDefaults.cardColors 覆盖。
 */
@Composable
fun FilledCard(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        colors = colors,
        content = content,
    )
}
