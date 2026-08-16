package io.androidmcp.ui.server

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.provider.MediaStore
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** 生成二维码位图（与 QrCode 组件同源），失败返回 null */
fun generateQrBitmap(content: String, pxSize: Int): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, pxSize, pxSize)
    createBitmap(pxSize, pxSize, Bitmap.Config.RGB_565).apply {
        val pixels = IntArray(pxSize * pxSize)
        for (y in 0 until pxSize) {
            for (x in 0 until pxSize) {
                pixels[y * pxSize + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        setPixels(pixels, 0, pxSize, 0, 0, pxSize, pxSize)
    }
}.getOrNull()

/**
 * 保存二维码 PNG 到系统相册 `Pictures/Android MCP/`。
 * MediaStore 写入（minSdk 31 免存储权限）。成功返回显示名，失败返回 null。
 */
fun saveQrPng(context: Context, bitmap: Bitmap, name: String): String? = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Android MCP")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    try {
        resolver.openOutputStream(uri)?.use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG 压缩失败" }
        } ?: return null
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        name
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}.getOrNull()
