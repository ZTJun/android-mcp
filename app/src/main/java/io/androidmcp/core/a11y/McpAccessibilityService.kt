package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.androidmcp.AndroidMcpApp
import io.androidmcp.R
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class McpAccessibilityService : AccessibilityService() {

    companion object {
        private const val CHANNEL_ID = "a11y_status"
        private const val NOTIF_ID = 1002
        /** 防抖静默窗口（ms）：窗口类事件落定后才允许一次建树 */
        private const val SETTLE_MS = 200L
        val current = MutableStateFlow<McpAccessibilityService?>(null)
    }

    private var wasConnected = false

    private val debouncer = BuildDebouncer(SETTLE_MS)

    /**
     * 建树专用单线程调度执行器（先例：AccessibilityController.screenshotExecutor）。
     * 树构建（rootInActiveWindow + 递归 + 稳定 ID 哈希）每次 20-38ms，全部后台执行；
     * 主线程回调只做 O(1) 记账与调度，消除滚动高频事件的自卡。
     */
    private val buildExecutor = Executors.newSingleThreadScheduledExecutor()

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "辅助功能状态",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wasConnected = true
        current.value = this
        (application as AndroidMcpApp).container.a11yController.markConnected(true)
        getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        AppLogger.log("INFO", "A11y", "accessibility service connected")
        buildExecutor.execute { publishTree() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // 官方 javadoc：回调返回后事件对象即不可再用——立刻拷贝所需字段，回调内只做 O(1)
        val eventType = event.eventType
        val eventPackage = event.packageName?.toString()
        val eventClass = event.className?.toString()
        (application as AndroidMcpApp).container.registry.touch()
        // 本 App 自身进程的事件（滚动/切 Tab 等自操作）不调度建树：只做活性记账，
        // 彻底零建树（省 CPU）；快照新鲜度由 AccessibilityController.snapshot() 的
        // 400ms 树龄兜底（DeviceScreen 2s ticker 会触发按需重建）保证。
        if (EventGate.significant(eventType) && EventGate.shouldBuild(eventPackage, packageName)) {
            AppLogger.log(
                "INFO",
                "A11y",
                "significant event type=0x${eventType.toString(16)} pkg=$eventPackage cls=$eventClass",
            )
            debouncer.schedule(System.currentTimeMillis())
            buildExecutor.schedule({
                if (debouncer.isDue(System.currentTimeMillis())) {
                    publishTree()
                }
            }, SETTLE_MS, TimeUnit.MILLISECONDS)
        }
        // TYPE_WINDOW_CONTENT_CHANGED 等非窗口类事件不在此建树：滚动一屏会连续产生数十次，
        // 每次建树 20-38ms 会在主线程累积成自卡（参考实现 danielealbano/android-remote-control-mcp
        // 明确排除该事件："fires far too frequently to drive cache invalidation without thrashing"）。
        // 树的更新由窗口切换防抖建树 + AccessibilityController.snapshot() 按需兜底保证。
    }

    private fun publishTree() {
        android.os.Trace.beginSection("A11y:publishTree")
        try {
            (application as AndroidMcpApp).container.registry.publish(buildSnapshot())
        } finally {
            android.os.Trace.endSection()
        }
    }

    /**
     * 现建一次快照（在调用线程执行，调用方保证非主线程——建树 20-38ms）。
     * 根节点经 getRootInActiveWindow(FLAG_PREFETCH_DESCENDANTS_HYBRID) 获取（方案 D）：
     * 一次 binder 往返带回根 + 前两层全部节点数据，递归下钻走 childAt() 的兄弟预取，
     * 把建树的 IPC 往返从"每节点数次"压到"每父层级一次"（设备侧 View 树物化成本不变）。
     * 节点在获取线程回收。不发布注册表，由调用方决定：防抖任务随即 publish，或快照兜底直接返回。
     */
    fun buildSnapshot(): Snapshot {
        // getRootInActiveWindow(int) 重载为 API 33 新增：31/32 用无参版本（无预取优化）
        val root = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getRootInActiveWindow(AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID)
        } else {
            rootInActiveWindow
        }
        if (root == null) {
            return Snapshot(
                packageName = ownForegroundPackage(),
                activity = null,
                screen = screenInfo(),
                timestamp = System.currentTimeMillis(),
                root = null,
            )
        }
        val source = root.toSourceNode()
        val uiRoot = TreeBuilder.build(source, windowId = 0)
        // 本 App 前台时活动窗口根节点 packageName 可能为 null（部分设备/窗口态）：
        // 依次回退到重取根节点、自家前台任务（getRunningTasks 仅返回自家任务，恰为所需兜底）
        val windowPkg = root.packageName?.toString()
            ?: rootInActiveWindow?.packageName?.toString()
            ?: ownForegroundPackage()
        val activity = if (windowPkg == packageName) ownTopActivity() else null
        return Snapshot(
            packageName = windowPkg,
            activity = activity,
            screen = screenInfo(),
            timestamp = System.currentTimeMillis(),
            root = uiRoot,
        )
    }

    /** 自家前台任务兜底：getRunningTasks 自 API 29 起仅返回调用方任务（其余返回空） */
    @Suppress("DEPRECATION")
    private fun ownForegroundPackage(): String? = runCatching {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        am.getRunningTasks(1).firstOrNull()?.topActivity?.packageName
    }.getOrNull()

    /** 自家任务的栈顶 activity（仅对本 App 前台时有意义，供设备页展示） */
    private fun ownTopActivity(): String? = runCatching {
        val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
        am.appTasks?.firstOrNull()?.taskInfo?.topActivity?.className
    }.getOrNull()

    private fun screenInfo(): ScreenInfo {
        val dm = resources.displayMetrics
        return ScreenInfo(dm.widthPixels, dm.heightPixels, dm.density)
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: Intent?): Boolean {
        val was = wasConnected
        wasConnected = false
        current.value = null
        debouncer.reset()
        (application as AndroidMcpApp).container.a11yController.markConnected(false)
        AppLogger.log("WARN", "A11y", "accessibility service unbound")
        if (was && A11yGuidance.shouldGuide(
                enabledServicesRaw = Settings.Secure.getString(
                    contentResolver,
                    "enabled_accessibility_services",
                ),
                accessibilityEnabled = Settings.Secure.getInt(contentResolver, "accessibility_enabled", 0) == 1,
                connected = false,
                componentName = "$packageName/${javaClass.name}",
            )) {
            showDisconnectedNotification()
        }
        return super.onUnbind(intent)
    }

    private fun showDisconnectedNotification() {
        val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(this, 0, settingsIntent, PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mcp)
            .setContentTitle("辅助功能已断开")
            .setContentText("点击重新开启")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification)
    }

    override fun onDestroy() {
        current.value = null
        debouncer.reset()
        super.onDestroy()
    }

    private fun AccessibilityNodeInfo.toSourceNode(): SourceNode {
        try {
            val rect = Rect()
            getBoundsInScreen(rect)
            val visible = isVisibleToUser
            return SourceNode(
                className = className?.toString() ?: "Unknown",
                text = text?.toString(),
                contentDesc = contentDescription?.toString(),
                resourceId = viewIdResourceName,
                clickable = isClickable,
                focused = isFocused,
                selected = isSelected,
                enabled = isEnabled,
                visible = visible,
                bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
                children = (0 until childCount).mapNotNull { index ->
                    childAt(index)?.toSourceNode()
                },
            )
        } finally {
            // 节点在获取线程上回收（后台线程获取的节点须显式 recycle，避免系统节点池耗尽）
            recycle()
        }
    }

    /**
     * 预取策略（方案 D）：API 33+ 用 getChild(index, FLAG_PREFETCH_SIBLINGS)——
     * 首次 getChild 一次 binder 往返带回该父节点全部子节点数据，后续兄弟命中本地预取池，
     * 单父层级的 IPC 往返从"每节点一次"降为"每层级一次"；
     * 33 以下（minSdk 31 仅 31/32）维持原 getChild(index) 路径。
     * Kotlin 下带参 Java getter 不合成属性、保留原名（getChild(index, flags)），
     * 与 getRootInActiveWindow(int) 同规则。
     */
    private fun AccessibilityNodeInfo.childAt(index: Int): AccessibilityNodeInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getChild(index, AccessibilityNodeInfo.FLAG_PREFETCH_SIBLINGS)
        } else {
            getChild(index)
        }
}
