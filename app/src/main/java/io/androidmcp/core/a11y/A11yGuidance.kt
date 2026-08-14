package io.androidmcp.core.a11y

object A11yGuidance {
    /**
     * 是否需要引导用户重新开启辅助功能：
     * 未连接 且 系统主开关开启 且 已启用服务列表仍含本组件（= 非用户主动关闭，疑似被系统/OEM 杀掉）
     */
    fun shouldGuide(
        enabledServicesRaw: String?,   // Settings.Secure.getString(contentResolver, "enabled_accessibility_services")
        accessibilityEnabled: Boolean, // Settings.Secure 的 accessibility_enabled == 1
        connected: Boolean,            // a11yController.connected 当前值
        componentName: String,         // 本服务完整组件名，如 io.androidmcp.app/io.androidmcp.core.a11y.McpAccessibilityService
    ): Boolean {
        if (connected || !accessibilityEnabled) return false
        val enabled = enabledServicesRaw
            ?.split(':')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        return componentName in enabled
    }
}
