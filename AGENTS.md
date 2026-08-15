# AGENTS.md — Android MCP（手机本地 MCP server）

> 本文件是项目级记忆（随仓库同步，内容必须中性）。本机专属信息（环境路径、代理、
> 设备 token、本地进度）请见本地文件 `.agents/AGENTS.md`（已被 gitignore，不入库）。

## 项目概览

**Android MCP**：跑在 Android 手机本地的 MCP server App，让 AI agent 实时操控手机：

- **实时性优先**：AccessibilityService 通道快照 30-40ms（Shizuku uiautomator 需 ~2s）
- **双通道互备**：AccessibilityService（实时）+ Shizuku（shell 特权），互为 fallback
- **本地执行**：MCP server 内嵌在 APK（Ktor CIO + 官方 MCP Kotlin SDK），无需电脑
- **远程插件**：标准 MCP Streamable HTTP（`/mcp`）+ Bearer token，任何 MCP 客户端可接入

关键文档：设计 `docs/superpowers/specs/`、实现计划 `docs/superpowers/plans/`、面向用户介绍 `README.md`。

## 架构速览

```
AndroidMcpApp (container 持有全部实例, companion `instance`)
└─ AppContainer（ServiceLocator）
   ├─ settings: SettingsRepository（DataStore: token/host/port/矩阵/基准）
   ├─ registry: ElementRegistry（实时 UI 树注册表，稳定 ID = windowId<<32 | path哈希）
   ├─ a11yController: AccessibilityController（gesture/ACTION_SET_TEXT/global action/takeScreenshot）
   ├─ shizuku: ShizukuManager（binder+权限+runShell）；shizukuController: ShizukuController（uiautomator/input/screencap/pm）
   ├─ router: ChannelRouter（execute(): enabled∩benchmark 选通道 → 失败 fallback）
   ├─ benchmark: BenchmarkRunner（并行压测，SystemClock 中位数）
   ├─ toolController: McpToolController（Server + 动态 addTool/removeTool，内部 registeredNames 跟踪）
   └─ httpServer: McpHttpServer（Ktor CIO + Bearer 拦截 + CORS + mcpStreamableHttp）
```

关键链路：MCP tools/call → McpToolController.handle → ToolDefinition.execute → ChannelRouter（双通道）→ DeviceController 实现。`McpServerService` 前台服务（connectedDevice 类型）管理生命周期：配置变化自动重启 server、矩阵变化 syncTools。

## 测试准则

- **JVM 单测只测纯逻辑**（codec/parser/router/registry/auth），集中在 `app/src/test/`；Android 框架类（a11y/shizuku/Ktor 服务）**不引入 Robolectric**，一律靠模拟器/真机验证
- 测试命令：`./gradlew :app:testDebugUnitTest`（单测）与 `./gradlew :app:assembleDebug`（构建）
- Kotlin 的 `assert()` 在 JVM 默认禁用（静默空操作）——测试断言必须用 JUnit（`assertEquals/assertNotEquals/assertThrows/assertTrue`）
- 新增纯逻辑模块应配套 JVM 单测；设备交互行为改动需在模拟器上回归（流程见 `.agents/AGENTS.md`）
- 修改 `libs.versions.toml` 或构建配置后必须全量 `clean` 再构建

## 版本锁定原因（勿随意升级）

| 依赖 | 版本 | 原因 |
|---|---|---|
| kotlin | 2.4.0 | Ktor 3.5.2 传递依赖将 stdlib 解析到 2.4.0，编译器不得低于 stdlib |
| shizuku | 13.1.0 | `Shizuku.newProcess` 自 13.1.2 起被移除；13.1.5 仅剩 AIDL 私有绕过（不可取）。**API 库可长期锁定**：daemon（服务端）可用任意 13.x 版本含 thedjchi fork，协议兼容 |
| mcpSdk | 0.15.0 | `mcpStreamableHttp`/`Server.addTool`/`removeTool` 均为该版本 API |
| gradle wrapper | 8.10.2 | 与 AGP 8.7.3 配套 |
| 其他 | — | Compose BOM 2024.12.01、Ktor 3.5.2、AGP 8.7.3 |

## 代码注意事项（技术约定，写代码前必读）

1. **CancellationException 必须 rethrow**：仓库约定在所有 `catch (e: Exception)` 前加 `catch (e: CancellationException) { throw e }`（ChannelRouter/BenchmarkRunner/McpToolController/WaitForElement 已落实）
2. **Ktor 3.5.2 无 `ApplicationCall.finish()`/`isHandled` setter**：`call.isHandled` 是 `get() = response.isCommitted` 的只读扩展；401 拦截靠 `respond()` 提交响应 + RoutingNode 的 `if (call.isHandled) return@intercept` 跳过处理器（已有实验验证：未认证调用无副作用）。不要"顺手"加 finish()
3. **Shizuku 进程等待**：`Process.waitFor(timeout, unit)` 与 Shizuku 远程进程不兼容（exitValue 是 binder 调用，抛 IllegalArgumentException）；用 `CompletableFuture.supplyAsync { waitFor() }.get(timeoutMs)`。同理 `runBlocking { withTimeoutOrNull { waitFor() } }` 超时不生效（同线程阻塞）
4. **截图位图**：a11y `ScreenshotResult.bitmap` 在 compileSdk 35 已移除，用 `Bitmap.wrapHardwareBuffer(hardwareBuffer)`；HARDWARE 位图不能直接 compress，须 `copy(ARGB_8888, false)`；`BitmapFactory.decodeByteArray` 结果不可变，`Canvas(bitmap)` 前需 copy 可变副本；位图处理放 `Dispatchers.IO`，主线程只注册 takeScreenshot 回调
5. **快照 ID 稳定规则**：`ElementRegistry.nodeId(windowId, path)`（高 32 位 windowId / 低 32 位 path 哈希，恒 <2^53，JS 安全）。a11y 通道用自上而下 path 下钻（`findByStableIdInPath`）与 TreeBuilder 一致；**不要用 `===` 比较 AccessibilityNodeInfo**（getChild 返回新包装对象）。uiautomator 解析 attrRegex 必须带 `(?:^|\s)` 边界（否则 long-clickable 误匹配 clickable）
6. **安全约定**：token 用 SecureRandom；shell 命令参数一律单引号包裹 + `'\''` 转义（typeText 曾有注入漏洞）；FGS 需要 `CHANGE_NETWORK_STATE` 限定权限（targetSdk 35 lint 硬性要求）；`allowBackup=false`
7. **功能矩阵语义**：基准首选通道必须 ∩ 启用矩阵（禁用通道不可被路由）；`pressKey` 走 isSuccess 谓词（a11y 返回 false = 失败 → fallback）；forced 通道 ∈ enabled 时严格（失败即抛），∉ 时先试后 fallback
8. **前台服务**：onDestroy 用独立 scope 停 server（先 cancel 再 launch 会丢失停止）；配置收集器加 `.drop(1)` 防首启冗余重启；`collectorsStarted` 防 START_STICKY 重复收集器
9. **Manifest 类名一致性**：`McpServerService` 必须是 Service 子类（launcher object 叫 `McpServerLauncher`）；`AndroidMcpApp.instance` companion 供非 Context 环境（ToolDefinitions/DeviceStateBuilder）访问 container（`ActivityThread.currentApplication()` 是 @hide 不可用）
10. **Compose 约定**：BOM 2024.12.01 无 `collectAsState()` 无参重载（plain Flow 必须 `collectAsState(initial = ...)`）；material-icons-extended 需显式依赖；LazyColumn 键必须唯一（AppLogger.Entry.seq）
11. **MCP 客户端行为**（对任何客户端生效）：会话无 TTL；server（engine/进程）重启后旧会话全部失效报 "Session not found"；token 变更已不重启 server（热更新）；客户端须在收到 "Session not found" 后自动重建 initialize；通知类（notifications/initialized）无响应体属正常；响应可能是 SSE 或纯 JSON 双格式
12. **Shizuku 命令执行走持久 shell**：`ShizukuManager` 复用单个长活 `sh` 进程（ShellMarkerProtocol 标记协议 + shellLock 串行化，超时/daemon 重启自动重建）。**勿改回每命令一次 `Shizuku.newProcess`**：ShizukuRemoteProcess 把每个进程对象放进静态 CACHE，短命进程 binderDied 不触发，每调用永久泄漏 ~1 个 binder proxy + 1 个 death recipient（长跑内存增长的根因，已实测验证）；`alive()` 在 daemon 死后会 NPE（remote 被置 null），须 runCatching 包裹

## 可参考 Repo

| 项目 | 要点 |
|---|---|
| `mobile-next/mobile-mcp` | 最成熟的 mobile MCP（iOS+Android，ADB 架构，accessibility-first） |
| `CursorTouch/Android-MCP` | Python+ADB，快照压缩参考（只提可点击元素） |
| `danielealbano/android-remote-control-mcp` | 跑在手机上的 MCP（Ktor+Netty，57 工具，token 优化思路）——同类最强参考 |
| `thedjchi/Shizuku`（fork） | 官方 Shizuku 的增强 fork（Android 17/联发科/Android TV 修复）；daemon 侧可直接替换使用（API 协议兼容），API 库勿迁（newProcess 已移除，无 Maven 制品，工具链 AGP 9 连锁） |
| `AlexGladkov/claude-in-mobile` | "Like Claude in Chrome but for mobile" |
| `niki914/agentic-nexus` | 手机原生 agent（Accessibility/Root/Shizuku） |
| `JuanCF/scrcpy-mcp`、`mikepenz/adbfriend` | ADB/scrcpy 视觉方案 |
| `modelcontextprotocol/kotlin-sdk` | 官方 MCP Kotlin SDK（本项目协议栈基础） |

## 已知限制与下一步（v1.1 候选）

- **安全（最高优先）**：局域网 HTTP 无 TLS（token 可被嗅探）→ 自签 HTTPS 或隧道；绑定地址编辑 UI 与二维码 token 传参待实现
- **可观测性**：Server Tab 补 SDK 会话数/连接数（会话无 TTL 但无可见性），可顺手加会话上限配置
- **体验**：日志页滑动卡顿已修复（根因：a11y 开启时 Compose LazyColumn 语义树逐节点查询与滚动形成"失效→重布局"反馈循环，perfetto 实测单帧 47 次全量重布局/977 item 重组；`semantics(mergeDescendants=true)` 合并节点后降为 4 次/142 item，最坏帧 335ms→49ms。日志页 MCP 操作 360ms 惩罚也已消除）；a11y 截图 <333ms 间隔必失败 code=3（T1 已加 380ms 节流，基本消除）；基准测试副作用（T2 已改为只测只读操作）；wait_for_element 最坏 2×timeout（T3 已修复）；Device Tab 通道状态滞后（已随全局节拍器 2s 主动刷新解决）；剩 shizuku uiautomator 会短暂顶掉 a11y 服务（系统固有）
- **并发**：shizuku 命令串行化已随持久 shell 天然解决（shellLock）；剩 UiAutomation 单例提示；shizuku uiautomator 会短暂顶掉 a11y 服务（系统固有）
- **健壮性**：进程被杀自动恢复、token 变更热更新（不重启 server）、a11y 断连引导（通知 + Device Tab 横幅深链）、全局 100Hz 节拍器（UiTicker：订阅者超时取消/跳过记账/日志策略，WatchDog 观测点预留）均已实现；剩 MCP 会话随 server 重启失效（host/port 变更、进程重启；客户端需自动重建）
- **功能**：调试模式已实现（免 token 端点选择 + 监听地址选择，默认关闭且仅本机绑定）；剩网络请求监控（需 root/VpnService）、get_device_state 补 battery/network/orientation、快照 focusedOnly/depthLimit
- **长线验证**：24h 空闲漂移复测一次，确认 binder 计数与 PSS 零增长后关闭内存案（截图位图/日志重组/a11y 树重建均为瞬时垃圾，实测 GC 可回收；per-call newProcess binder 泄漏已修复）
