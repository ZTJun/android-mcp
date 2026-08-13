package io.androidmcp.ui.server

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun QrCode(content: String, size: Int = 180) {
    val bitmap = remember(content) {
        runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
            Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).apply {
                val pixels = IntArray(size * size)
                for (y in 0 until size) {
                    for (x in 0 until size) {
                        pixels[y * size + x] =
                            if (matrix[x, y]) Color.BLACK else Color.WHITE
                    }
                }
                setPixels(pixels, 0, size, 0, 0, size, size)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Canvas(Modifier.size(size.dp)) {
            drawImage(bitmap.asImageBitmap())
        }
    }
}
