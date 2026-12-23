# 权限清单（按用途分类）

> 本文件分类整理 Android MCP 运行所需的全部权限与授权面。
> 「声明」= Manifest 中声明的权限/绑定；「授权」= 用户在系统设置中逐项授予
> （非 Manifest 运行时权限）；「能力」= 授权解锁的通道能力（对应功能矩阵）。

## 1. Android 原生权限（Manifest `uses-permission`）

| 权限 | 用途 | 备注 |
|---|---|---|
| `INTERNET` | MCP server / 日志服务 HTTP 通信、`download_file` 进程内下载 | 常规权限，安装即授予 |
| `ACCESS_NETWORK_STATE` | `get_device_state` 的 network 字段（ConnectivityManager 查询） | 常规权限，安装即授予 |
| `CHANGE_NETWORK_STATE` | 前台服务类型 `connectedDevice` 的配套要求 | targetSdk 35 lint 硬性要求 |
| `FOREGROUND_SERVICE` | MCP server 前台服务 | 常规权限 |
| `FOREGROUND_SERVICE_CONNECTED_DEVICE` | 前台服务类型 `connectedDevice`（MCP 属已连接设备类服务） | 常规权限 |
| `POST_NOTIFICATIONS` | Android 13+ 应用自行发通知（断连引导/服务运行中通知） | Android 13+ 运行时权限（App 发通知时弹窗，与通知**读取**无关） |

## 2. 系统绑定权限（service 的 `android:permission`，系统级授予）

| 绑定权限 | 服务 | 用途 | 用户操作 |
|---|---|---|---|
| `BIND_ACCESSIBILITY_SERVICE` | `McpAccessibilityService` | a11y 通道：快照/手势/全局动作/截图/文本注入 | 设置 → 无障碍 → 开启本应用（见 §4） |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | `McpNotificationListenerService` | 通知主通道：列表/打开/关闭/延后/按钮/回复 | 设置 → 通知使用权 → 开启本应用（见 §4） |
| `INTERACT_ACROSS_USERS_FULL` | `ShizukuProvider` | Shizuku binder 服务（API 库标准声明） | 随 Shizuku 库，无需用户操作 |

## 3. Shizuku 授权（第三方特权框架）

| 项 | 说明 |
|---|---|
| API 权限声明 | `moe.shizuku.manager.permission.API_V23`（Shizuku 库内声明，安装即授予） |
| 用户授权 | 在 Shizuku Manager 中勾选本应用（`Shizuku.pingBinder` / `permissionGranted` 判定） |
| 解锁能力 | shell 特权（uid shell）：`uiautomator dump`、`input`、`pm`、`am`、`cmd statusbar/notification`、白名单内文件读写、`screencap` |
| 前置条件 | 设备需运行 Shizuku daemon（无线调试/root 启动），否则通道不可用 |

## 4. 用户授权类（系统设置中逐项授予，非 Manifest 权限）

| 授权 | 用途 | 授予路径 | 注意 |
|---|---|---|---|
| 辅助功能（无障碍） | a11y 通道全部能力 | 设置 → 无障碍 → Android MCP | 断开时 Device Tab 有引导横幅；`uiautomator` 会短暂顶掉 |
| 通知使用权 | 通知主通道（NLS） | 设置 → 通知使用权 → Android MCP | **Android 13+ 侧载应用需先「允许受限设置」**（应用信息 → ⋮）；Android 15 敏感通知对非受信 listener 遮蔽（副通道不受影响） |
| 使用情况访问 | `get_network_usage` 的 NetworkStatsManager 查询 | 当前应用未声明 `PACKAGE_USAGE_STATS`，系统设置中可能没有此入口 | 无此授权时尝试 Shizuku，返回 `granted=false`，统计结果可能为空 |
| 剪贴板读取（隐式） | `get_clipboard` | 无显式设置项 | Android 10+ 仅焦点窗口/默认 IME 可读；App 用可聚焦 overlay 技巧读取，读他人写入时 Android 12+ 弹系统 toast |

## 5. 包可见性（`<queries>`）

| 声明 | 用途 |
|---|---|
| `MAIN` + `LAUNCHER` intent-filter | `open_app`（a11y 通道）经 `getLaunchIntentForPackage` 解析启动入口；Android 11+ 无此声明则不可见 |

## 6. 通道能力一览（授权 → 能力 → 对应工具/操作）

### 6.1 a11y 通道（辅助功能授权）

| 能力 | 实现 | 工具/操作 |
|---|---|---|
| UI 树快照（30–40ms 实时） | `rootInActiveWindow` 建树 + EventGate/防抖 | take_snapshot、find_nodes、get_node_details、wait_for_element、elementId 定位 |
| 手势 | `dispatchGesture` | tap / swipe / long_press / double_tap / scroll（复用 SWIPE） |
| 文本注入（含中文） | `ACTION_SET_TEXT` | type_text |
| 全局动作 | `performGlobalAction` | open_notifications、open_quick_settings（真 QS）、press_key(home/back/recents) |
| 截图 | `takeScreenshot`（380ms 节流） | take_screenshot |
| 剪贴板（焦点技巧） | 可聚焦 `TYPE_ACCESSIBILITY_OVERLAY` 窗口 | get_clipboard |

### 6.2 Shizuku 通道（Shizuku 授权）

| 能力 | 实现 | 工具/操作 |
|---|---|---|
| UI 快照（约 2s） | `uiautomator dump` 解析 | take_snapshot（fallback） |
| 系统动作 | `monkey` / `am force-stop` / `cmd statusbar` / `input keyevent` | open_app、close_app、open_notifications、open_quick_settings（设置面板）、dismiss_keyboard |
| 文件访问 | 持久 shell + 三前缀白名单 | list_files / read_file / write_file / append_file / delete_file |
| 捏合 | 双线 `input swipe` | pinch |
| 应用列表 | `pm list packages -3 -e` | list_installed_apps |
| 网络快照 | `/proc/net/tcp{,6}` 解析 | list_tcp_connections |
| 网络用量（副通道） | `dumpsys netstats --uid`（Android 14+ 无数据） | get_network_usage（fallback） |
| 通知副通道 | `cmd notification list/get/snooze`（免通知使用权，A15 遮蔽下可读全文） | notification_list 等（仅列表/延后） |

### 6.3 纯 app 能力（无需通道授权）

| 能力 | 工具 |
|---|---|
| 剪贴板写入 | set_clipboard |
| 设备状态（机型/屏幕/前台应用/电量/网络/方向/通道健康） | get_device_state |
| 等待 UI 静默 | wait_for_idle |

## 7. 权限与工具的对应总表（速查）

| 工具 | 依赖权限/授权 | 通道 |
|---|---|---|
| take_snapshot / take_screenshot / tap / swipe / long_press / double_tap / type_text / press_key / scroll | 辅助功能 或 Shizuku | 双通道 |
| wait_for_element / find_nodes / get_node_details | 辅助功能（事件流/实时树） | a11y 为主 |
| open_app / open_notifications / open_quick_settings | 辅助功能 或 Shizuku（+ `<queries>` 可见性） | 双通道 |
| dismiss_keyboard / close_app / pinch | Shizuku | 仅 Shizuku |
| list_installed_apps | Shizuku | 仅 Shizuku |
| list_files / read_file / write_file / append_file / delete_file / download_file | Shizuku（三前缀白名单） | 仅 Shizuku |
| list_tcp_connections | Shizuku | 仅 Shizuku |
| get_network_usage | 使用情况访问（主）或 Shizuku（副） | 级联 |
| get_clipboard / set_clipboard | 剪贴板（无显式授权；读取受 Android 10+ 焦点限制） | 纯 app |
| get_device_state / wait_for_idle | `ACCESS_NETWORK_STATE` 等常规权限 | 纯 app |
| notification_*（6 工具） | 通知使用权（主）或 Shizuku（副，仅列表/延后） | 权限组 |
