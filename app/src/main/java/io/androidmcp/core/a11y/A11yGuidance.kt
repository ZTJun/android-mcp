package io.androidmcp.core.a11y

enum class A11yStatus {
    /** 系统辅助功能未开启，或本组件未在已启用列表 */
    DISABLED,

    /** 系统显示已开启且组件已启用，但服务未连接（可能被系统/OEM 杀掉或崩溃标记） */
    ENABLED_DISCONNECTED,

    /** 服务已连接 */
    CONNECTED,
}

object A11yGuidance {

    fun derive(
        enabledServicesRaw: String?,   // Settings.Secure.getString(contentResolver, "enabled_accessibility_services")
        accessibilityEnabled: Boolean, // Settings.Secure 的 accessibility_enabled == 1
        connected: Boolean,            // a11yController.connected 当前值
        componentName: String,         // 本服务完整组件名，如 io.androidmcp.app/io.androidmcp.core.a11y.McpAccessibilityService
    ): A11yStatus {
        if (connected) return A11yStatus.CONNECTED
        if (!accessibilityEnabled) return A11yStatus.DISABLED
        val enabled = enabledServicesRaw
            ?.split(':')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        return if (componentName in enabled) A11yStatus.ENABLED_DISCONNECTED else A11yStatus.DISABLED
    }

    /**
     * 是否需要引导用户重新开启辅助功能：
     * 未连接 且 系统主开关开启 且 已启用服务列表仍含本组件（= 非用户主动关闭，疑似被系统/OEM 杀掉）
     */
    fun shouldGuide(
        enabledServicesRaw: String?,
        accessibilityEnabled: Boolean,
        connected: Boolean,
        componentName: String,
    ): Boolean = derive(enabledServicesRaw, accessibilityEnabled, connected, componentName) == A11yStatus.ENABLED_DISCONNECTED
}
