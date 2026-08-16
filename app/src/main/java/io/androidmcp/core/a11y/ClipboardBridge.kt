package io.androidmcp.core.a11y

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/** 剪贴板两段式读取：直读（有焦点/默认 IME 时有效）→ 可聚焦 overlay 窗口重试（cliprelay 方案） */
class ClipboardBridge(private val serviceProvider: () -> McpAccessibilityService?) {

    fun write(text: String) {
        val service = serviceProvider() ?: throw IllegalStateException("AccessibilityService 未连接")
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("mcp", text))
    }

    fun readDirect(): String? {
        val service = serviceProvider() ?: return null
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        return clip.getItemAt(0)?.coerceToText(service)?.toString()
    }

    /** 返回 (text, source)：source ∈ direct / focus-window；读不到返回 (null, "denied-or-empty") */
    suspend fun read(): Pair<String?, String> = withContext(Dispatchers.Main.immediate) {
        val direct = readDirect()
        if (direct != null) return@withContext direct to "direct"
        val viaOverlay = readViaOverlay()
        if (viaOverlay.first != null) viaOverlay else null to "denied-or-empty"
    }

    private suspend fun readViaOverlay(): Pair<String?, String> {
        val service = serviceProvider() ?: return null to "no-a11y"
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = View(service).apply {
            isFocusable = true
            isFocusableInTouchMode = true
        }
        // AOSP 语义：可聚焦 a11y overlay 窗口 + 允许在 IME 存在时获得焦点（FLAG_NOT_FOCUSABLE 位清除）
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() and
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            wm.addView(view, params)
            view.requestFocus()
            delay(120.milliseconds)
            return (readDirect() ?: null) to "focus-window"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null to "overlay-failed"
        } finally {
            runCatching { wm.removeView(view) }
        }
    }
}
