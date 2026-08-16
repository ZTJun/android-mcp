# 架构

本文描述 Android MCP 的**运行时架构**：组件如何协作、MCP 请求如何在双通道上执行。
聚焦「如何」而非「为什么」（设计决策与规格见 `docs/superpowers/specs/`）。内容以源码为准，
与源码冲突时以源码为准。

---

## 1. 概述

Android MCP 是一个**跑在 Android 手机本地的 MCP server App**：Ktor Netty HTTP 引擎与官方
MCP Kotlin SDK 内嵌在 APK 中，AI agent 通过标准 MCP Streamable HTTP（`/mcp`）+ Bearer token
接入后即可实时操控手机，无需电脑中转。

核心设计决策（以代码为准）：

| 决策 | 说明 |
|---|---|
| **双通道互备** | AccessibilityService（实时，快照 30-40ms）+ Shizuku（shell 特权，可做文件/网络类能力）。同一操作两种实现，路由失败自动 fallback |
| **实时性优先** | a11y 通道事件驱动建树 + 400ms 树龄兜底，快照远快于 `uiautomator dump`（约 2s） |
| **本地执行** | MCP server 内嵌 APK，客户端只需网络可达；无需 ADB/电脑 |
| **矩阵驱动工具注册** | 每个工具绑定 `Operation`，功能矩阵（Operation×Channel 启用位）决定工具是否注册；纯 app 能力工具恒注册 |
| **基准自动选路** | 自动基准（只读操作，N=5 中位数）结果决定每操作的默认首选通道 |
| **token 热更新** | token 变更不重启 server（会话保留）；host/port/TLS/调试配置变更才重启 |
| **会话无 TTL** | 会话不设超时；server（引擎/进程）重启后旧会话失效，客户端须自动重建 initialize |
| **调试模式默认关** | 免 token 需「调试模式开启 且 对应端点勾选」双条件；默认仅本机绑定 |

---

## 2. 组件总览

### 依赖注入关系

```mermaid
graph TB
    App["AndroidMcpApp (container 持有者)"]
    Container["AppContainer（ServiceLocator）"]

    App -->|"onCreate 构建"| Container
    Container --> Settings["SettingsRepository（DataStore）"]
    Container --> Registry["ElementRegistry（实时 UI 树）"]
    Container --> A11y["AccessibilityController"]
    Container --> Shizuku["ShizukuManager（binder+持久 shell）"]
    Container --> ShizukuCtrl["ShizukuController"]
    Container --> Router["ChannelRouter"]
    Container --> Benchmark["BenchmarkRunner"]
    Container --> Notif["NotificationProvider"]
    Container --> Tools["McpToolController（SDK Server）"]
    Container --> Tls["TlsCertManager"]
    Container --> Http["McpHttpServer（Ktor Netty）"]
    Container --> Watchdog["WatchDog"]

    Registry --> A11y
    Shizuku --> ShizukuCtrl
    A11y --> Router
    ShizukuCtrl --> Router
    Settings --> Router
    Router --> Benchmark
    Router --> Tools
    Settings --> Tools
    Notif --> Tools
    Tools --> Http
    Settings --> Http
    Tls --> Http
    Http -.重启.-> Watchdog

    A11ySvc["McpAccessibilityService（系统管理）"] -.发布树.-> Registry
    NLSSvc["McpNotificationListenerService（系统管理）"] -.posted/removed.-> Notif
    Ticker["UiTicker（全局 100Hz）"] -.订阅.-> Watchdog
```

### 组件清单

| 组件 | 职责 | 依赖 |
|---|---|---|
| `AndroidMcpApp` | Application 入口：进程判定、日志/节拍器初始化、Conscrypt 注入、首启 token 与自动基准 | AppContainer |
| `AppContainer` | ServiceLocator：持有全部单例并按依赖序构建；注册 watchdog 订阅 | — |
| `SettingsRepository` | DataStore 读写（token/host/port/TLS/矩阵/基准/调试/节拍器/会话上限）；实现 `SettingsRepositoryDelegate` 供路由查询 | DataStore |
| `ElementRegistry` | 实时 UI 树注册表：`publish`/`touch`/`live` 事件流；稳定 ID 生成 | — |
| `AccessibilityController` | a11y 通道 `DeviceController` 实现：手势/ACTION_SET_TEXT/全局动作/截图（380ms 节流） | ElementRegistry、McpAccessibilityService |
| `McpAccessibilityService` | 无障碍服务：事件记账（O(1)）→ EventGate 分级 → 防抖建树（后台单线程）；断连引导通知 | ElementRegistry |
| `ShizukuManager` | binder 状态监听 + 权限；持久 shell 执行（标记协议、串行、超时重建） | Shizuku API |
| `ShizukuController` | shizuku 通道 `DeviceController` 实现：input/uiautomator/screencap/pm/cmd；文件白名单 | ShizukuManager |
| `ChannelRouter` | `execute()`：enabled∩benchmark 选通道 → 失败 fallback；矩阵校验 | 两通道控制器、SettingsRepository |
| `BenchmarkRunner` | 自动基准（只读操作、串行、中位数）→ 持久化 | ChannelRouter、SettingsRepository |
| `NotificationProvider` | 通知主通道：NLS 内存活动列表 + open/dismiss/snooze/action/reply 操作 | McpNotificationListenerService |
| `McpToolController` | 持有 MCP SDK `Server`；`syncTools` 幂等增删工具；会话数/调用日志 | ChannelRouter、SettingsRepository、NotificationProvider |
| `McpHttpServer` | Ktor Netty 双引擎（本机 plain / 局域网 TLS）；Bearer 拦截、429、SSE 计数、CORS | McpToolController、SettingsRepository、TlsCertManager |
| `TlsCertManager` | 自签 PKCS12 证书管理、Conscrypt 注入、指纹 | — |
| `WatchDog` | 读节拍器 metrics 判失速，连续 3 轮且开关开启时拉起 server | UiTicker |
| `UiTicker` | 全局 100Hz 节拍器：订阅者调度、超时取消、日志策略、metrics | — |
| `AppLogger` | 内存环形日志 + `files/logs/latest.log` 追加落盘（旋转） | — |
| `LogServerService` | `:log` 独立进程，8081 提供 `/logs`（tail）与 `/logs/stream`（SSE）；配置一律 intent extra 下发 | AppLogger |

---

## 3. 核心链路

### 3.1 服务启动

```mermaid
sequenceDiagram
    participant UI as MainScreen（Compose）
    participant App as AndroidMcpApp
    participant Svc as McpServerService（FGS）
    participant Http as McpHttpServer
    participant Tools as McpToolController
    participant Ktor as Ktor Netty 引擎

    App->>App: onCreate：非 :log 进程才初始化
    App->>App: AppLogger.init + UiTicker.start + AppContainer 构建
    App->>App: TlsCertManager.ensureConscryptProvider()（provider 位 1）
    App->>App: ensureToken()（无则 SecureRandom 生成）
    App->>App: 等双通道就绪（≤30s）→ 基准为空则自动基准
    UI->>Svc: serverEnabled && !running → McpServerLauncher.start（startForegroundService）
    Svc->>Svc: onCreate：通知渠道 + startForeground（connectedDevice 类型，START_STICKY）
    Svc->>Svc: onStartCommand：serverEnabled 快照为开则 server.start()，否则 stopSelf
    Svc->>Http: start()
    Http->>Http: 读配置快照（调试绑定/host/port/TLS/token/免 token 标志）
    Http->>Tools: syncTools()（按矩阵注册工具）
    Http->>Ktor: 按引擎矩阵逐个 start(wait=false)
    Http->>Http: 启动 token 收集器（accessToken → @Volatile 热更新）
```

**引擎矩阵**（`McpHttpServer.start`，本机与局域网互斥分支）：

| 绑定模式 | TLS 开关 | 引擎组合 |
|---|---|---|
| 本机（127.0.0.1） | — | 仅 plain loopback |
| 局域网（`::` 双栈） | 关 | 单 plain 引擎 |
| 局域网 | 开 | plain loopback + TLS 双引擎（tlsPort == port 时跳过 plain；TLS 材料缺失回退 plain loopback） |

**配置收集器**（服务内，`drop(1)` 防首启冗余重启、`distinctUntilChanged` 防无关 key 重放）：

- host/port/TLS → server 停止再启动（会话丢失是已知行为）
- 功能矩阵 → `syncTools()`（不重启）
- token → 热推送给 `:log` 日志服务（主 server 不重启）
- 调试配置（模式/免 token/绑定）→ MCP server 与日志服务**均重启**

`onDestroy` 用独立 scope 停 server（先 `scope.cancel()` 再 launch，避免丢停止动作）。

### 3.2 请求接收

所有 MCP 流量走 `POST/GET/DELETE /mcp`（Streamable HTTP）。请求进入 Ktor Netty 管道后依次经过：

1. **认证拦截**（Setup 阶段）：path == `/mcp` 且非 OPTIONS 且 `!noTokenAllowed` 时校验
   `AccessAuth.authorized`——Authorization 头 `Bearer <token>` 优先；query 参数 `token` 仅 TLS
   引擎放行（`allowQueryToken = isTls`）。未认证 → 401 `{"error":"unauthorized"}`（已提交响应，
   后续拦截器经 `call.isHandled` 判定跳过处理器）。
2. **会话上限拦截**：新会话（POST 且无 `Mcp-Session-Id` 头）且 `server.sessions.size >= maxSessions`
   → 429 `{"error":"session limit reached"}`（非 JSON-RPC 响应，既定取舍）；既有会话与 DELETE 不受影响。
3. **SSE 连接计数**：GET /mcp 建流时 `sseConnections++`，`finally` 递减；
   `HttpRequestLifecycle.cancelCallOnClose = true` 保证客户端断连时 SDK handler 因取消传播而返回
   （否则 proceed() 永不返回、计数只增不减）。
4. **CORS**：anyHost + 允许 Mcp-Session-Id / Mcp-Protocol-Version / Authorization 头。
5. **mcpStreamableHttp**：官方 SDK 传输层。DNS rebinding 保护仅本机 plain 引擎启用。
   响应双格式：GET 会话为 SSE 流，POST 请求-响应为纯 JSON。

### 3.3 工具调用

```mermaid
sequenceDiagram
    participant C as MCP 客户端
    participant S as SDK Server（McpToolController）
    participant T as ToolDefinition.execute
    participant R as ChannelRouter
    participant A as a11y 实现
    participant Z as shizuku 实现

    C->>S: tools/call（name + arguments）
    S->>S: addTool lambda → handle(def, args)
    S->>T: def.execute(router, args)（工具层解析参数、组 JSON）
    T->>R: router.tap(...) 等操作入口
    R->>R: enabledChannels 为空 → FeatureDisabledException
    R->>R: 顺序 = forced ∈ enabled ? [forced] : forced+enabled : 基准首选 + 其余
    R->>A: 首选通道执行
    alt 失败 / isSuccess 谓词拒绝
        R->>Z: fallback 下一通道
    end
    R-->>T: 结果（Snapshot/ByteArray/Unit/…）
    T-->>S: CallToolResult（TextContent JSON / ImageContent base64 PNG）
    S-->>C: JSON-RPC 响应（SSE 或 JSON 双格式）
```

要点：

- **路由顺序**：`forced` 通道 ∈ 启用集时**严格**（失败即抛）；∉ 启用集时先试 forced 再 fallback。
  无 forced 时取基准最快且 ∈ 启用的通道为首选，其余按序兜底。
- **isSuccess 谓词**：`pressKey` 走谓词（a11y 实现返回 `false` 表示不支持该键 → fallback），
  其余操作异常即 fallback；全通道失败抛 `ChannelFailureException`。
- **纯 app 能力工具**（剪贴板等，`operation = null`）不经过矩阵恒注册；Shizuku 专属操作
  （文件/网络/捏合等）走 `shizukuOnly`：仅校验矩阵是否启用 SHIZUKU，无 fallback 通道。
- **错误应答**：`handle` 捕获异常 → `CallToolResult(isError = true)`，文本为 `{"error": "..."}`；
  `CancellationException` 一律 rethrow。错误文案含路由包装前缀（如
  `所有通道均失败: TYPE_TEXT (…)`，docs/tools 原样抄录约定）。
- **结构化应答**：文本类以 JSON 文本（`ToolArgs.toJsonText`）返回；截图类为
  `ImageContent(base64, image/png)`，标注截图经 `ScreenshotProcessor` 在 PNG 上绘制编号边框；
  `take_snapshot` 支持 `focusedOnly`/`depthLimit` 过滤（输出层纯函数 `SnapshotFilter`）。
- **序列化约定**：快照类 JSON 省略 null 字段与空数组（`"children":[]` 不出现），
  docs/tools 37 份文档全部经 mcp.py 实测复核（33 ✅/4 ⚠️ 已修缮），
  「返回」节摘录与实现逐字段一致。

### 3.4 会话

- `initialize` 经 mcpStreamableHttp 建立会话；`ServerOptions` 声明 `tools.listChanged`。
- 会话无 TTL；server（引擎/进程）重启或 WatchDog 拉起后，旧会话全部失效，
  客户端收到 "Session not found" 后须自动重建 initialize（token 热更新不重启 server，会话保留）。
- 会话上限 1-32（默认 8），设置 Tab → 可观测性子页可调；会话数与 SSE 连接数由节拍器
  2s 周期采样暴露给 UI。

---

## 4. 线程模型

| 执行环境 | 职责 |
|---|---|
| 主线程 | Compose UI；`onAccessibilityEvent` 回调（**仅 O(1) 记账**）；`dispatchGesture` 等 a11y 服务调用 |
| `Dispatchers.IO` | Ktor server 启停、shell 命令、文件操作、截图 PNG 压缩、进程内下载、`uiautomator dump` |
| `Dispatchers.Default` | MCP 工具协程（McpToolController scope）、节拍器循环、WatchDog |
| `buildExecutor`（单线程） | 后台建树（20-38ms/次），主线程只调度 |
| `screenshotExecutor`（单线程） | `takeScreenshot` 系统回调 |
| `app-log-io`（单线程 rewriter） | latest.log 追加/flush/旋转 |
| Ktor Netty event loop | HTTP 解析与响应 |

线程安全：`ElementRegistry`（StateFlow）、`McpAccessibilityService.current`（StateFlow）、
NLS `instance`（@Volatile）、token/免 token 标志（@Volatile）、持久 shell（`shellLock` 串行）、
SSE 计数（AtomicInteger）、AppLogger 环形缓冲（synchronized）。

---

## 5. 子系统

### 5.1 a11y 通道

**建树链路**（根治滚动自卡的三级设计）：

```
onAccessibilityEvent（主线程）
  ├─ 拷贝事件字段（type/pkg/class）+ registry.touch()   ← O(1) 记账，事件对象回调后即不可用
  └─ EventGate.significant(type) && EventGate.shouldBuild(pkg, self)
       └─ TYPE_WINDOW_STATE_CHANGED / TYPE_WINDOWS_CHANGED 且非本包
            └─ BuildDebouncer.schedule → buildExecutor 200ms 后 isDue → publishTree()
```

- `TYPE_WINDOW_CONTENT_CHANGED` 等高频事件**永不建树**（滚动一屏数十次、每次 20-38ms 会累积成
  主线程自卡，参考实现亦明确排除）；本 App 自身事件（切 Tab 等）零建树。滚动期的树新鲜度由
  `AccessibilityController.snapshot()` 的 **400ms 树龄兜底**保证（MCP 快照请求与
  WaitForElement 轮询兜底都会触发按需重建）。
- **预取策略**：根节点经 `getRootInActiveWindow(FLAG_PREFETCH_DESCENDANTS_HYBRID)` 获取
  （一次 binder 带回根+前两层），API 33+ 子节点走 `getChild(index, FLAG_PREFETCH_SIBLINGS)`
  （每父层级一次 IPC）；节点在获取线程显式 recycle。
- **稳定 ID**：`windowId << 32 | path 哈希`（恒 <2^53，JS 安全）；同一路径跨快照稳定。
  动作执行时按 path 下钻实时树查找（`findByStableIdInPath`，与 TreeBuilder path 规则一致），
  不依赖节点对象身份（`getChild` 返回新包装对象）。
- **registry**：`publish`（换树+版本 bump）/`touch`（仅活性记账）/`live`（事件流，供
  wait_for_element 订阅）/`lastPublishAt`（活性判定）。
- **截图**：380ms 节流（Mutex）；`takeScreenshot` 回调 + 5s 超时；`hardwareBuffer` 经
  `Bitmap.wrapHardwareBuffer` 包裹后 copy 为 ARGB_8888 再压缩 PNG（HARDWARE 位图不可直接 compress）。
- **typeText**：`ACTION_SET_TEXT`（支持中文）；未指定 elementId 时用
  `root.findFocus(FOCUS_INPUT)` 找聚焦输入框。
- **pressKey**：仅映射 back、home、recents、notifications 四个全局动作，其余返回 false 触发 fallback。
- **剪贴板**：`ClipboardBridge` 两段式读取——直读失败（Android 10+ 后台无焦点受限）时创建
  1×1 可聚焦 `TYPE_ACCESSIBILITY_OVERLAY` 窗口重试（cliprelay 方案），读毕移除。
- **断连引导**：`onUnbind` 时 `A11yGuidance.shouldGuide(enabledServicesRaw, accessibilityEnabled,
  connected, componentName)` 判定——未连接 && `accessibility_enabled == 1` &&
  `enabled_accessibility_services` 列表仍含本组件（= 非用户主动关闭、疑似被系统杀掉）→
  Device Tab 横幅 + 通知，点击跳 `ACTION_ACCESSIBILITY_SETTINGS`（勿用
  ACCESSIBILITY_DETAILS_SETTINGS——需 signature 权限会崩溃）。

### 5.2 Shizuku 通道

- **binder 生命周期**：`OnBinderReceived/Dead/RequestPermissionResult` 监听驱动两个 StateFlow
  （binderAlive/permissionGranted）；`alive()` 在 daemon 死后会 NPE，一律 `runCatching` 包裹。
- **持久 shell**：全生命周期仅一次 `Shizuku.newProcess("sh")`，复用单个长活进程。
  **勿改回每命令一次 newProcess**：ShizukuRemoteProcess 把每个进程对象放进静态 CACHE，短命进程
  binderDied 不触发，每调用永久泄漏约 1 个 binder proxy + 1 个 death recipient（长跑内存增长根因）。
- **标记协议**（`ShellMarkerProtocol`）：每命令唯一 marker（`__MCP_END_<seq>_<salt hex>`），
  `script()` 包装为 `{ cmd; } 2>&1; echo "marker $?"`，`parse()` 在输出流中定位 marker 提取
  输出与退出码；读取逐字节扫描（ASCII 标记不会误匹配 UTF-8 多字节内容）；
  `shellLock` 串行化；超时（默认 30s）销毁 shell 重建重试一次；stderr 后台排空防管道阻塞；
  命令限单行（多行内容走 base64 管道）。`Process.waitFor(timeout)` 与 Shizuku 远程进程不兼容
  （exitValue 是 binder 调用），读取用 `CompletableFuture.supplyAsync { read }.get(timeout)`。
- **uiautomator 解析**（`UiautomatorParser`）：手写扫描器解析 `uiautomator dump` 固定格式 XML
  （属性集 text/resource-id/class/content-desc/clickable/focused/selected/enabled/bounds；
  attrRegex 带 `(?:^|\s)` 边界——防 long-clickable 误匹配 clickable；path 规则与 TreeBuilder
  一致 → 生成同一稳定 ID）。用扫描器而非 XmlPullParser 是为了 JVM 单测可用。
- **能力面**：`input tap/swipe/text/keyevent`（text 仅 ASCII，单引号包裹 + `'\''` 转义）、
  `screencap`（base64 回传）、`uiautomator dump`（约 2s，**会短暂顶掉 a11y 服务**）、
  `monkey -p`（启动）、`am force-stop`、`cmd statusbar expand-notifications/expand-settings`
  （A14 无 expand-quicksettings，实测驱动）、`pm list packages`、`find/ls/head`、`dumpsys netstats`、
  `/proc/net/tcp{,6}`。
- **文件白名单**：`PathGuard` 三前缀（`/sdcard/`、`/storage/emulated/0/`、`/data/local/tmp/`，
  不含 app 私有目录——shell uid 不可写），规范化折叠 `..`/`.` 后仍须落在白名单；
  `assertSafeShellToken` 拒绝元字符（引号/反引号/$/管道/换行等）；写入/下载内容经 base64 管道落盘。
- **进程内下载**：`HttpURLConnection`（20MB/30s/≤5 次重定向、禁止 https→http 降级），
  因 AOSP 设备无 wget/curl（实测驱动）。

### 5.3 通知子系统

- **主通道（NLS）**：`McpNotificationListenerService` 连接时 `markListener(true)` 并用
  `activeNotifications` 回填连接前已存在的通知；posted/removed 维护 `ConcurrentHashMap<key, SBN>`；
  过滤本 App 通知与 A14 ranker 伪记录（key 6 段且第 6 段为 `ranker_group`）。
  open/action/reply 的 PendingIntent 发送带 Android 14+ BAL 显式放行（
  `MODE_BACKGROUND_ACTIVITY_START_ALLOWED`）；dismiss/snooze 委托 NLS 实例方法。
- **副通道（shizuku）**：`cmd notification list` 输出解析后与主通道**按 key 对齐合并去重**
  （稳定 ID = SHA-256(key) 前 6 位 hex）；Android 15 敏感通知对非受信 listener 遮蔽时副通道仍可读全文；
  副通道无 dismiss 能力（`cmd notification` 无 dismiss 子命令），操作类工具仅 NLS 已授权时可用。
- **注册条件**：NOTIFICATIONS 工具要求「NLS 已授权 或 矩阵启用 shizuku 副通道」；
  `listenerGranted` 变化即重新 `syncTools`。**脱敏铁律**：通知内容（title/text/bigText/app 名/
  回复文本）不写入 AppLogger 与 latest.log，仅记条数与通道健康，内容只出现在已鉴权的 MCP 响应中。

### 5.4 功能矩阵与基准

- **Operation 元数据**：17 个 Operation，`supportedChannels` 声明可实现通道（SNAPSHOT/TAP/SWIPE/
  LONG_PRESS/DOUBLE_TAP/TYPE_TEXT/PRESS_KEY/SCREENSHOT/OPEN_APP/GLOBAL_ACTION 双通道；
  LIST_APPS/DISMISS_KEYBOARD/CLOSE_APP/FILE/PINCH/NET_CONNECTIONS 仅 SHIZUKU；
  NOTIFICATIONS 特殊）。矩阵与基准均以 JSON codec 落盘（字符串 key）。
- **工具注册过滤**：`operation == null`（纯 app 能力）恒注册；NOTIFICATIONS 按上节条件；
  其余要求 `hasAnyChannel(operation)`。`syncTools` 幂等：内部 `registeredNames` 集合跟踪，
  差集 `removeTool`、新集 `addTool`（SDK 0.15.0 动态工具 API），服务内矩阵收集器触发调用。
  per-tool 文档（docs/tools）基线节含「操作矩阵」；6 份通知文档以「注册条件」节描述
  NOTIFICATIONS 特殊注册逻辑（NLS 授权 || 矩阵启用副通道），与该分支对应。
- **自动基准**：只测只读操作（SNAPSHOT/SCREENSHOT），串行执行且 SCREENSHOT 先行
  （uiautomator 会短暂顶掉 a11y 服务，并行会撞上 unbound 窗口）；每操作×通道 N=5 取
  `SystemClock.elapsedRealtime` 中位数，结果持久化。App 冷启动且双通道就绪 30s 内、
  基准为空时自动跑一次；全量基准（含副作用操作）保留 API 无 UI 入口。
- **路由语义**：基准首选通道必须 ∈ 启用矩阵（禁用通道不可被路由）；forced ∈ enabled 时严格
  （失败即抛）、∉ 时先试后 fallback。

### 5.5 节拍器与 WatchDog

- **TickerEngine**（纯逻辑，JVM 可测）：10ms tick（100Hz）；订阅簿 ConcurrentHashMap；
  到期判定 `tick - lastRunTick >= intervalTicks`；上一轮未跑完则本轮跳过（skippedRuns 记账）；
  missedRuns 记两次实际执行间的静态缺口；重复 id 注册 fail-fast（DisposableEffect 未注销的
  重复注册 bug 直接暴露）。metrics 暴露 lastCostMs/lastRunTick/超时次数等。
- **UiTicker**：全局单例，`start()` 幂等、进程生命周期不停止；到期订阅者各自子协程并发执行，
  单订阅者 1s 预算超时取消（withTimeoutOrNull）；成功/跳过日志按策略（OFF/EVERY/FIRST_ONLY，
  默认 OFF），失败告警 5s 冷却；单次耗时 >100ms 记失速。
- **订阅者**：watchdog（1000 ticks=10s）、日志页自动刷新（间隔可配）、Device Tab 状态刷新（2s）、
  MCP 会话数/SSE 连接数采样（2s）。页面不可见即注销（DisposableEffect）。
- **WatchDog**：作为订阅者周期评估全部订阅者 metrics；**评估输入必须经 `liveMetrics` 过滤**——
  排除自身（metrics 异步合并恒落后一轮，含自身每轮必误判）与已注销订阅者的僵尸指标
  （UiTicker 合并保留供调试页展示）。`lastRunTick` 落后 >500 ticks（5s）判失速；连续 3 轮失速且
  `watchdog_restart` 开关开启（默认关）→ `httpServer.stop() + start()`；失败只记日志。
  调试页展示失速状态与计数。

### 5.6 日志

- **AppLogger**：内存环形缓冲 2000 条（`StateFlow<List<Entry>>`，seq 单调递增供 LazyColumn 键）；
  `files/logs/latest.log` **追加模式**（跨重启持久）；5000 行旋转保留尾 2500（重写期间新行进
  pendingLines）；50 行或 2s flush；IO 全部在单线程 rewriter。
- **日志服务（`:log` 独立进程，端口 8081）**：`GET /logs?tail=N`（1-5000，默认 100）、
  `GET /logs/stream` SSE（先发尾 100 行，再 500ms 轮询文件增量；文件截短自动回绕）。
- **配置下发铁律**：`:log` 进程的 DataStore 是多进程实例、非实时——配置（token/调试快照）一律由
  主进程读实时值经 intent extra 下发；服务已启动且无 extra 时**绝不重读 DataStore**
  （陈旧快照会重放危险调试配置，曾实测复现），仅首次启动兜底读一次。

### 5.7 TLS

- **证书材料**：RSA-2048 软件密钥 + bcpkix 自签证书（CN=AndroidMCP，SAN 含 127.0.0.1/::1/
  localhost，有效期 10 年，SHA256withRSA 走 JCA 默认 provider，勿全局注册 BC），PKCS12 存
  `filesDir/tls/server.p12`，口令为随机 32-hex 文件 `p12.key`（勿固定口令常量）。幂等：已存在则加载。
- **Conscrypt 铁律**：必须打包 `org.conscrypt` 并 `insertProviderAt(..., 1)` 幂等注入——
  平台 Conscrypt（com.android.org.conscrypt）在 Netty 管道内握手必败（`I/O error during system
  call, Success`）且 `getApplicationProtocol()` 返回 null 触发 KTOR-5065 ALPN 断言。
- **引擎构造**：`embeddedServer(Netty)` 自带默认 HTTP 连接器，必须
  `engineConfig.connectors.clear()` 再 `sslConnector(...)`（否则同端口双监听冲突）；
  `enabledProtocols = [TLSv1.3, TLSv1.2]`；握手可观测性走 channelPipelineConfig 补 10s 超时与成败日志。
- **指纹 TOFU**：证书 SHA-256 冒号大写为信任锚，Server Tab 展示 + 二维码 `?fp=` 参数传递；
  卸载重装会变（重新信任即可）。query token 仅 TLS 引擎放行；Authorization 头两引擎均有效。

### 5.8 UI

- 5 Tab 结构（`MainScreen`）：MCP / 设备 / 功能 / 日志 / 设置（设置最右）。子页显示时隐藏
  顶层 AppBar（防双 AppBar）。
- **MCP Tab（ServerScreen）**：服务开关；监听地址多档位展示（仅本机 `http://127.0.0.1:PORT/mcp`；
  局域网/公共网络双栈 `http://HOST:PORT` + 绑定标签；TLS 双引擎时另示本机明文）；安全信息卡
  （证书指纹、访问令牌——点击展开 disclosure、支持重新生成令牌）；扫码接入（二维码含 token 传参）。
- **设备 Tab（DeviceScreen）**：设备信息（制造商/型号/Android 版本/屏幕）；通道健康
  （a11y 断连横幅 + 深链跳系统无障碍设置；Shizuku 存活/授权状态 + 「请求 Shizuku 授权」按钮）；
  当前应用；通道延迟基准卡（自动基准只测只读操作、串行 SystemClock 中位数 + 手动基准）。
- **功能 Tab**：功能矩阵独立页（17 Operation 行、无实现通道 Checkbox 置灰常驻、
  NOTIFICATIONS 特殊行（a11y 列 = NLS 授权状态指示，点击跳系统通知使用权设置）、
  未连接通道勾选时 Snackbar「去开启」转跳设备页）。
- **日志 Tab（LogsScreen）**：日志服务开关；端点展示 `http://127.0.0.1:8081/logs?tail=100` +
  curl 示例；显示设置（行数 SegmentedButtons 4 档 + 自定义输入、自动刷新由 UiTicker 驱动 +
  AppBar 刷新按钮）。
- **设置 Tab**：外观（动态取色/过渡动画）、调试（调试模式/免 token 开关/监听地址档位/TLS 开关/
  节拍器调试子页入口）、可观测性子页入口（会话数/SSE 连接数/会话上限 1-32）、关于子页入口。
- 启动引导：onboarding 未完成走引导页，否则 MainScreen；`LaunchedEffect` 检测
  「serverEnabled 为开且 server 未运行」（force-stop/划掉杀后重开）自动拉起。
- **a11y 建树铁律**：列表类 Compose UI 必须 `semantics(mergeDescendants = true)`——逐节点语义
  查询会与滚动形成「查询→失效→重布局」反馈循环（perfetto 实测单帧 47 次全量重布局/977 item 重组、
  最坏帧 335ms；合并后 4 次/142 item、49ms）。

---

## 6. 数据与状态

### DataStore（`android_mcp`）配置项

| 分类 | 键（默认值） |
|---|---|
| 连接 | `access_token`（空，首启 SecureRandom 32-hex）、`bind_host`（127.0.0.1）、`server_port`（8080）、`server_enabled`（false） |
| TLS | `lan_tls`（true）、`tls_port`（8443） |
| 矩阵/基准 | `feature_matrix`（JSON codec，默认全支持通道）、`benchmark_results`（JSON codec） |
| 调试 | `debug_mode`（false）、`debug_no_token_mcp`（false）、`debug_no_token_logs`（false）、`debug_bind`（127.0.0.1）、`debug_bind_label`（0=仅本地/1=局域网/2=公共网络，与 bind 值分离记录——"局域网/公共网络"同为 `::` 绑定） |
| 日志服务 | `log_server_enabled`（false） |
| 节拍器 | `ticker_logs_interval_ms`（5000）、`ticker_device_interval_ms`（2000）、`ticker_logs/device_success/skip_log`（off） |
| 会话 | `max_sessions`（8，1-32 钳制） |
| WatchDog | `watchdog_restart`（false） |
| UI | `onboarding_complete`（false）、`use_dynamic_color`（true）、`ui_animations`（false） |

**铁律**：DataStore 任何 key 写入都会重发整个 Preferences——派生流必须 `distinctUntilChanged`
（缺失会导致「改无关配置也重启 server/重注册工具」）。

### 内存状态

| 状态 | 位置 |
|---|---|
| 最新 UI 树 + 版本 + lastPublishAt | ElementRegistry（StateFlow，主进程内存，不落盘） |
| 当前 token / 免 token 快照 | McpHttpServer（@Volatile，token 热更新、免 token 重启生效） |
| 会话集合 / SSE 连接数 | MCP SDK Server + McpHttpServer（AtomicInteger） |
| 活动通知 SBN 表 | NotificationProvider（ConcurrentHashMap，NLS 授权即清） |
| 节拍器订阅簿与 metrics | TickerEngine（ConcurrentHashMap） |
| 持久 shell 进程 / 命令序号 | ShizukuManager |

---

## 7. 安全模型

- **token**：`SecureRandom` 生成 32-hex（软件随机，非 UUID）；首启自动生成持久化；
  变更热更新不重启（会话保留）。认证校验为字符串比较（Bearer 头，query token 仅 TLS 引擎放行）。
- **调试模式**：默认关闭、默认仅本机绑定；免 token 生效条件 = 调试模式开启 **且** 对应端点勾选；
  变更走 server 重启。UI 对「局域网/公共网络」红字警告无凭据暴露风险。
- **会话上限**：新会话超限 429；既有会话与 DELETE 不受影响。
- **路径与注入防御**：文件工具三前缀白名单 + `..`/`.` 折叠 + shell 元字符拒绝；
  shell 参数一律单引号包裹 + `'\''` 转义（typeText 曾有注入漏洞）；包名 regex 校验；
  内容 ≤64KB；写入内容 base64 管道落盘。
- **通知脱敏**：内容仅出现在已鉴权的 MCP 响应，日志与落盘文件不含通知内容。
- **下载防御**：仅 http(s)；20MB/30s 上限；禁止 https→http 重定向降级。
- **清单**：`allowBackup=false`；FGS 使用 connectedDevice 类型；`CHANGE_NETWORK_STATE` 为
  targetSdk 35 lint 硬性要求的 FGS 限定权限。
- **TLS**：默认开启（局域网绑定），可关退回明文（UI 警告）；指纹 TOFU 信任。

### 权限模型

| 权限 | 类型 | 用途 |
|---|---|---|
| INTERNET / ACCESS_NETWORK_STATE / CHANGE_NETWORK_STATE | Normal | HTTP server / 网络状态 / FGS 限定 |
| FOREGROUND_SERVICE(+CONNECTED_DEVICE) | Normal | MCP 前台服务 |
| POST_NOTIFICATIONS | Runtime（13+） | 前台服务通知 / a11y 断连通知 |
| AccessibilityService | 特殊 | UI 快照/手势/截图/剪贴板（实时通道） |
| Shizuku（binder 授权） | 特殊 | shell 特权通道 |
| 通知使用权（NLS） | 特殊 | 通知主通道（读/操作） |
| 使用情况访问（可选） | 特殊 | `get_network_usage` 走 NetworkStatsManager，否则 dumpsys |

---

## 8. 已知限制

- **shizuku uiautomator 会短暂顶掉 a11y 服务**（`uiautomator dump` 同样）；基准测试串行化
  （SCREENSHOT 先行）规避并发撞车，正常路由中 a11y 恢复后快照兜底重建。
- **shizuku typeText 仅 ASCII**（中文走 a11y 通道）；a11y pressKey 仅 4 个全局键（其余 fallback shizuku）。
- **A14 shell 能力实测缺口**：无 `cmd statusbar expand-quicksettings`（走 expand-settings）；
  `dumpsys netstats --uid` 无 per-uid 数据（`get_network_usage` 未授权时返回 `granted=false` +
  引导文案，恒可用不抛错）；无 toybox wget（下载走进程内实现）。
- **会话无 TTL**：旧会话靠上限（1-32 默认 8）约束；server 重启/调试配置变更/进程被杀恢复后
  会话全部失效（"Session not found"，客户端自动重建）。
- **剪贴板读取**：Android 10+ 后台直读受限，依赖 overlay 窗口重试；极端受限环境仍可能读不到
  （返回 `denied-or-empty`）。
- **通知副通道**：`cmd notification` 无 dismiss 子命令——open/dismiss/snooze/action/reply 仅
  NLS 已授权时可用；Android 15 敏感通知对非受信 listener 遮蔽全文（副通道可读）。
- **通知使用权引导**：Android 13+ 侧载应用首次授予可能被受限设置拦截（App 信息 → 允许受限设置）。
- **截图节流**：a11y 截图 380ms 最小间隔（Mutex 排队等待）；系统截图服务繁忙时可能失败（5s 超时）。
- **多窗口**：快照仅覆盖 `rootInActiveWindow`（活动窗口，windowId 恒 0）——非多窗口枚举设计。
- **内存长跑验证**：binder 泄漏根因（持久 shell）已修复；24h 空闲漂移复测确认 PSS 零增长后
  关闭内存案（截图位图/日志重组/a11y 树重建均为瞬时垃圾，GC 可回收）。
- **自证依赖**：`AndroidMcpApp.instance` 为 companion 单例（ActivityThread.currentApplication()
  是 @hide 不可用），非 Context 环境（工具定义/设备状态构建）经此取 container。
