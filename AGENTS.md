# AGENTS.md — Android MCP（手机本地 MCP server）

> 本文件是项目级记忆（随仓库同步，内容必须中性）。本机专属信息（环境路径、代理、
> 设备 token、本地进度）请见本地文件 `.agents/AGENTS.md`（已被 gitignore，不入库）。

## 项目概览

**Android MCP**：跑在 Android 手机本地的 MCP server App，让 AI agent 实时操控手机：

- **实时性优先**：AccessibilityService 通道快照 30-40ms（Shizuku uiautomator 需 ~2s）
- **双通道互备**：AccessibilityService（实时）+ Shizuku（shell 特权），互为 fallback
- **本地执行**：MCP server 内嵌在 APK（Ktor Netty + 官方 MCP Kotlin SDK），无需电脑
- **远程插件**：标准 MCP Streamable HTTP（`/mcp`）+ Bearer token，任何 MCP 客户端可接入

关键文档：设计 `docs/superpowers/specs/`、实现计划 `docs/superpowers/plans/`、面向用户介绍 `README.md`（英文，可能滞后）与 `README.zh-CN.md`（**简体中文权威**）、UI/UX 开发规范 `docs/UI-GUIDELINES.md`（设计令牌/页面模板/组件与图标政策，写 UI 前必读）、**文档写作规范 `docs/WRITING-GUIDELINES.md`（ASD-STE100 适配：双语政策/术语对照表/53 条判定，写文档前必读）**。

## 文档写作与双语政策

- 写作规范：`docs/WRITING-GUIDELINES.md`（英文规则 ASD-STE100 Issue 8 适配 + 中文对齐规则 + 术语对照表 + 子代理写作准则）
- **简体中文为权威**：功能/文档变更先落中文（`README.zh-CN.md`、AGENTS、specs、plans、tools 文档），再同步英文
- **README 双语**：`README.md`=英文（顶部滞后横幅 + 中文版链接，模板见写作规范 §2）；`README.zh-CN.md`=中文权威版。英文可滞后但必须标注；过时段落删除优于保留错误信息
- 子代理写作准则（派发文档任务必附）：先读写作规范 → 双语任务先中文后英文 → 术语一律查对照表（新术语先补表）→ 中性铁律 → 内容事实来自源码/既有文档不得臆造 → 翻译只译不改（原文问题记报告）→ 交付前按规范自查并声明
- 文档类型语言：README=英文；AGENTS/specs/plans/docs/tools/ARCHITECTURE/PERMISSIONS/UI-GUIDELINES=中文

## 架构速览

```
AndroidMcpApp (container 持有全部实例, companion `instance`)
└─ AppContainer（ServiceLocator）
   ├─ settings: SettingsRepository（DataStore: token/host/port/矩阵/基准/调试/节拍器调参）
   ├─ registry: ElementRegistry（实时 UI 树注册表，稳定 ID = windowId<<32 | path哈希；lastPublishAt 供事件流活性判定）
   ├─ a11yController: AccessibilityController（gesture/ACTION_SET_TEXT/global action/takeScreenshot，380ms 节流）
   ├─ shizuku: ShizukuManager（binder+权限+持久 shell 执行）；shizukuController: ShizukuController（uiautomator/input/screencap/pm）
   ├─ router: ChannelRouter（execute(): enabled∩benchmark 选通道 → 失败 fallback）
   ├─ benchmark: BenchmarkRunner（自动基准只测只读操作，串行执行，SystemClock 中位数）
   ├─ ticker: UiTicker（全局 100Hz 节拍器：订阅者按间隔注册/1s 超时取消/日志策略/metrics 供 WatchDog 失速判定）
   ├─ watchdog: WatchDog（读 ticker metrics：>5s 无进展判失速，连续 3 轮可拉起 server，开关 watchdog_restart 默认关）
   ├─ toolController: McpToolController（Server + 动态 addTool/removeTool，内部 registeredNames 跟踪；sessionCount 供可观测性子页）
   ├─ notificationProvider: NotificationProvider（通知 6 工具：NLS 主通道 + shizuku `cmd notification` 副通道合并；内容不进日志）
   ├─ tlsCert: TlsCertManager（自签 PKCS12 证书管理 + Conscrypt provider 注入 + 指纹）
   ├─ httpServer: McpHttpServer（Ktor Netty 双引擎：本机 plain + 局域网 TLS；Bearer 拦截 + CORS + mcpStreamableHttp；token 热更新，调试模式免 token/改绑定；会话上限 429 与 SSE 连接计数）
   └─ log: AppLogger（内存环形 + files/logs/latest.log 追加落盘）；LogServerService（:log 独立进程，8081 /logs?tail=N 与 /logs/stream SSE）
```

关键链路：MCP tools/call → McpToolController.handle → ToolDefinition.execute → ChannelRouter（双通道）→ DeviceController 实现。`McpServerService` 前台服务（connectedDevice 类型）管理生命周期：配置变化自动重启 server、矩阵变化 syncTools、token/调试配置热下发（token 不重启）。日志服务（:log 进程）配置一律由主进程经 intent extra 下发。

## 打包与发行

- 规范：`docs/RELEASE.md`（版本语义/tag 规则/签名密钥管理/发布流程/回滚，发布前必读）
- CI：`.github/workflows/ci.yml`（push/PR → 单测 + debug APK artifact）；`release.yml`（tag `v*` → 签名 release 构建 + 校验和 + 自动创建 GitHub Release）
- 签名：Beta keystore（本地 `.agents/keystore/` + GitHub Secrets：`BETA_KEYSTORE_BASE64/PASSWORD/ALIAS/KEY_PASSWORD`）；**密钥与密码严禁进入 tracked 文件**；正式版按规范迁移换钥
- 版本：`versionName`/`versionCode` 只在 `app/build.gradle.kts` 修改；每次发布 versionCode +1；tag 与 versionName 完全一致
- 发布后人工验收：资产齐全、校验和比对、安装冒烟（覆盖升级验证签名一致性）
- **包体**：release 启用 R8（keep 规则 `app/proguard-rules.pro`，新增反射依赖必补 keep + 冒烟）；ABI splits 三包（arm64 真机/x86_64 模拟器/universal 全 ABI）；R8 的 kotlin metadata 警告无害

## 测试准则

- **JVM 单测只测纯逻辑**（codec/parser/router/registry/auth/ticker），集中在 `app/src/test/`；Android 框架类（a11y/shizuku/Ktor 服务）**不引入 Robolectric**，一律靠模拟器/真机验证
- 测试命令：`./gradlew :app:testDebugUnitTest`（183 个 JVM 单测）与 `./gradlew :app:assembleDebug`（构建）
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
| conscrypt-android | 2.5.3 | Android TLS server 唯一被开源社区验证的引擎（KTOR-5065 ALPN 修复 + Netty 识别 org.conscrypt 走 ConscryptAlpnSslEngine 直缓冲路径）。必须 `insertProviderAt(..., 1)` 幂等注入 |
| **r8（构建脚本覆盖）** | 9.4.14 | AGP 8.7.3 内置 R8 8.5 无法解析 Kotlin 2.4 metadata（1786 条警告 + fallback 慢速路径：受限内存环境 CPU 空转，实测 CPU 占用高 4 倍，CI release 构建卡死）；根 `build.gradle.kts` buildscript classpath 覆盖为 9.4.14（警告降至 2 条，本地 clean 全量 26s vs 45s，体积再降 ~5%）。**升级 AGP 时先移除本覆盖**，确认新 AGP 内置 R8 ≥9.4 再删 |
| bcpkix-jdk18on（传递 bcprov/bcutil） | 1.78.1 | 仅用于构造自签证书（软件密钥）；**勿全局注册 BouncyCastleProvider**（与 Android 内置 BC 冲突），签名走 JCA 默认 provider |
| compose BOM + material3 | 2025.08.01 + 1.4.0 | M3 Expressive（1.5.0）前最后 stable（1.5.0 为 Expressive 系列仍 alpha，不跟随，记为未来候选）；FilledCard/InlineAlert 官方组件 1.4.0 仍无（1.5.0 才有）→ 保留自封装（容器色 surfaceContainerHighest）+ Surface(errorContainer) 内联提示条 |
| 其他 | — | Ktor 3.5.2（MCP 走 Netty，日志服务仍 CIO）、AGP 8.7.3 |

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
10. **Compose 约定**：BOM 2024.12.01 无 `collectAsState()` 无参重载（plain Flow 必须 `collectAsState(initial = ...)`）；图标只用 material-icons-core + 手工 vector（见 docs/UI-GUIDELINES.md 第 7 节，全部经 `ui/icon/McpIcons` 引用）；LazyColumn 键必须唯一（AppLogger.Entry.seq）
11. **MCP 客户端行为**（对任何客户端生效）：会话无 TTL；server（engine/进程）重启后旧会话全部失效报 "Session not found"；token 变更已不重启 server（热更新）；客户端须在收到 "Session not found" 后自动重建 initialize；通知类（notifications/initialized）无响应体属正常；响应可能是 SSE 或纯 JSON 双格式
12. **Shizuku 命令执行走持久 shell**：`ShizukuManager` 复用单个长活 `sh` 进程（ShellMarkerProtocol 标记协议 + shellLock 串行化，超时/daemon 重启自动重建）。**勿改回每命令一次 `Shizuku.newProcess`**：ShizukuRemoteProcess 把每个进程对象放进静态 CACHE，短命进程 binderDied 不触发，每调用永久泄漏 ~1 个 binder proxy + 1 个 death recipient（长跑内存增长的根因，已实测验证）；`alive()` 在 daemon 死后会 NPE（remote 被置 null），须 runCatching 包裹
13. **全局节拍器 UiTicker（100Hz）**：所有周期 UI 更新（日志自动刷新/Device Tab 状态刷新）注册为订阅者，按间隔倍数到期执行；订阅者各自子协程 + 1s 预算超时取消；跳过/失败/成功日志有策略（默认 OFF 不刷屏，失败告警 5s 冷却）；页面不可见即注销订阅（DisposableEffect）；纯逻辑在 TickerEngine（JVM 可测），metrics 暴露给未来 WatchDog
14. **:log 进程配置一律走 intent extra**：`:log` 进程的 DataStore 是多进程实例、非实时——同进程重读会拿到主进程刚写入前的陈旧快照（曾实测把危险调试配置"恢复"回去）。`LogServerLauncher.start/pushConfig/restart` 由主进程读出实时值经 extra 下发；服务已启动且无 extra 时**绝不重读 DataStore**（仅首次启动兜底）
15. **DataStore 流必须 distinctUntilChanged**：DataStore 任何 key 写入都会重发整个 Preferences，`data.map { it[key] }` 的派生流会重放旧值——缺失 distinct 会导致"改无关配置也重启 server/重注册 11 个工具"
16. **列表类 Compose UI 加 `semantics(mergeDescendants = true)`**：a11y 开启时逐节点语义查询会与滚动形成"查询→失效→重布局"反馈循环（perfetto 实测单帧 47 次全量重布局/977 item 重组，最坏帧 335ms；合并后 4 次/142 item、49ms）。**a11y 建树铁律**：`McpAccessibilityService.onAccessibilityEvent` 只做 O(1) 记账（拷贝事件字段 + `registry.touch()`），建树必须走 EventGate 分级（CONTENT_CHANGED 永不建树）+ BuildDebouncer 防抖 + 后台单线程 executor——**勿在事件回调主线程建树**（自卡实证 20-38ms/次）；快照新鲜度靠 `snapshot()` 400ms 树龄兜底。AppLogger 的 latest.log 为**追加模式**（FileWriter append），勿改回截断（跨重启持久 + 外部追加安全）
17. **调试模式安全**：默认关闭、默认仅本机绑定；免 token 生效条件 = 调试模式开启 且 对应端点勾选；"局域网/公共网络"在代码层同为 `::` 双栈（同时放行 IPv4/IPv6），UI 需红字警告无凭据暴露风险；调试配置变更走 server 重启（会话丢失是已知行为）
18. **局域网 TLS 铁律**（多轮实验+社区取证结论，勿重走弯路）：
    - **平台 Conscrypt（com.android.org.conscrypt）引擎在 Netty 管道内不可用**：握手报 `SSLHandshakeException: Read error: ... I/O error during system call, Success`；且其 `getApplicationProtocol()` 返回 null 触发 KTOR-5065 ALPN 断言。**必须打包 `org.conscrypt`**（`Security.insertProviderAt(Conscrypt.newProvider(), 1)`，幂等）
    - **勿用 AndroidKeyStore 做 TLS server 密钥**：Ktor/Netty 的 JdkSslServerContext 会把私钥 `setKeyEntry` 拷贝进内存 BKS，AndroidKeyStore 密钥 `getEncoded()=null` → Android BC `writeUTF(null)` NPE。用软件 RSA-2048（bcpkix 自签，SAN 含 127.0.0.1/::1/localhost，10 年）+ PKCS12 存 filesDir/tls/（随机 32-hex 口令文件，勿固定口令常量）
    - **TLS 引擎构造**：`embeddedServer(Netty, host, port)` 自带默认 HTTP 连接器，必须 `engineConfig.connectors.clear()` 再 `sslConnector(...)`，否则同端口双监听冲突；`enabledProtocols = [TLSv1.3, TLSv1.2]`；握手可观测性走 `channelPipelineConfig { pipeline.get(SslHandler)?.setHandshakeTimeout(10s) + handshakeFuture 日志 }`（Ktor 先加 ssl handler 后调用此钩子）
    - **Netty 4.2 在 Android（无 Unsafe）`ioBuffer()` 恒 heap**（AbstractByteBufAllocator 门槛）——勿依赖 direct 缓冲假设；打包 Conscrypt 被 Netty 识别后自行桥接
    - **query token 仅 TLS 引擎放行**（`allowQueryToken = isTls` 静态标志经模块闭包传入）；Authorization 头两引擎均有效
    - **指纹 = 证书 SHA-256 冒号大写**（`AccessAuth.sha256Fingerprint`），是 TOFU 信任锚：Server Tab 展示 + 二维码 `?fp=` 参数；卸载重装会变（重新信任即可）
    - 曾试过并否决：Ktor 2.x CIO（无 TLS）、BCJSSE（Android 零先例、需额外依赖）、Unpooled/Pooled allocator 与 inbound directify 复制（不解决根因）
19. **通知脱敏铁律**：通知内容（title/text/bigText/app 名/回复文本）不写入 AppLogger 与 latest.log，仅记条数与通道健康；内容只出现在已鉴权（Bearer token）的 MCP 响应中。授权引导：Android 13+ 侧载应用首次授予通知使用权可能被受限设置拦截（App 信息 → 允许受限设置）；Android 15 敏感通知对非受信 listener 遮蔽，shizuku 副通道（`cmd notification list/get`，AOSP 源码实证 redact=false）免授权可读全文；副通道无 cancel（`cmd notification` 无 dismiss 子命令）→ open/dismiss/action/reply 仅 NLS 已授权时可用
20. **文件工具白名单与注入防御**：路径限定三前缀（`/sdcard/`、`/storage/emulated/0/`、`/data/local/tmp/`，**不含 app 私有目录**——shell uid 不可写，spec §3.4 旧条目已作废）；`PathGuard.resolve` 规范化折叠 `..`/`.` 后仍须落在白名单；shell 参数单引号包裹 + `'\''` 转义 + `assertSafeShellToken` 元字符拒绝；content ≤64KB；`download_file` 为进程内 HttpURLConnection（20MB/30s，非 shell wget）
21. **AOSP 为准 + 行为以实测为准**：Android API/权限/shell 命令语义一律以 AOSP 源码与官方文档为准，不臆想 OEM 定制 ROM 行为（真机报告异常再单独维护）；命令存在性与数据可用性以设备实测为准，勿假设——实测驱动的偏离：A14 `cmd statusbar expand-quicksettings` 不存在（→ open_quick_settings 走 `expand-settings` 展开设置面板）、模拟器无 toybox wget（→ download_file 改进程内下载）、`dumpsys netstats --uid` 在 A14+ 无 per-uid 数据（→ get_network_usage 未授权时返回 granted=false + 引导文案）
22. **可观测性与 WatchDog**：设置 Tab → 可观测性子页（会话数/SSE 连接数/会话上限 1-32 默认 8）；新会话（POST /mcp 无 `Mcp-Session-Id` 头）达上限返回 429 非 JSON-RPC（既定取舍），既有会话与 DELETE 不受影响；GET /mcp 进出计数（`cancelCallOnClose` 保证断连递减）。WatchDog：纯逻辑 `WatchDogPolicy`（订阅者 `lastRunTick` 落后 >5s = 500 ticks 判失速）；评估输入须经 `liveMetrics` 过滤——排除 watchdog 自身（metrics 异步合并恒落后一轮）与已注销订阅者的僵尸指标（否则永久误判/误重启）；连续 3 轮失速且 `watchdog_restart` 开关开启（默认关）才拉起 server；调试页展示失速状态与计数

## 可参考 Repo

| 项目 | 要点 |
|---|---|
| `mobile-next/mobile-mcp` | mobile MCP 主要参考之一（iOS+Android，ADB 架构，accessibility-first） |
| `CursorTouch/Android-MCP` | Python+ADB，快照压缩参考（只提可点击元素） |
| `danielealbano/android-remote-control-mcp` | 跑在手机上的 MCP（Ktor+Netty，57 工具，token 优化思路）——本项目主要参考 |
| `thedjchi/Shizuku`（fork） | 官方 Shizuku 的增强 fork（Android 17/联发科/Android TV 修复）；daemon 侧可直接替换使用（API 协议兼容），API 库勿迁（newProcess 已移除，无 Maven 制品，工具链 AGP 9 连锁） |
| `AlexGladkov/claude-in-mobile` | "Like Claude in Chrome but for mobile" |
| `niki914/agentic-nexus` | 手机原生 agent（Accessibility/Root/Shizuku） |
| `JuanCF/scrcpy-mcp`、`mikepenz/adbfriend` | ADB/scrcpy 视觉方案 |
| `modelcontextprotocol/kotlin-sdk` | 官方 MCP Kotlin SDK（本项目协议栈基础） |

## 已知限制与下一步（v1.1）

### v1.1 已完成（2026-08-15）

- **内存**：长跑增长根因定位并修复（Shizuku per-call newProcess binder 泄漏 → 持久 shell，实测 binder 零增长）
- **健壮性**：进程被杀自动恢复（server 期望状态持久化）；token 变更热更新（不重启 server）；a11y 断连引导（通知 + Device Tab 横幅深链）；全局 100Hz 节拍器（订阅者超时取消/跳过记账/日志策略，WatchDog 观测点预留）
- **体验**：a11y 截图 380ms 节流（不再 fallback shizuku）；自动基准只测只读操作（消除状态栏/音量副作用）；wait_for_element 单一 deadline + 轮询预算兜底 + 事件流活性判定（消除最坏 2×timeout）；Device Tab 通道状态 2s 主动刷新；日志架构重构（latest.log 追加落盘 + `:log` 进程 HTTP 端点 /logs?tail=N、/logs/stream SSE + 日志页行数选择/自动刷新）
- **性能**：修复日志页滑动卡顿时，调查发现 a11y 语义树逐节点查询与滚动形成"失效→重布局"反馈循环，perfetto 实证单帧 47 次全量重布局/977 item 重组、最坏帧 335ms；`semantics(mergeDescendants=true)` 后 4 次/142 item、49ms；当前已落地事件分级 + 防抖 + 后台建树 + snapshot 树龄兜底，日志页 MCP 操作 360ms 惩罚同时消除
- **功能**：调试模式（免 token 端点选择 + 监听地址选择，默认关闭且仅本机绑定）；节拍器调试子页（间隔/日志策略/metrics）
- **安全**：局域网 TLS（打包 Conscrypt + 自签 PKCS12，默认开、可关退回明文）＋ Server Tab 证书指纹展示 + 二维码 token 传参（`?token=` 仅 TLS 放行）+ `scripts/mcp.py` 支持 https/指纹 pinning/URL token
- **体验**：MD3 逐屏重构（动态取色+固定回退、CenterAlignedTopAppBar、卡片层级、引导页 Self-Select 规范）+ 图标瘦身（弃 material-icons-extended，APK 84→54MB）+ a11y 建树链路重构（EventGate 分级/防抖/后台建树/自包过滤/预取——根治滚动自卡，最坏帧 335ms→32ms）+ mcp.py RAW 输出模式
- **UI**：MD3 全量审计对齐（版本锚定 material3 1.4.0、逐页模板修补、图标统一全 outlined、日志页重设计、系统导航栏染色）；ReLayout 系列：5 Tab 结构（MCP/设备/功能/日志/设置，设置最右；功能矩阵独立成页、关于并入设置子页）、安全信息卡（指纹/令牌点击展开，disclosure 无障碍）、矩阵 Checkbox 通道监测 + Snackbar「去开启」转跳设备页、开关注释全量状态化（安全类红字）、基准测试迁设备页顶部、扫码卡注释按档位复读 TLS 设置项警告

### v1.1 已完成（2026-08-16：MCP 技能扩展与可观测性）

- **工具扩展**：11 → **37 个工具**（系统动作 5/查询 3/剪贴板 2/文件 6/手势 2/网络 2/通知 6 = 26 新增，7 类）；`get_device_state` 补 battery/network/orientation 三字段；`take_snapshot` 支持 `focusedOnly`/`depthLimit` 过滤（输出层纯函数 `SnapshotFilter`）；ToolDefinitions 拆分为 `core/mcp/tools/` 7 文件，`operation = null` 的纯 app 能力工具恒注册（不走矩阵）
- **矩阵扩展**：8 个新 Operation（`OPEN_APP/GLOBAL_ACTION/DISMISS_KEYBOARD/CLOSE_APP/FILE/PINCH/NET_CONNECTIONS/NOTIFICATIONS`）；`supportedChannels` 元数据驱动灰显（无实现通道 Checkbox 置灰常驻）；NOTIFICATIONS 特殊行（a11y 列 = NLS 授权状态指示，点击跳系统通知使用权设置）
- **通知子系统**：NLS 主通道 + shizuku `cmd notification` 副通道合并去重（key 对齐，SHA-256 前 6 hex 稳定 ID）；Android 15 敏感通知遮蔽下副通道可读全文；脱敏铁律（内容不进日志）
- **文件与网络**：三前缀白名单 PathGuard + 元字符拒绝；`download_file` 进程内下载（模拟器无 toybox wget 实测驱动）；`get_network_usage` 级联（使用情况访问授权 → NetworkStatsManager，否则 dumpsys，A14+ 空 → granted=false + 引导）；`list_tcp_connections` 解析 `/proc/net/tcp{,6}`
- **可观测性**：设置 Tab → 可观测性子页（会话数/SSE 连接数/会话上限 1-32 默认 8）；超限新会话 429（既有会话与 DELETE 不受影响）；`HttpRequestLifecycle.cancelCallOnClose` 修复 SSE 计数断连不递减
- **WatchDog**：纯逻辑 `WatchDogPolicy`（>5s 失速判定）+ 自身/僵尸指标过滤；连续 3 轮失速且 `watchdog_restart` 开启（默认关）拉起 server；节拍器调试子页展示失速状态与计数

### 剩余目标（v1.1 候选）

- **长线验证**：24h 空闲漂移复测一次，确认 binder 计数与 PSS 零增长后关闭内存案（截图位图/日志重组/a11y 树重建均为瞬时垃圾，实测 GC 可回收）
- **a11y 全 pull 模型（后续方向）**：消除"无人消费的建树"——事件只 bump 版本、树仅在快照请求时建（带 TTL 缓存）、WaitForElement 事件阶段改 tick 驱动内部 pull（架构级下一步，不急于实施）
- **系统固有（无修复计划，仅记录）**：shizuku uiautomator 会短暂顶掉 a11y 服务；`uiautomator dump` 同样顶掉（调试工具自带）
- **网络请求监控**：内容级监控需 root/VpnService（C 轮可行性结论：明确不做，仅记录）
