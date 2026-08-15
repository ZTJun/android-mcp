package io.androidmcp.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.androidmcp.BuildConfig

@Composable
fun AboutScreen(modifier: Modifier = Modifier) {
    // AppBar 由 MainScreen 提供，此处居中内容
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Android MCP", style = MaterialTheme.typography.headlineSmall)
        Text("版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Text("实时双通道（Accessibility + Shizuku）手机 MCP server。", style = MaterialTheme.typography.bodyMedium)
        Text("MIT License", style = MaterialTheme.typography.bodySmall)
    }
}
