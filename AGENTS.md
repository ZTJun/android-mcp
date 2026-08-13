# AGENTS.md — Android MCP（手机本地 MCP server）

## 项目概览

**Android MCP**：跑在 Android 手机本地的 MCP server App，让 AI agent 实时操控手机。设计目标：

- **实时性优先**：AccessibilityService 通道快照 30-40ms（shizuku uiautomator 需 ~2s）
- **双通道互备**：AccessibilityService（实时）+ Shizuku（shell 特权），互为 fallback
- **本地执行**：MCP server 内嵌在 APK（Ktor CIO + 官方 MCP Kotlin SDK），无需电脑
- **远程插件**：标准 MCP Streamable HTTP（`/mcp`）+ Bearer token，第三方 API/MCP 客户端可远程调用

仓库（private）：`https://github.com/ZTJun/android-mcp`（origin 已配）
设计文档：`docs/superpowers/specs/2026-08-13-android-mcp-design.md`
实现计划：`docs/superpowers/plans/2026-08-13-android-mcp-v1.md`（实现中已同步所有修正）

## 当前进度

**v1 已完成**（分支 `dev/v1`，78+ 提交；PR #1 待合并：`https://github.com/ZTJun/android-mcp/pull/1`，base=main ← head=dev/v1）

- 完整 MD3 前端：首启引导（a11y/Shizuku/token 四步）+ 5 Tab（Server/设备/功能/日志/关于）
- 功能矩阵 checkbox（每操作 a11y/shizuku 各一列，均不勾选则该工具不注册）
- 启动基准测试（每操作×通道 N=5 中位数）→ 每操作首选通道；运行时失败自动 fallback；客户端可 `channel: auto/accessibility/shizuku` 强制
- 11 个 MCP 工具：take_snapshot / take_screenshot(可标注) / wait_for_element(事件驱动) / tap / swipe / long_press / double_tap / type_text(中文) / press_key / get_device_state / list_installed_apps
- 模拟器端到端验证通过（Android 14 AVD，三轮验证+修复循环）：协议、鉴权 401、fallback、动态注册、中文输入均实测通过
- **实战 demo 通过**：仅用 MCP 工具完成"设置 → 应用 → 搜索 → 卸载小红书 → 确认"全流程（详见下文"客户端用法"）

## 架构速览

```
AndroidMcpApp (container 持有全部实例, companion `instance`)
└─ AppContainer（ServiceLocator）
   ├─ settings: SettingsRepository（DataStore: token/host/port/矩阵/基准）
   ├─ registry: ElementRegistry（实时 UI 树注册表，稳定 ID = windowId<<32 | path哈希）
   ├─ a11yController: AccessibilityController（gesture/ACTION_SET_TEXT/global action/takeScreenshot）
   ├─ shizuku: ShizukuManager（binder+权限+runShell）；shizukuController: ShizukuController（uiautomator/input/screencap/pm）
   ├─ router: ChannelRouter（execute(): enabled∩benchmark 选通道 → 失败 fallback → CancellationException 必须 rethrow）
   ├─ benchmark: BenchmarkRunner（并行压测，SystemClock 中位数）
   ├─ toolController: McpToolController（Server + 动态 addTool/removeTool，内部 registeredNames 跟踪）
   └─ httpServer: McpHttpServer（Ktor CIO + Setup 阶段 Bearer 拦截 + CORS + mcpStreamableHttp）
```

关键链路：MCP tools/call → McpToolController.handle → ToolDefinition.execute → ChannelRouter（双通道）→ DeviceController 实现。`McpServerService` 前台服务（connectedDevice 类型）管理生命周期：配置变化自动重启 server、矩阵变化 syncTools。

## 项目设置（构建环境）

- **Java 17**（Zulu），Android SDK 位于 `$ANDROID_HOME`（platform 35 + build-tools 35 已装；`local.properties` 已配 sdk.dir 且被 gitignore）
- **gradle wrapper 8.10.2**（用临时目录引导版 gradle）
- 常用命令：
  - `./gradlew :app:assembleDebug`（timeout 建议 600000ms）
  - `./gradlew :app:testDebugUnitTest`（21 个 JVM 单测）
  - 遇构建产物污染（`"*.xml 2"` 类文件）：**先删除 `app/build/intermediates` 里的 `* 2.*` 垃圾文件再 `./gradlew clean`**（已知反复出现）
- **版本锁定原因**（不要随意升级）：
  - `kotlin = "2.4.0"`（Ktor 3.5.2 传递依赖把 stdlib 拉到 2.4.0，编译器必须不低于 stdlib）
  - `shizuku = "13.1.0"`（**`Shizuku.newProcess` 在 13.1.2 起被移除**，13.1.0 还是 public；13.1.5 只能走 AIDL 私有绕过——已验证不可取）
  - `mcpSdk = "0.15.0"`（官方 kotlin-sdk-server；`mcpStreamableHttp`/`Server.addTool`/`removeTool` 均为该版本 API）
  - Kotlin 2.x 使用 compose 编译器插件（`org.jetbrains.kotlin.plugin.compose`），无 composeOptions
  - `kotlin { compilerOptions { jvmTarget } }` 替代已废弃的 `kotlinOptions`

## 验证环境（模拟器）

- AVD：**Pixel_8_Pro**（Android 14，google_apis_playstore 镜像），headless 启动：
  `$ANDROID_HOME/emulator/emulator -avd Pixel_8_Pro -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect &`
- 已装 App 状态：onboarding 完成，Shizuku 已授权（token 以 App Server Tab 显示为准，禁止硬编码进仓库）
- **Shizuku 在模拟器上的启动方式**（无线调试 in-app 启动会失败）：从 Shizuku APK 提取 `libshizuku.so` push 到 `/data/local/tmp` 后经 `adb shell` 手动执行（server 存活后 App 内即可授权）
- a11y 重启用顺序（Android 14 上 force-stop 会清空设置）：`am force-stop` → `settings put secure enabled_accessibility_services io.androidmcp.app/io.androidmcp.core.a11y.McpAccessibilityService` → `settings put secure accessibility_enabled 1` → `am start`
- **adb reverse 无效**，用 `adb forward tcp:18081 tcp:8080`；MCP 协议会话需 initialize → 带 `Mcp-Session-Id` header；会话 TTL ~10min
- 启动组件：`io.androidmcp.app/io.androidmcp.MainActivity`

## 可参考 Repo

| 项目 | 要点 |
|---|---|
| `mobile-next/mobile-mcp`（⭐5.9k） | 最成熟的 mobile MCP（iOS+Android，ADB 架构，accessibility-first） |
| `CursorTouch/Android-MCP`（⭐800+） | Python+ADB，快照压缩参考（只提可点击元素） |
| `danielealbano/android-remote-control-mcp` | **跑在手机上的 MCP**（Ktor+Netty，57 工具，token 优化思路）——与本项目同类的最强参考 |
| `AlexGladkov/claude-in-mobile` | "Like Claude in Chrome but for mobile" |
| `niki914/agentic-nexus` | 手机原生 agent（Accessibility/Root/Shizuku） |
| `JuanCF/scrcpy-mcp`、`mikepenz/adbfriend` | ADB/scrcpy 视觉方案 |
| 官方 `modelcontextprotocol/kotlin-sdk` | MCP Kotlin SDK（本项目的协议栈基础） |

## MCP 驱动开发（客户端用法与实战经验）

### 现成客户端脚本（`scripts/`）

- `scripts/mcp.py`：零依赖 MCP 客户端（curl+python3）。会话管理（initialize→Mcp-Session-Id→TTL 过期重建）、SSE/JSON 双格式响应解析、`notifications/initialized` 无响应体容忍。快捷命令：
  ```bash
  python3 scripts/mcp.py                # 建会话
  python3 scripts/mcp.py tools/list
  python3 scripts/mcp.py snap           # = take_snapshot
  python3 scripts/mcp.py tap 672 439    # 坐标点击
  python3 scripts/mcp.py press home     # 按键
  python3 scripts/mcp.py swipe 300 2000 300 500 300
  python3 scripts/mcp.py call take_screenshot '{"annotated":true}'
  ```
  环境变量：`MCP_URL`（默认 http://127.0.0.1:18081/mcp）、`MCP_TOKEN`（必填，取 App Server Tab 显示的 token，或写入 `~/.config/android-mcp/token`）、`MCP_SESSION`
- `scripts/snap.py`：take_snapshot 紧凑视图（文本/描述/可点击/坐标中心，默认 110 行），agent 决策用——比完整 JSON 省 token 一个量级

### OpenCode 实例接入

opencode 配置（opencode.jsonc）已注册 `android-mcp`（remote，http://127.0.0.1:18081/mcp + Bearer token）。前提：模拟器运行 + App 内 server 开关打开 + `adb forward tcp:18081 tcp:8080`。token 在 App Server Tab 轮换后需同步改配置。opencode 不会热加载配置，改后需重启实例。

### 实战经验（卸载小红书 demo 总结）

1. **连接**：模拟器 console `redir` 与 `adb forward` 端口会冲突（"Address already in use"），且 console redir 实测 Connection reset——**统一用 `adb forward`**；清理时 `adb forward --remove tcp:18081`
2. **快照判屏**：跨应用后 `activity` 字段滞后，判断当前屏幕**优先看 `packageName`**（package 准、activity 慢半拍）
3. **中文 UI 导航**：设置 app 是中文界面，元素 text 就是中文；应用列表按拼音排序找不到目标时，**搜索框 + `type_text` 中文（channel=accessibility）是最快路径**（EditText 聚焦后 ACTION_SET_TEXT 直接生效，实测可靠）
4. **系统弹窗可读**：PackageInstaller 确认对话框暴露在 a11y 树顶层（alertTitle/button1=确定/button2=取消），直接 tap 即可
5. **节奏**：每次 tap/输入后 sleep 2s 再快照（a11y 事件 100ms 合并 + 页面动画），稳定可靠
6. **越界元素**：桌面网格边缘图标（如小红书中心 x=1361 > 屏宽 1344）部分裁剪，点击可能不稳——优先用设置/搜索路径
7. **验证卸载**：`list_installed_apps`（shizuku `pm list packages`）做跨通道验证，比再看一遍 UI 快且确定
8. **会话**：无响应体（202）是通知类正常的；会话过期报 "Session not found" 时重建 initialize 即可

## 注意事项与坑（写代码前必读）

1. **CancellationException 必须 rethrow**：仓库约定在所有 `catch (e: Exception)` 前加 `catch (e: CancellationException) { throw e }`（ChannelRouter/BenchmarkRunner/McpToolController/WaitForElement 已全部落实）
2. **Ktor 3.5.2 无 `ApplicationCall.finish()`/`isHandled` setter**：`call.isHandled` 是 `get() = response.isCommitted` 的只读扩展；401 拦截靠 `respond()` 提交响应 + RoutingNode 的 `if (call.isHandled) return@intercept` 跳过处理器（已用模拟器实验验证：未认证 press_key 无副作用）。别"顺手"加 finish()。
3. **Shizuku 进程等待**：`Process.waitFor(timeout, unit)` 与 Shizuku 远程进程不兼容（exitValue 是 binder 调用，抛 IllegalArgumentException）；必须用 `CompletableFuture.supplyAsync { waitFor() }.get(timeoutMs)`。同理 `runBlocking { withTimeoutOrNull { waitFor() } }` 超时不生效（同线程阻塞）。
4. **截图位图**：a11y `ScreenshotResult.bitmap` 在 compileSdk 35 已被移除，用 `Bitmap.wrapHardwareBuffer(hardwareBuffer)`；**HARDWARE 位图不能直接 compress**，须 `copy(ARGB_8888, false)` 后再压缩；`BitmapFactory.decodeByteArray` 结果不可变，`Canvas(bitmap)` 前需 copy 可变副本。位图处理全部放 `Dispatchers.IO`，主线程只注册 takeScreenshot 回调。
5. **快照 ID 稳定规则**：`ElementRegistry.nodeId(windowId, path)`（高 32 位 windowId / 低 32 位 path 哈希，恒 <2^53，JS 安全）。a11y 通道用自上而下的 path 下钻（`findByStableIdInPath`）保持与 TreeBuilder 一致；**不要用 `===` 比较 AccessibilityNodeInfo**（getChild 返回新包装对象）。uiautomator 解析的 attrRegex 必须带 `(?:^|\s)` 边界（否则 long-clickable 误匹配 clickable）。
6. **安全约定**：token 用 SecureRandom；shell 命令参数一律单引号包裹 + `'\''` 转义（type_text 曾有注入漏洞被修）；Manifest 的 FGS 需要 `CHANGE_NETWORK_STATE` 限定权限（targetSdk 35 lint 硬性要求）；`allowBackup=false`。
7. **功能矩阵语义**：基准首选通道必须 ∩ 启用矩阵（禁用通道不可被路由）；`pressKey` 走 isSuccess 谓词（a11y 返回 false = 失败 → fallback）；forced 通道 ∈ enabled 时严格（失败即抛），∉ 时先试后 fallback。
8. **前台服务**：onDestroy 用独立 scope 停 server（先 cancel 再 launch 会丢失停止）；配置收集器加 `.drop(1)` 防首启冗余重启；`collectorsStarted` 防 START_STICKY 重复收集器。
9. **Manifest 类名一致性**：`McpServerService` 必须是 Service 子类（launcher object 叫 `McpServerLauncher`）；`AndroidMcpApp.instance` companion 供非 Context 环境（ToolDefinitions/DeviceStateBuilder）访问 container（`ActivityThread.currentApplication()` 是 @hide 不可用）。
10. **UI 约定**：Compose BOM 2024.12.01 无 `collectAsState()` 无参重载（plain Flow 必须 `collectAsState(initial = ...)`）；material-icons-extended 依赖必须显式加；LazyColumn 键必须唯一（AppLogger.Entry.seq）。
11. **测试**：JVM 单测集中在纯逻辑（codec/parser/router/registry/auth）；Android 框架类（a11y/shizuku/Ktor 服务）靠模拟器验证，不引入 Robolectric。Kotlin `assert()` 在 JVM 默认禁用——必须用 JUnit `assertNotEquals` 等。
12. **构建顺序提醒**：修改 `libs.versions.toml`/build 配置后务必全量 `clean`；首次 `./gradlew` 耗时长（需下载依赖）。

## 已知限制与下一步（v1.1 候选）

- **安全**：局域网 HTTP 无 TLS（token 可被嗅探）→ 自签 HTTPS 或隧道（Cloudflare/ngrok）；Server Tab 的"绑定地址编辑"与二维码 token 传参（当前 QR 只是展示）待实现
- **并发**：shizuku 操作需 Mutex 串行化（UiAutomation 单例，并发 uiautomator 互相 kill）；shizuku uiautomator 会短暂顶掉 a11y 服务（系统固有，可做提示）
- **健壮性**：进程被杀后 server 不自动恢复；MCP 会话 TTL ~10min 无心跳；a11y 服务被 OEM 杀后无重引导
- **体验**：基准测试有副作用（状态栏滑动手势、音量键闪屏）；wait_for_element 最坏 2×timeout；Device Tab 通道状态在 a11y 崩溃后可能滞后
- **真机待验**：Shizuku 无线调试配对流程、OEM 杀后台行为、Android 15+ uiautomator 权限变化
- **功能**：网络请求监控（需 root/VpnService）、get_device_state 补 battery/network/orientation、快照 focusedOnly/depthLimit、Server Tab 连接数
