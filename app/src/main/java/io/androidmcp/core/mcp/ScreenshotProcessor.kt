package io.androidmcp.core.mcp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.core.graphics.scale
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import java.io.ByteArrayOutputStream

object ScreenshotProcessor {

    var lastSize: Pair<Int, Int>? = null
        private set

    fun process(png: ByteArray, snapshot: Snapshot?, annotated: Boolean, scale: Int): ByteArray {
        val source = BitmapFactory.decodeByteArray(png, 0, png.size)
            ?: throw IllegalStateException("截图解码失败")
        val targetW = source.width * scale / 100
        val targetH = source.height * scale / 100
        val bitmap = if (scale == 100) {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            source.scale(targetW, targetH, true)
        }
        val canvas = Canvas(bitmap)
        if (annotated && snapshot?.root != null) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.RED
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.RED
                textSize = 18f * targetW / source.width
                typeface = Typeface.DEFAULT_BOLD
            }
            val ratio = scale / 100f
            val nodes = mutableListOf<UiNode>()
            collectNodes(snapshot.root, nodes)
            nodes.filter { it.clickable || it.text != null || it.contentDesc != null }
                .take(30)
                .forEachIndexed { index, node ->
                    val r = Rect(
                        (node.bounds.left * ratio).toInt(),
                        (node.bounds.top * ratio).toInt(),
                        (node.bounds.right * ratio).toInt(),
                        (node.bounds.bottom * ratio).toInt(),
                    )
                    canvas.drawRect(r, paint)
                    canvas.drawText(index.toString(), r.left.toFloat() + 4, r.top.toFloat() + 24, textPaint)
                }
        }
        lastSize = targetW to targetH
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun collectNodes(root: UiNode, out: MutableList<UiNode>) {
        out.add(root)
        root.children.forEach { collectNodes(it, out) }
    }
}
