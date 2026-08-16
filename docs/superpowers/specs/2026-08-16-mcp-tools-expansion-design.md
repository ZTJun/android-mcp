# MCP 技能扩展与可观测性设计（v1.1 剩余目标）

> 日期：2026-08-16 ｜ 状态：待评审
> 配套研究：`.agents/research/2026-08-16-c-round-feasibility.md`（本地，通知/网络监控/剪贴板可行性结论）
> 参考项目：danielealbano/android-remote-control-mcp（57 工具，同类最强参考）

## 1. 背景与目标

当前 11 个 MCP 工具已覆盖基础操控（快照/截图/点击/滑动/输入/按键/设备状态/应用列表）。
本轮目标：

1. **工具集扩展**：新增 26 个工具（11 → 37），覆盖系统动作、应用管理、文件、网络、
   剪贴板、通知等类别；
2. **可观测性**：设置 Tab 新增可观测性子页（会话数/SSE 连接数/会话上限配置）；
   WatchDog 落地（读 UiTicker metrics 判失速，可配置自动拉起）。

**明确不做**（依据 C 轮可行性报告）：VpnService 抓包（VPN 独占互斥、常驻通知、
实现成本高）；内容级网络监控（TLS 加密不可行）；任意 Intent 工具（需特权，
`open_app` 覆盖 90% 场景）；相机/定位工具（权限重、价值低）；剪贴板 Shizuku 读
（无免 root 路径）；默认输入法方案（成本高）。

## 2. 架构决策

### 2.1 新工具分级接入（方案 A，已确认）

按工具能力性质分三类接入，全部走现有 `ToolDefinitions → McpToolController → ChannelRouter` 链路：

| 类别 | 接入方式 | 工具 |
|---|---|---|
| 双通道 | 标准 `ChannelRouter.execute()` + Operation 新值，自动获得矩阵/基准/fallback | open_app、open_notifications、open_quick_settings |
| Shizuku 单通道 | 复用 `listInstalledApps` 模式（校验矩阵启用 SHIZUKU） | dismiss_keyboard、close_app、list_files、read_file、write_file、append_file、delete_file、download_file、pinch、list_tcp_connections |
| 纯 app 能力 | `operation = null`，恒注册（不走矩阵） | find_nodes、get_node_details、wait_for_idle、get_clipboard、set_clipboard、scroll（复用 SWIPE）、get_network_usage（内部级联：使用情况访问授权 → NetworkStatsManager，否则 shizuku 已启用 → dumpsys 解析，否则明确报错并指引） |
| 权限工具组 | NOTIFICATIONS 操作（矩阵特殊行，见 2.3）+ NotificationController 双实现 | 通知 6 工具 |

实现要点：
- `ToolDefinition.operation` 改为 `Operation?`；`McpToolController.syncTools()` 中
  `operation == null` 的工具恒注册，其余维持 `hasAnyChannel` 判定；
- `scroll` 复用 `Operation.SWIPE`（方向语义 → 屏幕坐标换算后调 `router.swipe`），
  不新增枚举值。

### 2.2 Operation 枚举扩展与通道支持元数据

`Operation` 新增：`OPEN_APP`、`GLOBAL_ACTION`、`DISMISS_KEYBOARD`、`CLOSE_APP`、
`FILE`、`PINCH`、`NET_CONNECTIONS`、`NOTIFICATIONS`（共 8 个）。

每个枚举值携带 `supportedChannels: Set<Channel>`（默认 `{ACCESSIBILITY, SHIZUKU}`）：

| Operation | a11y | shizuku | 说明 |
|---|---|---|---|
| OPEN_APP | ✓ | ✓ | a11y=context launch intent（需 Manifest `<queries>` 可见性声明）；shizuku=`monkey -p <pkg> 1` |
| GLOBAL_ACTION | ✓ | ✓ | a11y=`performGlobalAction`；shizuku=`cmd statusbar expand-notifications / expand-quicksettings` |
| DISMISS_KEYBOARD | ✗ | ✓ | a11y 无跨应用收起键盘 API |
| CLOSE_APP | ✗ | ✓ | shizuku=`am force-stop` |
| FILE | ✗ | ✓ | shizuku 持久 shell |
| PINCH | ✗ | ✓ | a11y GestureDescription 不支持多指；shizuku 双线 `input swipe` |
| NET_CONNECTIONS | ✗ | ✓ | `/proc/net/tcp{,6}` shell 可读（SELinux 放行） |
| NOTIFICATIONS | 特殊 | ✓ | 见 2.3 |

**矩阵 UI 规则（已确认）**：无实现的通道 Checkbox 常驻显示、置灰 Disabled 不可点；
有实现的通道维持现有交互（勾选启用 + 通道健康监测 Snackbar 引导）。

现有 9 个 Operation 默认双通道支持，元数据不改变现有行为；`LIST_APPS` 补
`supportedChannels = {SHIZUKU}`（现状即 Shizuku 专属，灰显 a11y 列是现状修正）。

### 2.3 通知工具的特殊矩阵行

通知工具不属于 a11y/shizuku 任一双通道路由，其可用性 = NLS 授权状态 或 Shizuku
副通道启用。矩阵行设计：

- **a11y 列**：NLS 授权状态指示（`NotificationController.listenerGranted`），
  Disabled 不可勾选；点击行内该列跳转系统通知使用权设置
  （`ACTION_NOTIFICATION_LISTENER_SETTINGS`）；
- **shizuku 列**：正常矩阵开关（控制 `cmd notification` 免授权副通道，需 Shizuku
  存活+已授权，沿用现有 Snackbar 监测引导）；
- **工具注册条件**：NLS 已授权（主实现）或 NOTIFICATIONS 的 shizuku 通道已启用
  （副实现）。两者都不满足时工具不注册。

## 3. 新工具清单（26 个）

### 3.1 系统动作（5 个）

| 工具 | 参数 | 说明 |
|---|---|---|
| `open_app` | package（必填） | 启动应用。a11y=launch intent（Manifest 加 `<queries>` 声明 launcher 可见性）；shizuku=monkey |
| `open_notifications` | channel | 展开通知栏。双通道 |
| `open_quick_settings` | channel | 展开快速设置。双通道 |
| `dismiss_keyboard` | channel | 收起输入法（shizuku=`input keyevent 111` ESC） |
| `close_app` | package（必填） | force-stop 应用（Shizuku 专属）。对自身 force-stop 会杀 server（会话丢失），工具描述注明 |

### 3.2 查询类（3 个，纯 app 能力）

| 工具 | 参数 | 说明 |
|---|---|---|
| `find_nodes` | text/contentDesc/resourceId（至少一个，精确匹配）、channel | 在当前注册表树中查找，返回节点数组（含 id/text/bounds）。数据源=registry 实时树，非路由快照 |
| `get_node_details` | elementId（必填） | 返回单节点全量信息（text/contentDesc/resourceId/bounds/clickable 等） |
| `wait_for_idle` | timeoutMs（默认 5000）、windowMs（默认 1000） | 等待 a11y 事件静默 windowMs 毫秒（registry.lastPublishAt 活性判定）；返回 `{"idle":true/false,"elapsedMs":...}` |

### 3.3 剪贴板（2 个，纯 app 能力）

| 工具 | 说明 |
|---|---|
| `set_clipboard` | `ClipboardManager.setPrimaryClip`，无限制直接写 |
| `get_clipboard` | 两段式：a11y 服务 context 直读 → null 时走可聚焦 overlay 窗口重试（cliprelay 方案：1×1 透明 `TYPE_ACCESSIBILITY_OVERLAY` + `FLAG_ALT_FOCUSABLE_IM`，读完即移除）。返回带 `source` 字段（direct/focus-window）与空/被拒语义说明。Android 12+ 系统 toast 属正常行为，工具描述注明。a11y 未连接时仅直读 |

### 3.4 文件（6 个，Shizuku 专属）

| 工具 | 参数 | 说明 |
|---|---|---|
| `list_files` | path（默认 /sdcard/）、recursive=false | 列目录（shell `ls -la` 或 `find`），返回条目名/类型/大小 |
| `read_file` | path（必填）、maxBytes（默认 65536） | `cat`，超限截断并注明。**文本安全：仅返回大小 ≤ maxBytes 的内容，超限返回头部 + truncated 标志** |
| `write_file` | path、content（必填） | 覆盖写（shell 重定向，UTF-8） |
| `append_file` | path、content（必填） | 追加写 |
| `delete_file` | path（必填） | 删除文件或目录（`rm -f` / 目录 `rm -rf`）；白名单前缀校验与文件相同，工具描述提示目录删除不可逆 |
| `download_file` | url、path（可选，默认 /sdcard/Download/） | 进程内 HTTP 下载（20MB 上限/30s 超时，设备无 wget 实测驱动）；文件名取 URL 尾部，非法字符过滤 |

**路径白名单与安全**（纯逻辑 `PathGuard`，JVM 单测覆盖）：
- 允许前缀：`/sdcard/`、`/storage/emulated/0/`、`/data/local/tmp/`
  （不含 app 私有目录——shell uid 不可写，R9 裁定）；
- 校验：绝对路径、规范化后（`..`/`.` 折叠）仍落在白名单前缀内；
  **符号链接二次确认（`readlink -f`）不做**——威胁模型前提是攻击者已持有 shell
  权限（白名单防的是误操作与注入，非 shell 对抗），终审裁定记录于实现账本；
- shell 参数沿用既有单引号包裹 + `'\''` 转义约定。

### 3.5 手势（2 个）

| 工具 | 参数 | 说明 |
|---|---|---|
| `scroll` | direction（up/down/left/right，必填）、distanceRatio（默认 0.6）、durationMs | 屏幕中心起止的方向滑动，复用 SWIPE 操作 |
| `pinch` | scale（<1 捏合 / >1 张开，必填）、centerX/centerY（默认屏幕中心）、durationMs | Shizuku 双线 `input swipe`（两条并发对角滑动） |

### 3.6 网络（2 个）

| 工具 | 参数 | 说明 |
|---|---|---|
| `get_network_usage` | —（可选后续加时间段） | 每应用 Rx/Tx 字节。主实现 NetworkStatsManager（需用户授权使用情况访问）；无授权时 fallback shizuku `dumpsys netstats --uid` 解析（级联逻辑见 2.1 纯 app 能力行）。返回 `{"granted":bool,"apps":[{package,rx,tx}]}` |
| `list_tcp_connections` | — | Shizuku `cat /proc/net/tcp{,6}` 解析四元组+状态+uid→包名映射。工具描述注明瞬时快照、无历史、无域名 |

### 3.7 通知（6 个，NOTIFICATIONS 组）

| 工具 | 参数 | 说明 |
|---|---|---|
| `notification_list` | — | 活动通知列表（app、title、text、time、actions、可回复标记）；NLS 与 shizuku dump 合并去重（key 对齐） |
| `notification_open` | id（必填） | `contentIntent.send()`，带 BAL 选项（API 34+ `MODE_BACKGROUND_ACTIVITY_START_ALLOWED`） |
| `notification_dismiss` | id（必填） | NLS=`cancelNotification`；shizuku 副通道无 cancel（`cmd notification` 无此子命令）→ 副通道下该工具报明确错误 |
| `notification_snooze` | id、durationMs | NLS=`snoozeNotification` |
| `notification_action` | id、actionIndex | 点击通知按钮（`action.actionIntent.send()`） |
| `notification_reply` | id、text | `RemoteInput` 回复 |

通知 ID = SHA-256(key) 前 6 hex（对齐参考项目，跨通道稳定）。

**Android 版本坑**（写入工具描述/引导文案）：
- Android 13+ 侧载 App 首次授权通知使用权被受限设置拦截（App 信息 → 允许受限设置）；
- Android 15 敏感通知（2FA 等）对非受信 listener 遮蔽（标题→app 名、文本→Content
  hidden）；**shizuku `cmd notification get` 不受遮蔽影响**（redact=false dump），
  是敏感通知唯一可读路径；
- 通知内容属敏感数据：工具返回原样给已认证客户端（Bearer token 已保护），AppLogger
  日志不记录通知文本内容。

## 4. get_device_state 扩展与快照过滤

### 4.1 get_device_state 补三字段（纯 app 能力，无新增权限除 ACCESS_NETWORK_STATE）

```json
"battery": { "level": 85, "charging": true },
"network": { "connected": true, "type": "wifi", "transport": "WIFI" },
"orientation": { "value": "portrait", "rotationDegrees": 0 }
```

- battery：`BatteryManager`（ACTION_BATTERY_CHANGED sticky intent）；
- network：`ConnectivityManager`（**Manifest 需新增 `ACCESS_NETWORK_STATE` 权限**）；
- orientation：`Resources.configuration.orientation` + `Display.getRotation`。
- 各值获取失败时字段置 null 不抛错（设备状态工具容错优先）。

### 4.2 take_snapshot 过滤参数

`schema` 新增：`focusedOnly`（bool，默认 false，只返回焦点节点子树）与
`depthLimit`（int，默认 0=不限制，限制输出树深度）。**实现于工具输出层**（先取
完整快照再做纯函数过滤，不动建树链路）；过滤逻辑独立 `SnapshotFilter` 纯函数 +
JVM 单测；`take_screenshot` 的 annotated 标注仍用完整快照（不受过滤影响）。

## 5. 可观测性

### 5.1 会话数 / SSE 连接数 / 会话上限

- **会话数**：mcpSdk 0.15.0 公开 API `Server.getSessions()`（已核实 class 签名），
  `McpToolController` 暴露 `sessionCount: StateFlow<Int>`，经 UiTicker 订阅者每 2s
  刷新（复用现有节拍器架构，页面不可见即注销）；
- **SSE 连接数**：`McpHttpServer` 在 GET /mcp（SSE 流建立）与流关闭处计数，
  `sseConnectionCount: StateFlow<Int>`。命名诚实——UI 显示"SSE 连接"而非"TCP 连接"；
- **会话上限**：SettingsRepository 新增 `maxSessions`（默认 8，范围 1–32，设置页
  数值选择）；`McpHttpServer` 在 /mcp 拦截：请求无 `Mcp-Session-Id` 头（新会话）且
  `sessions.size >= maxSessions` → 429 "session limit reached"。既有会话不受影响；
- **UI**：设置 Tab 新增「可观测性」子页（会话数/SSE 连接数/上限配置，MD3 子页模式，
  参照现有「关于」子页），主 Tab（MCP Tab）保持简洁不新增卡片。

### 5.2 WatchDog

- 纯逻辑 `WatchDogPolicy`（JVM 可测）：输入 UiTicker metrics 快照 + 当前 tick，
  判定规则——任意订阅者 `lastRunTick` 落后当前 tick 超过阈值（默认 5s，即 500
  ticks）或 `timeoutCount`/`missedRuns` 在窗口内持续增长 → 失速；
- `WatchDog` 执行器：UiTicker 订阅者（10s 周期）调 `WatchDogPolicy`；失速时
  AppLogger ERROR + 状态暴露 `stalled: StateFlow<Boolean>`；
- **拉起**（配置开关 `watchdog_restart`，默认关）：失速持续 3 个周期且 server 期望
  状态为 ON 时重启 Mcp server（复用现有重启路径；会话丢失是已知行为）；
- UI：节拍器调试子页展示 WatchDog 状态与失速计数（观测点预留的落地）。

## 6. 代码组织与原子任务划分

### 6.1 ToolDefinitions 拆分（任务 T2 骨架）

现状单文件 375 行，37 工具后 ~1200 行。拆为：

```
core/mcp/tools/
├── ToolsCore.kt        # 现有 11 工具（迁移，行为不变）
├── ToolsQuery.kt       # find_nodes/get_node_details/wait_for_idle/clipboard×2
├── ToolsSystem.kt      # open_app/open_notifications/open_quick_settings/dismiss_keyboard/close_app
├── ToolsGesture.kt     # scroll/pinch
├── ToolsFile.kt        # 文件 6 工具
├── ToolsNetwork.kt     # get_network_usage/list_tcp_connections
└── ToolsNotification.kt# 通知 6 工具
```

`ToolDefinitions.all()` = 各 object 列表拼接（聚合点留在 `core/mcp/ToolDefinitions.kt`，
保持单一入口；T7–T10 串行追加各自的 object 引用）；`ToolArgs`/`KeyCodes` 等共享设施
保留原处。拆分是机械重构，**不改变任何工具行为**，以全量单测 + 模拟器
tools/list 冒烟验证回归。

### 6.2 原子任务表（子代理串行执行，每个完成后交叉验收再派下一个）

> 每任务：开发子代理实现 + TDD（纯逻辑必配 JVM 单测），完成后派独立验收子代理
> （跑 `./gradlew :app:testDebugUnitTest` + `:app:assembleDebug` + 指定锚点 grep +
> 设备交互用 MCP 工具验证）。验收通过并 commit 后进入下一任务。

| # | 任务 | 可改文件 | 验证要点 |
|---|---|---|---|
| T1 | Operation 扩展 + 矩阵灰显 | `core/router/Channel.kt`、`ui/matrix/MatrixScreen.kt`、`ui/components/OperationLabels.kt`、`app/src/test/` 对应新增 | supportedChannels 元数据；矩阵 codec 新值往返测试；Disabled checkbox UI；LIST_APPS a11y 列灰显 |
| T2 | ToolDefinitions 拆分骨架 + op nullable + syncTools 适配 | `core/mcp/ToolDefinitions.kt`、`core/mcp/McpToolController.kt`、`core/mcp/tools/ToolsCore.kt`（新建） | 纯重构回归：全量单测绿 + 模拟器 tools/list 仍 11 工具 |
| T3 | DeviceController 接口 + ChannelRouter 路由扩展 | `core/router/DeviceController.kt`、`core/router/ChannelRouter.kt`、router 测试 | 新方法默认 UnsupportedOperationException；路由 fallback 单测（fake 控制器） |
| T4 | a11y 实现（openApp/globalAction） | `core/a11y/AccessibilityController.kt` | launch intent + Manifest `<queries>`（**改 AndroidManifest.xml**） |
| T5 | 纯逻辑解析器包 | `core/shizuku/PathGuard.kt`、`core/shizuku/ProcNetParser.kt`、`core/shizuku/NetStatsParser.kt`、`core/shizuku/NotificationDumpParser.kt`（均新建）+ 测试 | 白名单/逃逸/解析单测 |
| T6 | ShizukuController 全量扩展 | `core/shizuku/ShizukuController.kt` | 系统动作/文件组/pinch/网络快照，shell 转义约定 |
| T7 | A 轮查询类工具 + 剪贴板 + 设备状态扩展 + 快照过滤 | `core/mcp/tools/ToolsQuery.kt`、`core/a11y/ClipboardBridge.kt`、`core/mcp/DeviceStateBuilder.kt`、`core/model/SnapshotFilter.kt`（新建）、`core/mcp/ToolDefinitions.kt`（拼接处） | find_nodes/剪贴板两段式/过滤纯函数单测；模拟器 get_device_state 三新字段 |
| T8 | 系统动作 + 手势工具定义 | `core/mcp/tools/ToolsSystem.kt`、`core/mcp/tools/ToolsGesture.kt` | scroll 方向换算纯函数测试；模拟器 open_app/close_app/scroll |
| T9 | 文件 + 网络工具定义 | `core/mcp/tools/ToolsFile.kt`、`core/mcp/tools/ToolsNetwork.kt` | 模拟器文件读写往返 + 白名单拒绝案例 + netstats |
| T10 | 通知子系统 | `core/notification/`（新目录：NLS service/controller）、`core/mcp/tools/ToolsNotification.kt`、`AndroidManifest.xml`、`ui/matrix/MatrixScreen.kt`（特殊行）、引导文案 | NLS 授权流程（模拟器 cmd 授权）、`cmd notification list/get` 实测、dump parser 单测 |
| T11 | 可观测性：会话数/SSE 连接/上限 + 设置子页 | `core/mcp/McpToolController.kt`、`core/mcp/McpHttpServer.kt`、`core/settings/SettingsRepository.kt`、`ui/settings/`（新「可观测性」子页 + 入口导航） | 429 上限触发实测；mcp.py 双会话验证；主 Tab 保持简洁 |
| T12 | WatchDog | `core/watchdog/`（新建）、`core/di/AppContainer.kt`、`ui/features/` 调试子页、测试 | 失速判定纯函数单测；调试页展示 |
| T13 | 文档收尾 | `README.md`、根 `AGENTS.md`、`docs/UI-GUIDELINES.md`（如需） | 工具清单/剩余目标更新；提交前必检清单 |

每个实现任务派发文本必须包含：权威路径校验要求、禁改文件（`libs.versions.toml`、
他人任务文件）、验证命令、相关研究归档路径、技术约定摘要（CancellationException
rethrow、shell 转义、列表语义合并等）。**行为以 AOSP 为准**：涉及 Android API
语义问题（权限/Shell 命令/系统服务行为）必须先检索官方文档
（developer.android.com 或 AOSP 源码）再实现，禁止臆想行为；不做 OEM 定制 ROM
的兼容性假设（未来真机报告异常再单独维护）。**同一实现 ≥2 次未达预期时**，先
调查是否存在可参考的相似实现（开源仓库/参考项目清单见根 AGENTS.md）再继续，
不要无脑重试。

### 6.3 里程碑与验收

- **M1（T1–T7）**：A 轮完成——模拟器 E2E：`open_app` 打开设置、剪贴板写读、
  find_nodes 定位、get_device_state 三字段、快照过滤；tools/list 从 11 → 20；
- **M2（T8–T9）**：B 轮完成——文件写读往返、白名单拒绝、close_app、scroll、
  netstats；tools/list → 31；
- **M3（T10）**：通知完成——NLS 授权 + 6 工具实测（模拟器用 `cmd notification post`
  造通知验证 list/dismiss）；tools/list → 37；
- **M4（T11–T13）**：可观测性 + WatchDog + 文档；最终全量单测（112+新增）绿、
  assembleDebug、mcp.py 全工具冒烟、README/AGENTS 更新、提交。

## 7. 测试策略

- **JVM 单测**（纯逻辑，每个新增解析器/判定器/过滤器必配）：PathGuard 白名单与
  逃逸、ProcNetParser、NetStatsParser、NotificationDumpParser、SnapshotFilter、
  scroll 方向换算、WatchDogPolicy、矩阵 codec 新枚举往返、DeviceStateBuilder 组装
  （可测纯部分）、ClipboardBridge 决策逻辑；
- **模拟器 E2E**（设备交互，验收子代理优先走 MCP 工具，非必要不用 adb）：
  各里程碑清单见 6.3；通知授权的受限设置流程在 Android 14 模拟器上可复现，
  `cmd notification list/get` 实测是副通道硬验证。**server 被杀恢复窗口**：
  `close_app` 对自身包名会杀 server（自动恢复期间会话不可用），验收直接用
  `scripts/mcp.py` 驱动（内置 Session not found 自动重建重试），无需 adb 干预；
- **不引入 Robolectric**（项目铁律）；Android 框架类靠模拟器验证。

## 8. 风险与未知点

| 风险 | 应对 |
|---|---|
| `cmd notification get` 稳定性 | AOSP Android 12+ 源码实证的稳定 shell 接口（本 minSdk 31 全覆盖）；以 AOSP 行为为准，OEM 差异不在本轮考虑（真机报告异常再维护） |
| 剪贴板 overlay 焦点被抢 | AOSP 层面读完即移除（窗口瞬时存在）；两段式设计：直读成功即返回，overlay 失败返回明确错误 + 建议（先聚焦输入框再读）；A12+ toast 预期内 |
| toybox `wget` 可用性 | AOSP toybox 自 Android 9 起含 wget，以 AOSP 为准；执行时探测命令存在性，缺失返回明确错误 |
| `am force-stop` 自己 → server 被杀 | 工具描述与文档注明（会话丢失是已知行为，自动恢复机制已存在）；验收用 mcp.py 自动重建，无需 adb |
| mcpSdk `getSessions()` 包含已终止会话导致计数虚高 | SDK 会话无 TTL（现有行为）；UI 语义标注"会话（无 TTL）"；上限判定同样基于该 map |
| PACKAGE_USAGE_STATS 授权引导 | 无授权时工具返回 `{"granted":false,...}` + 指引文案（工具响应内引导，不新增 UI 页面） |

## 9. 完成定义

1. 37 个工具全部注册且 schema 正确（`tools/list` 验证），旧 11 工具行为零回归；
2. 功能矩阵 8 个新操作行展示正确（灰显/特殊行/通道监测），矩阵 codec 前后兼容
   （旧数据反序列化不崩、缺省回退默认）；
3. 纯逻辑新增全部有 JVM 单测，全量单测绿；`assembleDebug` 通过；
4. M1–M4 里程碑模拟器 E2E 全部通过（验收子代理独立交叉验证）；
5. 设置 Tab「可观测性」子页展示会话数/SSE 连接数，会话上限可配且生效（429 实测）；
6. WatchDog 失速告警与拉起（开关控制）落地，调试页可见；
7. README 工具清单更新；根 AGENTS.md 剩余目标勾销；无隐私泄露（提交前必检清单）。
