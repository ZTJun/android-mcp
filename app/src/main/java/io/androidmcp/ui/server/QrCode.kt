package io.androidmcp.ui.server

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.roundToInt

@Composable
fun QrCode(content: String, size: Int = 180) {
    // 位图按 dp × density 生成像素，避免"位图 180px 画在 180dp(=540px@3x) 画布上"只占 1/3 的问题
    val density = LocalDensity.current.density
    val pxSize = remember(density) { (size * density).roundToInt().coerceAtLeast(1) }
    val bitmap = remember(content, pxSize) {
        runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, pxSize, pxSize)
            Bitmap.createBitmap(pxSize, pxSize, Bitmap.Config.RGB_565).apply {
                val pixels = IntArray(pxSize * pxSize)
                for (y in 0 until pxSize) {
                    for (x in 0 until pxSize) {
                        pixels[y * pxSize + x] =
                            if (matrix[x, y]) Color.BLACK else Color.WHITE
                    }
                }
                setPixels(pixels, 0, pxSize, 0, 0, pxSize, pxSize)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Canvas(Modifier.size(size.dp)) {
            drawImage(bitmap.asImageBitmap(), dstSize = IntSize(pxSize, pxSize))
        }
    } else {
        Text(
            "二维码生成失败",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
