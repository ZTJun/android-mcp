package io.androidmcp.ui.about

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import io.androidmcp.BuildConfig
import io.androidmcp.ui.components.mcpAppBarWindowInsets
import io.androidmcp.ui.icon.McpIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // adaptive icon 非 VectorDrawable/位图，painterResource 不支持（会抛 IllegalArgumentException），转 Bitmap 绘制
    val icon = remember { createAppIconBitmap(context) }
    BackHandler(onBack = onBack)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("关于", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(McpIcons.Back, contentDescription = "返回")
                    }
                },
                windowInsets = mcpAppBarWindowInsets(),
            )
        },
        content = { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    bitmap = icon,
                    contentDescription = "App 图标",
                    modifier = Modifier.size(96.dp),
                )
                Text("Android MCP", style = MaterialTheme.typography.headlineSmall)
                Text("版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                Text("实时双通道（Accessibility + Shizuku）手机 MCP server。", style = MaterialTheme.typography.bodyMedium)
                Text("Apache License 2.0", style = MaterialTheme.typography.bodySmall)
            }
        },
    )
}

private fun createAppIconBitmap(context: Context): ImageBitmap {
    val drawable = context.packageManager.getApplicationIcon(context.packageName)
    val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
    val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
    return createBitmap(width, height, Bitmap.Config.ARGB_8888).let { bmp ->
        drawable.setBounds(0, 0, width, height)
        Canvas(bmp).apply { drawable.draw(this) }
        bmp.asImageBitmap()
    }
}
