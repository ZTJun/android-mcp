package io.androidmcp.core.a11y

/**
 * 事件分级：判断 a11y 事件是否值得触发防抖建树。
 * 纯逻辑、无 Android 依赖（JVM 可测）。
 *
 * 依据参考实现取证（danielealbano/android-remote-control-mcp）：
 * TYPE_WINDOW_CONTENT_CHANGED "fires far too frequently to drive cache invalidation
 * without thrashing"——滚动一屏会连续产生数十次该事件，每次建树 20-38ms 会在主线程
 * 累积成自卡；故它只做活性记账（[ElementRegistry.touch]），永不直接触发建树，
 * 树的更新走"窗口切换防抖建树 + 快照按需兜底"。
 */
object EventGate {

    /** 数值与 android.view.accessibility.AccessibilityEvent.TYPE_* 一致（JVM 测试不依赖 Android） */
    const val TYPE_WINDOW_STATE_CHANGED = 0x00000020
    const val TYPE_WINDOWS_CHANGED = 0x00400000
    const val TYPE_WINDOW_CONTENT_CHANGED = 0x00000800
    const val TYPE_NOTIFICATION_STATE_CHANGED = 0x00000040
    const val TYPE_VIEW_SCROLLED = 0x00001000
    const val TYPE_TOUCH_EXPLORATION_GESTURE_START = 0x00020000

    /**
     * 事件类型是否值得触发防抖建树：
     * - true：窗口切换类（TYPE_WINDOW_STATE_CHANGED / TYPE_WINDOWS_CHANGED）——低频且代表 UI 根变化；
     * - false：其余（含 TYPE_WINDOW_CONTENT_CHANGED，仅活性记账；notifications/手势等无关事件）。
     */
    fun significant(type: Int): Boolean = when (type) {
        TYPE_WINDOW_STATE_CHANGED, TYPE_WINDOWS_CHANGED -> true
        else -> false
    }

    /**
     * 事件是否值得触发建树（包过滤）：
     * - 本 App 自身进程的事件（滚动/切 Tab 等自操作）→ false：只做活性记账（touch），
     *   彻底零建树，快照新鲜度由 AccessibilityController.snapshot() 的树龄兜底保证；
     * - 其他包（或事件包名为 null，保守起见）→ true：对外观察不受影响。
     */
    fun shouldBuild(packageName: String?, selfPackage: String?): Boolean =
        selfPackage == null || packageName != selfPackage
}
