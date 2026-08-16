package io.androidmcp.ui.components

import io.androidmcp.core.router.Operation

/** 功能矩阵与基准测试共用的操作中文标签 */
internal val operationLabels = mapOf(
    Operation.SNAPSHOT to "UI 快照",
    Operation.TAP to "点击",
    Operation.SWIPE to "滑动",
    Operation.LONG_PRESS to "长按",
    Operation.DOUBLE_TAP to "双击",
    Operation.TYPE_TEXT to "文本输入",
    Operation.PRESS_KEY to "按键",
    Operation.SCREENSHOT to "截屏",
    Operation.LIST_APPS to "应用列表",
    Operation.OPEN_APP to "打开应用",
    Operation.GLOBAL_ACTION to "全局动作",
    Operation.DISMISS_KEYBOARD to "收起键盘",
    Operation.CLOSE_APP to "停止应用",
    Operation.FILE to "文件访问",
    Operation.PINCH to "捏合",
    Operation.NET_CONNECTIONS to "连接快照",
    Operation.NOTIFICATIONS to "通知",
)
