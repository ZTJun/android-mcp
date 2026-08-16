# MCP 技能扩展与可观测性 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 MCP 工具从 11 个扩展到 37 个（系统动作/查询/剪贴板/文件/手势/网络/通知），并落地会话可观测性与 WatchDog。

**Architecture:** 新工具按性质分级接入现有链路：双通道工具走 `ChannelRouter.execute()` + Operation 枚举新值（含 `supportedChannels` 元数据驱动矩阵灰显）；Shizuku 单通道工具复用 `listInstalledApps` 模式；纯 app 能力工具 `operation=null` 恒注册；通知六工具走独立 NotificationController（NLS 主 + shizuku `cmd notification` 副）。可观测性经 UiTicker 订阅者刷新会话数，Ktor intercept 计数 SSE 流，WatchDog 为纯逻辑判定 + 订阅者执行器。

**Tech Stack:** Kotlin 2.4.0 / mcpSdk 0.15.0 / Ktor 3.5.2 Netty / Compose BOM 2025.08.01（material3 1.4.0）/ JUnit 4 / DataStore / UiTicker 100Hz。

**Spec:** `docs/superpowers/specs/2026-08-16-mcp-tools-expansion-design.md`（本计划从 spec 展开；执行者两篇都读）

## Global Constraints

- 版本锁定勿动：`libs.versions.toml` 禁改（shizuku 13.1.0 / mcpSdk 0.15.0 / Ktor 3.5.2 / AGP 8.7.3 / gradle 8.10.2 / kotlin 2.4.0）
- 权威路径 = 本仓库工作树根目录（任务派发文本会附带具体绝对路径）；每条命令显式 workdir 或绝对路径；进场先 `pwd` 校验
- 所有 `catch (e: Exception)` 前必须有 `catch (e: CancellationException) { throw e }`
- Kotlin `assert()` 禁用；测试断言用 JUnit（`org.junit.Assert.*`），测试名反引号风格，包 `io.androidmcp.core.*`
- shell 命令参数一律单引号包裹 + `'\''` 转义；包名/URL 先正则校验防注入
- DataStore 派生流必须 `.distinctUntilChanged()`；LazyColumn 必须 `semantics(mergeDescendants = true)`
- 行为以 AOSP 为准；涉及 Android API 语义先查官方文档/AOSP 源码再实现，禁止臆想；同一实现 ≥2 次未达预期先调查相似实现
- 子代理不提交 git；不引入 Robolectric；`testDebugUnitTest` 全绿 + `assembleDebug` 通过才算完成
- 设备验证优先 MCP 工具/`scripts/mcp.py`（token 见本地 `.agents/AGENTS.md`），非必要不用 adb；通知授权、安装 APK 可用 adb
- 注释风格与现有文件一致，不新增冗余注释

---

### Task 1: Operation 枚举扩展 + 矩阵灰显

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/router/Channel.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/matrix/MatrixScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/components/OperationLabels.kt`
- Modify: `app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt`（`defaultMatrix()`）
- Test: `app/src/test/java/io/androidmcp/core/router/OperationSupportTest.kt`（新建）
- Test: Modify `app/src/test/java/io/androidmcp/core/settings/MatrixCodecTest.kt`

**Interfaces:**
- Produces: `Operation.supportedChannels: Set<Channel>`（每个枚举值携带）；`Operation` 新值：`OPEN_APP, GLOBAL_ACTION, DISMISS_KEYBOARD, CLOSE_APP, FILE, PINCH, NET_CONNECTIONS, NOTIFICATIONS`

- [ ] **Step 1: 写失败测试** — 新建 `app/src/test/java/io/androidmcp/core/router/OperationSupportTest.kt`：

```kotlin
package io.androidmcp.core.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperationSupportTest {
    @Test
    fun `dual channel operations support both channels`() {
        assertEquals(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU), Operation.SNAPSHOT.supportedChannels)
        assertEquals(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU), Operation.OPEN_APP.supportedChannels)
        assertEquals(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU), Operation.GLOBAL_ACTION.supportedChannels)
    }

    @Test
    fun `single channel operations declare only shizuku`() {
        for (op in listOf(
            Operation.DISMISS_KEYBOARD, Operation.CLOSE_APP, Operation.FILE,
            Operation.PINCH, Operation.NET_CONNECTIONS, Operation.LIST_APPS,
            Operation.NOTIFICATIONS,
        )) {
            assertEquals(setOf(Channel.SHIZUKU), op.supportedChannels)
        }
    }

    @Test
    fun `default matrix respects supported channels`() {
        // 不依赖 SettingsRepository（Android 框架类）；直接断言元数据自洽
        for (op in Operation.entries) {
            assertTrue("$op must support at least one channel", op.supportedChannels.isNotEmpty())
            assertFalse("$op channels must be valid", op.supportedChannels.any { it !in Channel.entries })
        }
    }
}
```

- [ ] **Step 2: 跑测试确认失败** — `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.router.OperationSupportTest"`，预期编译错误（`supportedChannels` 不存在）。

- [ ] **Step 3: 改 Channel.kt**：

```kotlin
enum class Operation(val supportedChannels: Set<Channel>) {
    SNAPSHOT(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    TAP(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    SWIPE(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    LONG_PRESS(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    DOUBLE_TAP(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    TYPE_TEXT(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    PRESS_KEY(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    SCREENSHOT(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    LIST_APPS(setOf(Channel.SHIZUKU)),
    OPEN_APP(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    GLOBAL_ACTION(setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
    DISMISS_KEYBOARD(setOf(Channel.SHIZUKU)),
    CLOSE_APP(setOf(Channel.SHIZUKU)),
    FILE(setOf(Channel.SHIZUKU)),
    PINCH(setOf(Channel.SHIZUKU)),
    NET_CONNECTIONS(setOf(Channel.SHIZUKU)),
    NOTIFICATIONS(setOf(Channel.SHIZUKU));

    companion object {
        fun fromName(name: String?): Operation? = entries.firstOrNull { it.name == name }
    }
}
```

（`Channel` 声明在 `Operation` 之后，同文件内 Kotlin 允许前向引用。）

- [ ] **Step 4: 改 SettingsRepository.defaultMatrix()**（第 261 行）：

```kotlin
fun defaultMatrix(): Map<Operation, Set<Channel>> =
    Operation.entries.associateWith { it.supportedChannels }
```

- [ ] **Step 5: 改 MatrixScreen.kt** — 两个 Checkbox 加 `enabled` 参数（灰显不参与通道监测 Snackbar；`onCheckedChange` 保留原逻辑即可，disabled 状态下不会触发）：

```kotlin
Checkbox(
    checked = Channel.ACCESSIBILITY in enabled,
    enabled = Channel.ACCESSIBILITY in op.supportedChannels,
    onCheckedChange = { checked -> /* 原逻辑不变 */ },
    modifier = Modifier.width(72.dp),
)
Checkbox(
    checked = Channel.SHIZUKU in enabled,
    enabled = Channel.SHIZUKU in op.supportedChannels,
    onCheckedChange = { checked -> /* 原逻辑不变 */ },
    modifier = Modifier.width(72.dp),
)
```

- [ ] **Step 6: 改 OperationLabels.kt** 追加 8 行：

```kotlin
Operation.OPEN_APP to "打开应用",
Operation.GLOBAL_ACTION to "全局动作",
Operation.DISMISS_KEYBOARD to "收起键盘",
Operation.CLOSE_APP to "停止应用",
Operation.FILE to "文件访问",
Operation.PINCH to "捏合",
Operation.NET_CONNECTIONS to "连接快照",
Operation.NOTIFICATIONS to "通知",
```

- [ ] **Step 7: 扩展 MatrixCodecTest** 增加新枚举往返：

```kotlin
@Test
fun `new operations round-trip through codec`() {
    val matrix = Operation.entries.associateWith { it.supportedChannels }
    val decoded = matrix.toCodec().toMatrix()
    assertEquals(matrix, decoded)
}
```

- [ ] **Step 8: 跑全量单测** — `./gradlew :app:testDebugUnitTest`，全部绿（112+新增）。

- [ ] **Step 9: 构建** — `./gradlew :app:assembleDebug`。

- [ ] **Step 10: 模拟器目视验证** — 装 APK（`adb install -r`），打开 App → 功能 Tab：新 8 行出现、灰显通道不可点、旧行行为不变。截图留档。

### Task 2: ToolDefinitions 拆分骨架 + operation 可空 + syncTools 适配

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolKit.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`
- Modify: `app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt`
- Modify: `app/src/main/java/io/androidmcp/core/mcp/McpToolController.kt`

**Interfaces:**
- Consumes: Task 1 的 `Operation.supportedChannels`
- Produces: `ToolDefinition(operation: Operation?)`（可空）；`object ToolKit`（`strProp/intProp/boolProp/channelProp/coordsSchema/schemaOf/text/image/elementCenter`，internal）；`object ToolsCore { val list: List<ToolDefinition> }`；`ToolDefinitions.all(): List<ToolDefinition>`

**约束**：纯机械重构，工具行为零变化；后续 T7–T10 各自新建 `tools/ToolsXxx.kt` 并把 object 加进 `ToolDefinitions.all()`。

- [ ] **Step 1: 新建 ToolKit.kt** — 从现有 `ToolDefinitions.kt` 剪切共享设施（`strProp/intProp/boolProp`、`channelProp`、`coordsSchema`、`schemaOf`、`text`、`image`、`elementCenter`），原样搬运：

```kotlin
package io.androidmcp.core.mcp.tools

import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.ChannelRouter
import io.modelcontextprotocol.kotlin.sdk.types.ImageContent
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put

internal object ToolKit {
    fun strProp(description: String) = buildJsonObject {
        put("type", "string"); put("description", description)
    }

    fun intProp(description: String) = buildJsonObject {
        put("type", "integer"); put("description", description)
    }

    fun boolProp(description: String) = buildJsonObject {
        put("type", "boolean"); put("description", description)
    }

    val channelProp = buildJsonObject {
        put("type", "string")
        put("description", "通道: auto/accessibility/shizuku")
        put("enum", buildJsonArray { add("auto"); add("accessibility"); add("shizuku") })
    }

    fun coordsSchema(xDesc: String, yDesc: String, extra: JsonObject = buildJsonObject { }): JsonObject =
        buildJsonObject {
            put("x", intProp(xDesc))
            put("y", intProp(yDesc))
            put("elementId", intProp("元素 ID（来自 take_snapshot），与 x/y 二选一"))
            put("channel", channelProp)
            extra.forEach { (k, v) -> put(k, v) }
        }

    fun schemaOf(properties: JsonObject, required: List<String>): ToolSchema =
        ToolSchema(properties = properties, required = required.ifEmpty { null })

    fun text(content: String) = TextContent(text = content)

    fun image(base64: String) = ImageContent(data = base64, mimeType = "image/png")

    suspend fun elementCenter(router: ChannelRouter, elementId: Long): Pair<Int, Int> {
        val snap = router.snapshot(forced = null)
        val node = snap.root?.let { io.androidmcp.core.a11y.ElementRegistry.findIn(it, elementId) }
            ?: throw IllegalArgumentException("元素 $elementId 不存在（请先 take_snapshot）")
        return node.bounds.centerX() to node.bounds.centerY()
    }
}
```

- [ ] **Step 2: 新建 ToolsCore.kt** — 把现有 11 个 `ToolDefinition(...)` 原样搬入，`ToolArgs.` 引用与 `ToolKit.` 引用替换为 `ToolKit.`/`ToolArgs.`（`ToolArgs` 留在 `ToolDefinitions.kt`）；`text(...)`/`image(...)` 改 `ToolKit.text(...)`/`ToolKit.image(...)`：

```kotlin
package io.androidmcp.core.mcp.tools

import io.androidmcp.core.mcp.ToolArgs
import io.androidmcp.core.mcp.ToolDefinition
// ... 原 imports（ScreenshotProcessor/DeviceStateBuilder/WaitForElement/KeyCodes 等原样）

internal object ToolsCore {
    val list: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "take_snapshot",
            description = "获取当前 UI 嵌套树快照（JSON），节点含 id/text/bounds/children，id 可用于后续点击",
            operation = Operation.SNAPSHOT,
            schema = ToolKit.schemaOf(buildJsonObject { put("channel", ToolKit.channelProp) }, emptyList()),
        ) { router, args ->
            // ... 原 execute 体原样
        },
        // ... 其余 10 个工具原样搬运；text()/image() 前加 ToolKit.
    )
}
```

- [ ] **Step 3: 改 ToolDefinition 与 ToolDefinitions.kt**：

```kotlin
data class ToolDefinition(
    val name: String,
    val description: String,
    val operation: Operation?,          // null = 纯 app 能力，恒注册
    val schema: ToolSchema,
    val execute: suspend (ChannelRouter, JsonObject?) -> CallToolResult,
)

object ToolDefinitions {
    fun all(): List<ToolDefinition> = listOf(
        *ToolsCore.list.toTypedArray(),
        // T7-T10 追加：*ToolsQuery.list.toTypedArray(), 等
    )
}
```

保留 `ToolArgs`、`KeyCodes` 于本文件，删除已搬走的私有 helper。

- [ ] **Step 4: 改 McpToolController.syncTools()**：

```kotlin
suspend fun syncTools() {
    val desired = definitions.filter { it.operation == null || settings.hasAnyChannel(it.operation) }
    // ... 其余不变
}
```

- [ ] **Step 5: 跑全量单测** — `./gradlew :app:testDebugUnitTest` 全绿。

- [ ] **Step 6: 构建 + 模拟器冒烟** — `./gradlew :app:assembleDebug`；`adb install -r`；启动服务后 `python3 scripts/mcp.py tools/list`（宿主：`adb forward tcp:18081 tcp:8080` + `export MCP_URL=http://127.0.0.1:18081/mcp MCP_TOKEN=...`）确认仍为 11 工具且名称 schema 不变。

### Task 3: DeviceController 接口 + ChannelRouter 路由扩展

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/model/FileModels.kt`
- Create: `app/src/main/java/io/androidmcp/core/model/NetModels.kt`
- Modify: `app/src/main/java/io/androidmcp/core/router/DeviceController.kt`
- Modify: `app/src/main/java/io/androidmcp/core/router/ChannelRouter.kt`
- Test: Modify `app/src/test/java/io/androidmcp/core/router/ChannelRouterTest.kt`（或新建 `RouterNewOpsTest.kt`，用现有 FakeController 模式）

**Interfaces:**
- Produces（后续 T4/T6/T7/T8/T9 消费）：
  - `FileEntry(name: String, path: String, isDirectory: Boolean, size: Long)`
  - `FileRead(content: String, truncated: Boolean, totalBytes: Long)`
  - `NetUsage(granted: Boolean, apps: List<AppNetUsage>)`、`AppNetUsage(packageName: String, rxBytes: Long, txBytes: Long)`
  - `TcpConnection(localAddr: String, localPort: Int, remoteAddr: String, remotePort: Int, state: String, uid: Int)`
  - `DeviceController` 新方法（全部带默认抛 `UnsupportedOperationException` 实现）：
    `openApp(packageName)`, `globalAction(action)`, `dismissKeyboard()`, `closeApp(packageName)`, `listFiles(path, recursive)`, `readFile(path, maxBytes)`, `writeFile(path, content, append)`, `deleteFile(path)`, `downloadFile(url, destPath)`, `pinch(scale, centerX, centerY, durationMs)`, `netUsage()`, `tcpConnections()`
  - `ChannelRouter` 新方法（同签名 + `forced: Channel? = null`；单通道方法无 forced）：
    `openApp(pkg, forced)`, `globalAction(action, forced)`, `dismissKeyboard()`, `closeApp(pkg)`, `listFiles(path, recursive)`, `readFile(path, maxBytes)`, `writeFile(path, content, append)`, `deleteFile(path)`, `downloadFile(url, dest)`, `pinch(scale, cx, cy, dur)`, `tcpConnections()`
    （`netUsage` 不走 router：T9 工具经 `AndroidMcpApp.instance.container.shizukuController.netUsage()` 直接调用，保持级联逻辑在工具层）

- [ ] **Step 1: 新建 FileModels.kt / NetModels.kt**（Serializable data class，签名见上 Interfaces）。

- [ ] **Step 2: 扩展 DeviceController.kt** — 每个新方法一行默认实现：

```kotlin
suspend fun openApp(packageName: String): Unit =
    throw UnsupportedOperationException("当前通道不支持打开应用")

suspend fun globalAction(action: String): Unit =
    throw UnsupportedOperationException("当前通道不支持全局动作")
// ... 其余 10 个同模式（listInstalledApps 已有先例）
```

- [ ] **Step 3: 改 ChannelRouter.kt** — 双通道方法走 `execute`；单通道加 `shizukuOnly` helper 并重构 `listInstalledApps` 复用：

```kotlin
suspend fun openApp(pkg: String, forced: Channel? = null): Unit =
    execute(Operation.OPEN_APP, forced, { a11y.openApp(pkg) }, { shizuku.openApp(pkg) })

suspend fun globalAction(action: String, forced: Channel? = null): Unit =
    execute(Operation.GLOBAL_ACTION, forced, { a11y.globalAction(action) }, { shizuku.globalAction(action) })

suspend fun dismissKeyboard(): Unit =
    shizukuOnly(Operation.DISMISS_KEYBOARD) { shizuku.dismissKeyboard() }

suspend fun closeApp(pkg: String): Unit =
    shizukuOnly(Operation.CLOSE_APP) { shizuku.closeApp(pkg) }

suspend fun listFiles(path: String, recursive: Boolean): List<FileEntry> =
    shizukuOnly(Operation.FILE) { shizuku.listFiles(path, recursive) }
// readFile/writeFile/deleteFile/downloadFile 同模式；pinch 用 Operation.PINCH；netUsage 用 Operation.FILE? 否——
// netUsage 为纯 app 级联工具（T9 直接调 shizukuController），不走 router；tcpConnections 用 Operation.NET_CONNECTIONS

private suspend fun <T> shizukuOnly(operation: Operation, block: suspend () -> T): T {
    if (Channel.SHIZUKU !in settings.enabledChannels(operation)) {
        throw FeatureDisabledException(operation)
    }
    return block()
}
```

（`listInstalledApps` 改为调用 `shizukuOnly(Operation.LIST_APPS) { shizuku.listInstalledApps() }`。）

- [ ] **Step 4: 写路由单测** — 复用现有 FakeController/FakeSettings（`ChannelRouterTest.kt` 内模式）：新增 fake 控制器记录调用：
  - `dismiss keyboard requires shizuku enabled`：矩阵只开 a11y → `assertThrows(FeatureDisabledException)`；矩阵开 shizuku → fake 收到调用；
  - `openApp fallback`：a11y fake 抛异常、shizuku fake 成功 → 不抛且 shizuku 被调；
  - `closeApp disabled`：SHIZUKU 未启用 → FeatureDisabledException。

- [ ] **Step 5: 跑全量单测 + 构建** — 两命令全绿。

### Task 4: a11y 实现（openApp/globalAction）+ Manifest `<queries>`

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/a11y/AccessibilityController.kt`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: Task 3 的接口方法
- Produces: a11y 侧 `openApp`/`globalAction` 真实现

- [ ] **Step 1: 改 AccessibilityController.kt**（`override suspend fun openApp` 与 `globalAction` 覆盖 Task 3 默认实现）：

```kotlin
override suspend fun openApp(packageName: String): Unit = withContext(Dispatchers.IO) {
    val service = requireService()
    val intent = service.packageManager.getLaunchIntentForPackage(packageName)
        ?: throw IllegalStateException("找不到应用 $packageName 的启动入口（未安装或不可见）")
    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    service.startActivity(intent)
}

override suspend fun globalAction(action: String): Unit = withService { service ->
    val global = when (action) {
        "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        else -> throw IllegalArgumentException("未知全局动作: $action（可选 notifications/quick_settings）")
    }
    check(service.performGlobalAction(global)) { "a11y 全局动作失败: $action" }
}
```

- [ ] **Step 2: 改 AndroidManifest.xml** — `<application>` 前插入：

```xml
<queries>
    <intent>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent>
</queries>
```

- [ ] **Step 3: 构建 + 模拟器验证** — `assembleDebug`、安装、a11y 权限就绪后（`.agents/AGENTS.md` 的 force-stop→settings→start 顺序）：
  - `scripts/mcp.py snap` 确认服务可达；直接经 MCP 调 `tools/call open_app {"package":"com.android.settings"}`（或用脚本 raw 调用）→ 屏幕切到设置；
  - `tools/call open_notifications` → 通知栏展开；`press home` 收起。
  - 失败时按「AOSP 为准」先查 BAL（后台 Activity 启动）对 a11y 服务的豁免文档再修。

### Task 5: 纯逻辑解析器包（PathGuard / ProcNetParser / NetStatsParser）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/shizuku/PathGuard.kt`
- Create: `app/src/main/java/io/androidmcp/core/shizuku/ProcNetParser.kt`
- Create: `app/src/main/java/io/androidmcp/core/shizuku/NetStatsParser.kt`
- Test: 新建三个对应 Test 文件于 `app/src/test/java/io/androidmcp/core/shizuku/`

**Interfaces:**
- Produces（T6/T9 消费）：
  - `PathGuard.allowPrefixes`: `/sdcard/`, `/storage/emulated/0/`, `/data/local/tmp/`
  - `PathGuard.resolve(raw: String, allowPrefixes: List<String>): String?`（规范化+校验，合法返回规范路径，否则 null）
  - `PathGuard.assertSafeShellToken(raw: String)`（禁 `'`、`;`、`$`、反引号、换行等 shell 元字符，违规抛 IllegalArgumentException）
  - `ProcNetParser.parse(text: String): List<TcpConnection>`（TcpConnection 来自 Task 3 NetModels）
  - `NetStatsParser.parse(text: String): Map<Int, Pair<Long, Long>>`（uid → rx/tx）

- [ ] **Step 1: 写 PathGuardTest（失败测试）** — 覆盖：`/sdcard/a.txt` 合法；`../etc/passwd` 拒绝；`/sdcard/../etc` 拒绝；`/sdcard2/x` 拒绝（前缀边界）；`//sdcard//x` 规范化为 `/sdcard/x`；空串/null 拒绝；相对路径拒绝；含 `'`/`;`/换行 的 token 被 assertSafeShellToken 拒绝；`/storage/emulated/0/Documents/..` 折叠后合法。

- [ ] **Step 2: 实现 PathGuard.kt**：

```kotlin
package io.androidmcp.core.shizuku

object PathGuard {
    val allowPrefixes: List<String> = listOf(
        "/sdcard/", "/storage/emulated/0/", "/data/local/tmp/",
    )

    private val SHELL_META = Regex("[';`$|&<>\\n\\r\\\\]")

    fun normalize(raw: String): String {
        val parts = raw.split('/').filter { it.isNotEmpty() && it != "." }
        val out = ArrayDeque<String>()
        for (p in parts) {
            if (p == "..") {
                if (out.isNotEmpty()) out.removeLast()
            } else {
                out.addLast(p)
            }
        }
        return "/" + out.joinToString("/")
    }

    fun resolve(raw: String, prefixes: List<String> = allowPrefixes): String? {
        if (raw.isBlank() || raw.contains('\u0000')) return null
        if (!raw.startsWith("/")) return null
        val normalized = normalize(raw)
        val hit = prefixes.any { normalized == it.removeSuffix("/") || normalized.startsWith(it) }
        return if (hit) normalized else null
    }

    fun assertSafeShellToken(raw: String) {
        require(raw.isNotEmpty()) { "路径为空" }
        require(!SHELL_META.containsMatchIn(raw)) { "路径包含非法字符: $raw" }
        require(!raw.contains('\u0000')) { "路径包含空字节" }
    }
}
```

- [ ] **Step 3: 写 ProcNetParserTest（失败测试）** — fixture：

```
  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
   0: 0100007F:1F90 0100007F:0F62 01 00000000:00000000 00:00000000 00000000 10123        0 12345 1 0000000000000000 20 4 30 10 -1
```

断言：localAddr `127.0.0.1`、localPort `8080`、remotePort `3938`、uid `10123`、state `01`（映射名 `ESTABLISHED`）；IPv6 fixture（4 组 32bit 十六进制）解析正确；标题行忽略；空输入返回空表。

- [ ] **Step 4: 实现 ProcNetParser.kt**（关键点：IPv4 地址小端字节序反转；state 十六进制两位；字段按空白拆分后取列 1/2/3/7）：

```kotlin
package io.androidmcp.core.shizuku

import io.androidmcp.core.model.TcpConnection

object ProcNetParser {
    private val TCP_STATES = mapOf(
        "01" to "ESTABLISHED", "02" to "SYN_SENT", "03" to "SYN_RECV",
        "04" to "FIN_WAIT1", "05" to "FIN_WAIT2", "06" to "TIME_WAIT",
        "07" to "CLOSE", "08" to "CLOSE_WAIT", "09" to "LAST_ACK",
        "0A" to "LISTEN", "0B" to "CLOSING",
    )

    fun parse(text: String): List<TcpConnection> =
        text.lineSequence()
            .mapNotNull { parseLine(it) }
            .toList()

    private fun parseLine(line: String): TcpConnection? {
        val cols = line.trim().split(Regex("\\s+"))
        if (cols.size < 8 || !cols[1].contains(':')) return null
        val local = decode(cols[1]) ?: return null
        val remote = decode(cols[2]) ?: return null
        val uid = cols[7].toIntOrNull() ?: return null
        val state = TCP_STATES[cols[3]] ?: cols[3]
        return TcpConnection(local.first, local.second, remote.first, remote.second, state, uid)
    }

    private fun decode(hex: String): Pair<String, Int>? {
        val idx = hex.lastIndexOf(':')
        if (idx <= 0) return null
        val addrHex = hex.substring(0, idx)
        val port = hex.substring(idx + 1).toIntOrNull(16) ?: return null
        val addr = when (addrHex.length) {
            8 -> { // IPv4 小端
                val v = addrHex.toLongOrNull(16) ?: return null
                listOf(v and 0xFF, (v shr 8) and 0xFF, (v shr 16) and 0xFF, (v shr 24) and 0xFF)
                    .joinToString(".")
            }
            32 -> addrHex.chunked(4).joinToString(":") // IPv6 直接分组
            else -> return null
        }
        return addr to port
    }
}
```

- [ ] **Step 5: 写 NetStatsParserTest（失败测试）** — fixture 模拟 `dumpsys netstats --uid` 的 Uid 块：

```
Active interfaces:
  iface=wlan0 ident=[{type=WIFI, subType=COMBINED, ...}]
Active UID interfaces:
  iface=wlan0 ident=[{type=WIFI, subType=COMBINED, ...}]
Stats since boot:
...
  1000:
    meterered=false
  Uid: 10123
    set=DEFAULT tag=0x0
      rxBytes=2048 rxPackets=3 txBytes=4096 txPackets=5
    set=FOREGROUND tag=0x0
      rxBytes=100 txPackets=1 txBytes=200 txPackets=1
  Uid: 0
    set=DEFAULT tag=0x0
      rxBytes=10 rxPackets=1 txBytes=20 txPackets=1
```

断言 `10123 → (2148, 4296)`（DEFAULT+FOREGROUND 求和）、`0 → (10, 20)`。

- [ ] **Step 6: 实现 NetStatsParser.kt**：

```kotlin
package io.androidmcp.core.shizuku

object NetStatsParser {
    fun parse(text: String): Map<Int, Pair<Long, Long>> {
        val result = LinkedHashMap<Int, Pair<Long, Long>>()
        var currentUid: Int? = null
        var rx = 0L
        var tx = 0L
        fun flush() {
            val uid = currentUid
            if (uid != null) {
                val prev = result[uid] ?: (0L to 0L)
                result[uid] = prev.first + rx to prev.second + tx
            }
            rx = 0L; tx = 0L
        }
        for (line in text.lineSequence()) {
            val uidMatch = Regex("""^\s*Uid:\s*(\d+)""").find(line)
            if (uidMatch != null) {
                flush()
                currentUid = uidMatch.groupValues[1].toIntOrNull()
                continue
            }
            if (currentUid != null) {
                Regex("""rxBytes=(\d+)""").find(line)?.let { rx += it.groupValues[1].toLong() }
                Regex("""txBytes=(\d+)""").find(line)?.let { tx += it.groupValues[1].toLong() }
            }
        }
        flush()
        return result
    }
}
```

- [ ] **Step 7: 跑三个测试 + 全量单测** — 全绿后 `assembleDebug`。

### Task 6: ShizukuController 全量扩展

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/shizuku/ShizukuController.kt`

**Interfaces:**
- Consumes: Task 3 接口、Task 5 的 `PathGuard`/`ProcNetParser`/`NetStatsParser`
- Produces: Shizuku 侧 12 个方法真实现

**约束**：包名校验正则 `^[a-zA-Z0-9._]+$`；URL 校验 `^https?://` + `PathGuard.assertSafeShellToken`；shell 参数单引号包裹 + `'\''` 转义；`content` 长度 ≤ 65536 字节（超限抛 IllegalArgumentException）。

- [ ] **Step 1: 实现** — 在 ShizukuController 内追加（全部 `withContext(Dispatchers.IO)` 包装）：

```kotlin
override suspend fun openApp(packageName: String): Unit = withContext(Dispatchers.IO) {
    require(packageName.matches(Regex("^[a-zA-Z0-9._]+$"))) { "非法包名: $packageName" }
    runChecked("monkey -p $packageName -c android.intent.category.LAUNCHER 1")
}

override suspend fun globalAction(action: String): Unit = withContext(Dispatchers.IO) {
    val cmd = when (action) {
        "notifications" -> "cmd statusbar expand-notifications"
        "quick_settings" -> "cmd statusbar expand-quicksettings"
        else -> throw IllegalArgumentException("未知全局动作: $action")
    }
    runChecked(cmd)
}

override suspend fun dismissKeyboard(): Unit = withContext(Dispatchers.IO) {
    runChecked("input keyevent 111")
}

override suspend fun closeApp(packageName: String): Unit = withContext(Dispatchers.IO) {
    require(packageName.matches(Regex("^[a-zA-Z0-9._]+$"))) { "非法包名: $packageName" }
    runChecked("am force-stop $packageName")
}
```

文件操作（注意 `guard(path)` = `PathGuard.resolve(path) ?: throw IllegalArgumentException("路径不在允许范围: $path")` + `PathGuard.assertSafeShellToken`；escape 用现有 `'${text.replace("'", "'\\''")}'` 模式）：

```kotlin
override suspend fun listFiles(path: String, recursive: Boolean): List<FileEntry> = withContext(Dispatchers.IO) {
    val safe = guard(path)
    val cmd = if (recursive) "find '$safe'" else "ls -la '$safe'"
    val result = shizuku.runShell(cmd)
    if (result.exitCode != 0) throw IllegalStateException("listFiles 失败: ${result.error}")
    parseLs(result.output)   // 私有纯函数：跳过 total 行与 . ..；解析 drwxrwx--x 8 u0_a123 u0_a123 4096 2026-08-15 10:00 name 行 → FileEntry
}

override suspend fun readFile(path: String, maxBytes: Int): FileRead = withContext(Dispatchers.IO) {
    val safe = guard(path)
    val result = shizuku.runShell("head -c ${maxBytes + 1} '$safe'")
    if (result.exitCode != 0) throw IllegalStateException("readFile 失败: ${result.error}")
    val bytes = result.output.encodeToByteArray()   // 输出为 UTF-8 文本；截断检测以字节计
    val truncated = bytes.size > maxBytes
    val body = if (truncated) String(bytes, 0, maxBytes, Charsets.UTF_8) else result.output
    FileRead(content = body, truncated = truncated, totalBytes = bytes.size.toLong())
}

override suspend fun writeFile(path: String, content: String, append: Boolean): Unit = withContext(Dispatchers.IO) {
    require(content.encodeToByteArray().size <= 65_536) { "内容超过 64KB 上限" }
    val safe = guard(path)
    val op = if (append) ">>" else ">"
    runChecked("mkdir -p '${safe.substringBeforeLast('/')}' && printf '%s' '${content.replace("'", "'\\''")}' $op '$safe'")
}

override suspend fun deleteFile(path: String): Unit = withContext(Dispatchers.IO) {
    val safe = guard(path)
    runChecked("[ -d '$safe' ] && rm -rf '$safe' || rm -f '$safe'")
}

override suspend fun downloadFile(url: String, destPath: String): Unit = withContext(Dispatchers.IO) {
    require(url.startsWith("http://") || url.startsWith("https://")) { "仅支持 http/https URL" }
    val safe = guard(destPath)
    PathGuard.assertSafeShellToken(url)
    runChecked("mkdir -p '${safe.substringBeforeLast('/')}' && wget -q -T 30 -O '$safe' '$url'")
}
```

手势与网络：

```kotlin
override suspend fun pinch(scale: Float, centerX: Int, centerY: Int, durationMs: Long): Unit = withContext(Dispatchers.IO) {
    require(scale > 0f && scale != 1f) { "scale 需为正数且不等于 1（<1 捏合，>1 张开）" }
    val spread = 300
    val from1x = centerX - spread; val from1y = centerY
    val from2x = centerX + spread; val from2y = centerY
    val to1x = centerX - (spread * scale).toInt(); val to2x = centerX + (spread * scale).toInt()
    runChecked("input swipe $from1x $from1y $to1x $centerY $durationMs & input swipe $from2x $from2y $to2x $centerY $durationMs; wait")
}

override suspend fun netUsage(): NetUsage = withContext(Dispatchers.IO) {
    val result = shizuku.runShell("dumpsys netstats --uid")
    if (result.exitCode != 0) throw IllegalStateException("dumpsys netstats 失败: ${result.error}")
    val perUid = NetStatsParser.parse(result.output)
    val uidToPkg = uidToPackageMap()
    val apps = perUid.mapNotNull { (uid, bytes) ->
        val pkg = uidToPkg[uid] ?: return@mapNotNull null
        AppNetUsage(pkg, bytes.first, bytes.second)
    }.sortedByDescending { it.rxBytes + it.txBytes }
    NetUsage(granted = false, apps = apps)
}

override suspend fun tcpConnections(): List<TcpConnection> = withContext(Dispatchers.IO) {
    val result = shizuku.runShell("cat /proc/net/tcp /proc/net/tcp6 2>/dev/null")
    ProcNetParser.parse(result.output)
}

private suspend fun uidToPackageMap(): Map<Int, String> = withContext(Dispatchers.IO) {
    val result = shizuku.runShell("pm list packages -U")
    result.output.lineSequence().mapNotNull { line ->
        val m = Regex("""package:(\S+)\s+uid:(\d+)""").find(line.trim()) ?: return@mapNotNull null
        m.groupValues[2].toIntOrNull()?.let { it to m.groupValues[1] }
    }.toMap()
}
```

`parseLs` 为同文件私有纯函数（JVM 可测但 Android 框架类文件不参与 JVM 单测——其正确性靠模拟器验证）。

- [ ] **Step 2: 构建 + 模拟器验证** — 装 APK、shizuku daemon 存活（`.agents/AGENTS.md` starter 法）：
  - MCP 调 `list_files {"path":"/sdcard/"}`、写读往返 `write_file`+`read_file` 于 `/sdcard/Download/mcp_test.txt`（中文内容验证 UTF-8）、`append_file`、白名单拒绝案例（`/system/etc/hosts` 报错）、`delete_file` 清理；
  - `list_tcp_connections` 返回数组；`get_network_usage`（shizuku 路径）返回 apps；
  - `pinch {"scale":0.5}` 于桌面无异常返回；`open_app`/`close_app`（对 `com.android.settings`）生效。
  - 任何「命令不存在/输出格式不符」问题：先 `adb shell` 下实测命令真实输出（仅排查用），再改实现；≥2 次未达预期则检索相似实现。

### Task 7: A 轮查询类工具 + 剪贴板 + 设备状态扩展 + 快照过滤

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/model/SnapshotFilter.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/NodeFinder.kt`（纯函数，JVM 可测）
- Create: `app/src/main/java/io/androidmcp/core/mcp/IdleWait.kt`（纯判定 + 协程循环）
- Create: `app/src/main/java/io/androidmcp/core/a11y/ClipboardBridge.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsQuery.kt`
- Modify: `app/src/main/java/io/androidmcp/core/mcp/DeviceStateBuilder.kt`
- Modify: `app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt`（`all()` 追加 `ToolsQuery.list`）
- Modify: `app/src/main/AndroidManifest.xml`（`ACCESS_NETWORK_STATE`）
- Modify: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`（take_snapshot 加过滤参数；get_device_state 描述不变）
- Test: `SnapshotFilterTest.kt`、`NodeFinderTest.kt`、`IdleWaitTest.kt`（新建三个）

**Interfaces:**
- Consumes: Task 2 的 `ToolKit`/`ToolsCore`、`ElementRegistry.findIn/lastPublishAt/latest`
- Produces: 工具 `find_nodes`, `get_node_details`, `wait_for_idle`, `get_clipboard`, `set_clipboard`；`SnapshotFilter.filter(snapshot, focusedOnly, depthLimit): Snapshot`；`NodeFinder.find(root, text, contentDesc, resourceId, limit): List<UiNode>`；`IdleWait.isIdle(nowMs, lastPublishAtMs, windowMs): Boolean`；`ClipboardBridge(serviceProvider)` 的 `readDirect()/readWithFocusRetry()/write(text)`

- [ ] **Step 1: SnapshotFilterTest（失败测试）** — 造三层树：root(0) → a(1) → b(2, focused=true)；断言：focusedOnly 输出 root→a→b 链且无其他分支；无 focused 节点时 root 为 null；depthLimit=1 时 b 无 children；depthLimit=0 不变。

- [ ] **Step 2: 实现 SnapshotFilter.kt**：

```kotlin
package io.androidmcp.core.model

object SnapshotFilter {
    fun filter(snapshot: Snapshot, focusedOnly: Boolean, depthLimit: Int): Snapshot {
        if (!focusedOnly && depthLimit <= 0) return snapshot
        val root = snapshot.root ?: return snapshot
        val newRoot = if (focusedOnly) focusedChain(root) else root
        return snapshot.copy(root = newRoot?.let { limitDepth(it, if (depthLimit > 0) depthLimit else Int.MAX_VALUE) })
    }

    /** 保留 根→focused 的路径（每层仅 focused 分支）+ focused 节点完整子树；无 focused 返回 null */
    fun focusedChain(node: UiNode): UiNode? {
        if (node.focused) return node
        for (child in node.children) {
            focusedChain(child)?.let { return node.copy(children = listOf(it), focused = true) }
        }
        return null
    }

    private fun limitDepth(node: UiNode, remaining: Int): UiNode =
        if (remaining <= 0) node.copy(children = emptyList())
        else node.copy(children = node.children.map { limitDepth(it, remaining - 1) })
}
```

- [ ] **Step 3: NodeFinderTest + 实现**（精确匹配 text/contentDesc/resourceId，三条件 AND；limit 默认 50）：

```kotlin
package io.androidmcp.core.mcp

object NodeFinder {
    fun find(
        root: io.androidmcp.core.model.UiNode?,
        text: String?, contentDesc: String?, resourceId: String?,
        limit: Int = 50,
    ): List<io.androidmcp.core.model.UiNode> {
        val out = ArrayList<io.androidmcp.core.model.UiNode>()
        fun walk(node: io.androidmcp.core.model.UiNode) {
            if (out.size >= limit) return
            if ((text == null || node.text == text) &&
                (contentDesc == null || node.contentDesc == contentDesc) &&
                (resourceId == null || node.resourceId == resourceId)
            ) out.add(node)
            node.children.forEach { walk(it) }
        }
        root?.let { walk(it) }
        return out
    }
}
```

- [ ] **Step 4: IdleWaitTest + 实现**：

```kotlin
package io.androidmcp.core.mcp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

object IdleWait {
    fun isIdle(nowMs: Long, lastPublishAtMs: Long, windowMs: Long): Boolean =
        lastPublishAtMs == 0L || nowMs - lastPublishAtMs >= windowMs

    /** 轮询直到事件静默 windowMs 或超时；返回 (idle, elapsedMs) */
    suspend fun wait(lastPublishAt: () -> Long, timeoutMs: Long, windowMs: Long): Pair<Boolean, Long> {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val now = System.currentTimeMillis()
            if (isIdle(now, lastPublishAt(), windowMs)) return true to (now - start)
            delay(50)
        }
        val now = System.currentTimeMillis()
        return (isIdle(now, lastPublishAt(), windowMs)) to (now - start)
    }
}
```

- [ ] **Step 5: ClipboardBridge.kt**（框架代码，模拟器验证）：

```kotlin
package io.androidmcp.core.a11y

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 剪贴板两段式读取：直读（有焦点/默认 IME 时有效）→ 可聚焦 overlay 窗口重试（cliprelay 方案） */
class ClipboardBridge(private val serviceProvider: () -> McpAccessibilityService?) {

    fun write(text: String) {
        val service = serviceProvider() ?: throw IllegalStateException("AccessibilityService 未连接")
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("mcp", text))
    }

    fun readDirect(): String? {
        val service = serviceProvider() ?: return null
        val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        return clip.itemAt(0)?.coerceToText(service)?.toString()
    }

    /** 返回 (text, source)：source ∈ direct / focus-window；读不到返回 (null, "denied-or-empty") */
    suspend fun read(): Pair<String?, String> = withContext(Dispatchers.Main.immediate) {
        val direct = readDirect()
        if (direct != null) return@withContext direct to "direct"
        readViaOverlay()
    }

    private suspend fun readViaOverlay(): Pair<String?, String> {
        val service = serviceProvider() ?: return null to "no-a11y"
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = View(service).apply {
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val params = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() and
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            wm.addView(view, params)
            view.requestFocus()
            delay(120)
            return (readDirect() ?: null to "focus-window")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null to "overlay-failed"
        } finally {
            runCatching { wm.removeView(view) }
        }
    }
}
```

（FLAG_ALT_FOCUSABLE_IM 标志值用法在模拟器验证阶段按实际行为修正——AOSP 标准行为，勿臆想。）

- [ ] **Step 6: ToolsQuery.kt** — 5 个工具定义（`operation = null`），execute 中经 `AndroidMcpApp.instance.container` 取 `registry`/`ClipboardBridge`。要点：
  - `find_nodes`：三条件至少一个（缺则 IllegalArgumentException），返回 `{"found":N,"nodes":[{id,text,contentDesc,resourceId,bounds,clickable}]}`（`NodeFinder` 结果裁剪）；
  - `get_node_details`：`registry.findNodeById` 或树查（复用 `ElementRegistry.findIn`），返回完整 UiNode JSON；
  - `wait_for_idle`：`IdleWait.wait(registry::lastPublishAt, timeoutMs, windowMs)` → `{"idle":bool,"elapsedMs":N}`；
  - `get_clipboard`：`ClipboardBridge.read()` → `{"text":..., "source":"direct|focus-window","note":"Android 10+ 后台读取限制；返回 null 可能是被拒或空剪贴板，可先聚焦输入框后重试"}`；
  - `set_clipboard`：`write(text)` → `{"ok":true}`。

- [ ] **Step 7: DeviceStateBuilder.kt 扩展**（每个字段 try/catch → null）：

```kotlin
put("battery", buildJson {
    try {
        val bm = app.getSystemService(android.content.Context.BATTERY_SERVICE) as android.os.BatteryManager
        val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_STATUS)
        put("level", level)
        put("charging", status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
            status == android.os.BatteryManager.BATTERY_STATUS_FULL)
    } catch (e: Exception) { put("level", null as Int?); put("charging", null as Boolean?) }
})
put("network", buildJson {
    try {
        val cm = app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val cap = cm.getNetworkCapabilities(cm.activeNetwork)
        put("connected", cap != null)
        put("transport", cap?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?.let { "wifi" }
            ?: cap?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)?.let { "cellular" }
            ?: "other")
    } catch (e: Exception) { put("connected", null as Boolean?); put("transport", null as String?) }
})
put("orientation", buildJson {
    try {
        val rotation = when (app.display?.rotation) {
            android.view.Surface.ROTATION_0 -> 0
            android.view.Surface.ROTATION_90 -> 90
            android.view.Surface.ROTATION_180 -> 180
            android.view.Surface.ROTATION_270 -> 270
            else -> null
        }
        val orient = app.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        put("value", if (orient) "portrait" else "landscape")
        put("rotationDegrees", rotation)
    } catch (e: Exception) { put("value", null as String?); put("rotationDegrees", null as Int?) }
})
```

- [ ] **Step 8: Manifest 加权限** — `<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />`。

- [ ] **Step 9: ToolsCore.take_snapshot 加过滤** — schema 加 `focusedOnly`/`depthLimit` 两个属性；execute 中 `router.snapshot(...)` 后包一层 `SnapshotFilter.filter(snap, focusedOnly ?: false, depthLimit ?: 0)`（`ToolsCore` 内引用 `SnapshotFilter`）。

- [ ] **Step 10: ToolDefinitions.all() 追加 `ToolsQuery.list`**。

- [ ] **Step 11: 全量单测 + 构建 + 模拟器 E2E** — 通过 MCP：`get_device_state` 三字段非 null（模拟器有值）；`take_snapshot {"focusedOnly":true}` 输出链式树；`set_clipboard` + `get_clipboard`（App 前台时 source=direct）；`find_nodes {"text":"设置"}` 有结果；`get_node_details` 取 id 返回全量。**验证后把 `ToolsQuery` 中 `get_clipboard` 的 note 文案与实测一致。**

### Task 8: 系统动作 + 手势工具定义

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/mcp/ScrollGeometry.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsSystem.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsGesture.kt`
- Modify: `app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt`（追加两个 list）
- Test: `app/src/test/java/io/androidmcp/core/mcp/ScrollGeometryTest.kt`

**Interfaces:**
- Consumes: Task 3 路由方法、Task 2 ToolKit
- Produces: 工具 `open_app`, `open_notifications`, `open_quick_settings`, `dismiss_keyboard`, `close_app`, `scroll`, `pinch`；`ScrollGeometry.compute(width, height, direction, ratio): ScrollPlan(x1,y1,x2,y2)`

- [ ] **Step 1: ScrollGeometryTest（失败测试）** — 屏幕 1080×2400、direction=up、ratio=0.6 → 起止点 y 差 1440 且方向向上（y1>y2）、x 居中 540；down/left/right 对称正确；非法 direction 抛 IllegalArgumentException。

- [ ] **Step 2: 实现 ScrollGeometry.kt**：

```kotlin
package io.androidmcp.core.mcp

data class ScrollPlan(val x1: Int, val y1: Int, val x2: Int, val y2: Int)

object ScrollGeometry {
    fun compute(width: Int, height: Int, direction: String, ratio: Float): ScrollPlan {
        val cx = width / 2
        val cy = height / 2
        val span = (height * ratio).toInt().coerceAtLeast(1)
        val hspan = (width * ratio).toInt().coerceAtLeast(1)
        return when (direction) {
            "up" -> ScrollPlan(cx, cy + span / 2, cx, cy - span / 2)
            "down" -> ScrollPlan(cx, cy - span / 2, cx, cy + span / 2)
            "left" -> ScrollPlan(cx + hspan / 2, cy, cx - hspan / 2, cy)
            "right" -> ScrollPlan(cx - hspan / 2, cy, cx + hspan / 2, cy)
            else -> throw IllegalArgumentException("direction 需为 up/down/left/right")
        }
    }
}
```

- [ ] **Step 3: ToolsSystem.kt** — 5 个工具：
  - `open_app`（OPEN_APP）：`package` 必填，正则校验后 `router.openApp`；
  - `open_notifications`/`open_quick_settings`（GLOBAL_ACTION）：`router.globalAction("notifications"/"quick_settings", forced)`；
  - `dismiss_keyboard`（DISMISS_KEYBOARD）：`router.dismissKeyboard()`；
  - `close_app`（CLOSE_APP）：`package` 必填 + 正则，描述注明"对 android-mcp 自身包名调用会杀死 MCP server（会话丢失、自动恢复）"；
  - 全部返回 `{"ok":true}`，异常走 McpToolController 统一错误包装。

- [ ] **Step 4: ToolsGesture.kt** — `scroll`（operation=SWIPE：屏幕尺寸取 `Resources.getSystem().displayMetrics`，`ScrollGeometry.compute` → `router.swipe`）+ `pinch`（PINCH：`router.pinch(scale, cx, cy, duration)`，cx/cy 默认屏幕中心，scale 校验 0.1..10）。

- [ ] **Step 5: ToolDefinitions.all() 追加 + 全量单测 + 构建 + 模拟器 E2E** — `open_app` 设置、`open_quick_settings` 展开后 `press back`、`scroll {"direction":"up"}` 于设置页滚动、`pinch {"scale":0.5}` 于桌面、`dismiss_keyboard` 在搜索框聚焦时收起键盘。

### Task 9: 文件 + 网络工具定义

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNetwork.kt`
- Modify: `app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt`（追加两个 list）

**Interfaces:**
- Consumes: Task 3 路由/控制器方法、Task 5 PathGuard
- Produces: 工具 `list_files`, `read_file`, `write_file`, `append_file`, `delete_file`, `download_file`, `get_network_usage`, `list_tcp_connections`

- [ ] **Step 1: ToolsFile.kt** — 6 个工具（FILE）。要点：
  - 工具层先 `PathGuard.resolve(path, allowPrefixes + context 私有目录)` 校验（私有目录 = `AndroidMcpApp.instance.container` 的 filesDir/cacheDir 前缀），不合法即抛 `"路径不在允许范围（/sdcard/、/storage/emulated/0/、/data/local/tmp/ 与 app 私有目录）"`；
  - 文件工具描述注明白名单与 `write_file` 64KB 上限、`read_file` 默认截断 64KB（`truncated` 标志）；
  - `download_file`：url 必填，destPath 默认 `/sdcard/Download/<url 尾部文件名>`（尾部非法字符过滤 `[^a-zA-Z0-9._-]`→`_`，空则 `download.bin`）；
  - 返回 `{"ok":true,...}` / `list_files` 返回 `{"entries":[...],"count":N}` / `read_file` 返回 `{"content":...,"truncated":bool}`。

- [ ] **Step 2: ToolsNetwork.kt** — 2 个工具（operation=null，恒注册）：
  - `get_network_usage`：级联——`AppOpsManager.checkOpNoThrow(OPSTR_GET_USAGE_STATS)` 有授权 → `NetworkStatsManager.querySummaryForDevice`（`INTERVAL_MONTHLY`，当前自然月）聚合 uid→pkg（`pm.getPackagesForUid`）；无授权 → `shizukuController.netUsage()`（Task 6，dumpsys 路径；若 SHIZUKU 矩阵未启用会抛 FeatureDisabledException → 捕获转友好错误）。返回 `{"granted":bool,"apps":[{package,rxBytes,txBytes}]}`，无授权且 shizuku 不可用时返回 `{"granted":false,"error":"需在设置中授予使用情况访问权限，或启用 Shizuku 通道"}`；
  - `list_tcp_connections`（NET_CONNECTIONS）：`router.tcpConnections()`，uid 用 `pm list packages --uid` 映射补包名（Task 6 已返回 uid，此处仅序列化），描述注明瞬时快照。

- [ ] **Step 3: 全量单测 + 构建 + 模拟器 E2E** — 文件写读/追加/删除往返（含中文）；`download_file` 用本机可访问的稳定 URL（如 `https://example.com/`）到 `/sdcard/Download/`；白名单拒绝（`/system/etc/hosts`）；`get_network_usage` 未授权路径返回 granted=false 且 fallback 有效；`list_tcp_connections` 返回数组。

### Task 10: 通知子系统（NLS + Shizuku 副通道 + 6 工具）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/notification/NotificationProvider.kt`
- Create: `app/src/main/java/io/androidmcp/core/notification/McpNotificationListenerService.kt`
- Create: `app/src/main/java/io/androidmcp/core/notification/NotificationDumpParser.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`
- Modify: `app/src/main/AndroidManifest.xml`（NLS 声明 + BIND 权限）
- Modify: `app/src/main/java/io/androidmcp/core/di/AppContainer.kt`（装配 provider）
- Modify: `app/src/main/java/io/androidmcp/ui/matrix/MatrixScreen.kt`（NOTIFICATIONS 特殊行）
- Modify: `app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt`（追加 list）
- Test: `app/src/test/java/io/androidmcp/core/notification/NotificationDumpParserTest.kt`

**Interfaces:**
- Consumes: Task 1 的 NOTIFICATIONS 枚举、Task 2 拆分
- Produces: `NotificationProvider`（`listenerGranted: StateFlow<Boolean>`、`markListener(granted: Boolean)`、`active(): List<McpNotification>`、`open/dismiss/snooze/action/reply`）；`McpNotification(id, packageName, appLabel, title, text, postTime, canReply, actions)`；`NotificationDumpParser.parseList(text): List<RawNotificationKey>`、`parseGet(text): ParsedNotification`；工具 `notification_list/open/dismiss/snooze/action/reply`

**核心实现要点**（AOSP 语义，参考 danielealbano 六工具与 C 轮归档 `.agents/research/2026-08-16-c-round-feasibility.md` 第一节）：

- [ ] **Step 1: 纯逻辑先行（TDD）** — `NotificationDumpParserTest`：
  - fixture 1（list 输出行）：`NotificationRecord(0x07a36d82314ab2): pkg=com.example.user UserHandle{0} id=7 tag=null key=0|com.example.user|7|null|10123: Notification(channel=chat ...)` → 断言 key/`0|com.example.user|7|null|10123`、pkg、id；
  - fixture 2（get 输出含 extras）：`... extras=Bundle[{android.title=String (你好), android.text=String (消息内容), android.bigText=String (长文本)}]` → 断言 title/text 提取；
  - 解析失败行跳过不抛。

- [ ] **Step 2: 实现 NotificationDumpParser.kt** — list 行正则 `NotificationRecord\(0x[0-9a-f]+\): pkg=(\S+) UserHandle\{\d+\} id=(\d+) tag=(\S+) key=(\S+): Notification\(`；get 内容正则 `android\.(title|text|bigText)=\S+ \(([^)]*)\)`（取第一个 title/text；`(?:^|\s)` 边界防误匹配，参照既有 uiautomator 解析约定）。

- [ ] **Step 3: NotificationProvider.kt**（框架代码）：
  - `listenerGranted: MutableStateFlow<Boolean>`，由 NLS `onListenerConnected/onListenerDisconnected` 更新；
  - `active()`：NLS `activeNotifications`（`StatusBarNotification[]`）→ `McpNotification`；id = `sha256(key).substring(0, 6)`（十六进制）；
  - `open(id)`：按 id 反查 sbn → `contentIntent.send()`，API 34+ 附 `ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()`；
  - `dismiss(id)`：`cancelNotification(key)`；`snooze(id, ms)`：`snoozeNotification(key, ms)`；
  - `action(id, index)`：`sbn.notification.actions[index].actionIntent.send()`（同 BAL options）；`reply(id, text)`：`RemoteInput` 组装 `addResultsToIntent` 后 send；
  - 未授权时 `active()` 返回空 + 状态标记（工具层据此走 shizuku 副通道）。

- [ ] **Step 4: McpNotificationListenerService.kt** — Manifest 声明：

```xml
<service
    android:name=".core.notification.McpNotificationListenerService"
    android:exported="false"
    android:label="Android MCP 通知访问"
    android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
    <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
    </intent-filter>
    <meta-data
        android:name="android.service.notification.default_filter_types"
        android:value="conversations|alerting|ongoing|silent" />
</service>
```

（`META_DATA_DEFAULT_AUTOBIND` 可用可不用，保持与参考实现一致的最小声明；`onListenerConnected` 时 `AndroidMcpApp.instance.container.notificationProvider.markListener(true)`，`onNotificationPosted/Removed` 更新内存列表。）

- [ ] **Step 5: 6 工具（ToolsNotification.kt，operation=NOTIFICATIONS）** — 注册条件在 `McpToolController.syncTools`（T11 或本任务同步改）：`NOTIFICATIONS` 特殊判定 `notificationProvider.listenerGranted.value || settings.hasAnyChannel(Operation.NOTIFICATIONS)`。工具执行：
  - `notification_list`：NLS 主（未授权则 shizuku `cmd notification list` + 逐条 `cmd notification get` 解析合并，key 去重）；结果按 postTime 倒序；
  - 其余 5 个：NLS 已授权走 provider；未授权走 shizuku 路径——open/dismiss/action/reply 报 `"副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"`，snooze 走 `cmd notification snooze <key> <ms>`（若可用）；
  - 通知内容**不写入 AppLogger**（脱敏铁律）。

- [ ] **Step 6: MatrixScreen 特殊行** — `Operation.NOTIFICATIONS` 行：a11y 列 Checkbox `checked=listenerGranted, enabled=false`；该列 Row 外包裹 `clickable { onNavigateToNotificationAccess() }`（跳 `ACTION_NOTIFICATION_LISTENER_SETTINGS`）；shizuku 列维持标准开关。需要新回调参数 `onNavigateToNotificationAccess: () -> Unit`（MainScreen 接线处一并改）。

- [ ] **Step 7: 全量单测 + 构建 + 模拟器 E2E** —
  - `adb shell cmd notification post -t "测试标题" --message "测试内容" tag1`（Android 12+ `cmd notification post` 支持？若模拟器不支持改用 `am broadcast` 或先装一个测试通知 app；按实测选择，**记录实际手段**）；
  - 未授权时：`notification_list` 走 shizuku 副通道能读到刚 post 的通知（`cmd notification list/get` 实测硬验证）；
  - 授权后（`adb shell cmd notification allow_listener io.androidmcp.app/io.androidmcp.core.notification.McpNotificationListenerService`）：`notification_list` 含 NLS 数据、`dismiss` 生效、`open` 拉起对应 app；
  - 矩阵特殊行灰显+跳转正常。

### Task 11: 可观测性：会话数 / SSE 连接数 / 会话上限 + 设置子页

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/mcp/McpToolController.kt`（sessionCount StateFlow + UiTicker 订阅）
- Modify: `app/src/main/java/io/androidmcp/core/mcp/McpHttpServer.kt`（SSE 计数 + 429 拦截）
- Modify: `app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt`（maxSessions）
- Create: `app/src/main/java/io/androidmcp/ui/settings/ObservabilityScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/settings/SettingsScreen.kt`（入口 ListItem + 子页状态）
- Modify: `app/src/main/java/io/androidmcp/ui/MainScreen.kt`（子页状态提升，参照 showTickerDebug 模式）

**Interfaces:**
- Produces: `McpToolController.sessionCount: StateFlow<Int>`；`McpHttpServer.sseConnectionCount: StateFlow<Int>`；`SettingsRepository.maxSessions: Flow<Int>` + `setMaxSessions(Int)`

- [ ] **Step 1: SettingsRepository** — `MAX_SESSIONS` key（intPreferencesKey，默认 8），读值 `.coerceIn(1, 32)` + `.distinctUntilChanged()`；`setMaxSessions(v)` 同样 coerce。

- [ ] **Step 2: McpToolController** — init 中注册：

```kotlin
private val _sessionCount = MutableStateFlow(0)
val sessionCount: StateFlow<Int> = _sessionCount.asStateFlow()

init {
    UiTicker.register("mcp-session-count", 200) {  // 2s
        _sessionCount.value = server.sessions.size
    }
}
```

- [ ] **Step 3: McpHttpServer** —
  - `private val sseConnections = AtomicInteger(0)` + `val sseConnectionCount: StateFlow<Int>`（经 UiTicker 订阅者 200 ticks 同步到 StateFlow，与 sessionCount 同模式）；
  - `module()` 的 intercept（Setup 阶段，在现有 auth 拦截之后追加）：

```kotlin
intercept(ApplicationCallPipeline.Setup) {
    val isMcp = call.request.path() == "/mcp"
    if (!isMcp) return@intercept
    if (call.isHandled) return@intercept

    // 会话上限：新会话（无 Mcp-Session-Id 头）且已满 → 429
    if (call.request.httpMethod == HttpMethod.Post &&
        call.request.header("Mcp-Session-Id") == null &&
        toolController.server.sessions.size >= sessionLimit()
    ) {
        call.respond(HttpStatusCode.TooManyRequests, """{"error":"session limit reached"}""")
        return@intercept
    }

    // SSE 流计数：GET /mcp 建立流到响应结束
    if (call.request.httpMethod == HttpMethod.Get) {
        sseConnections.incrementAndGet()
        try {
            proceed()
        } finally {
            sseConnections.decrementAndGet()
        }
    } else {
        proceed()
    }
}

private suspend fun sessionLimit(): Int = settings.maxSessions.first()
```

  注意：`proceed()` 在拦截器内手动调用后 RoutingNode 正常继续（现有 401 拦截已验证该模式，勿加 `finish()`）。

- [ ] **Step 4: ObservabilityScreen.kt** — MD3 子页（CenterAlignedTopAppBar + 返回，参照 `TickerDebugScreen` 结构）：两个只读统计行（`collectAsStateWithLifecycle`）+「会话上限」选择行（SegmentedButtons：1/2/4/8/16/32）+ 说明文案（"会话无 TTL：server 重启后旧会话失效"）。`semantics(mergeDescendants = true)` 记得加（LazyColumn/Column 均按规范）。

- [ ] **Step 5: SettingsScreen + MainScreen 接线** — 新增 `showObservability`/`onShowObservabilityChange` 参数透传；设置页「调试」区下方加「可观测性」ListItem 入口（ChevronRight，参照关于入口）。

- [ ] **Step 6: 全量单测 + 构建 + 模拟器 E2E** —
  - 设置子页显示会话数（连接 mcp.py 后变 1）、SSE 连接数（mcp.py 会话建立后可见 ≥1，`MCP_RAW=1` 观察）；
  - 上限改 1 后用第二个 `scripts/mcp.py` 实例（不同工作目录或直接 curl initialize）验证 429；
  - 已有会话在超限后仍可正常调用（Mcp-Session-Id 续用）。

### Task 12: WatchDog

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/watchdog/WatchDogPolicy.kt`
- Create: `app/src/main/java/io/androidmcp/core/watchdog/WatchDog.kt`
- Modify: `app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt`（watchdogRestart）
- Modify: `app/src/main/java/io/androidmcp/core/di/AppContainer.kt`（装配 + 重启回调）
- Modify: `app/src/main/java/io/androidmcp/ui/settings/TickerDebugScreen.kt`（WatchDog 状态区 + 拉起开关）
- Test: `app/src/test/java/io/androidmcp/core/watchdog/WatchDogPolicyTest.kt`

**Interfaces:**
- Produces: `WatchDogPolicy.evaluate(metrics, currentTick): Verdict(stalled: Boolean, stalledSubscribers: List<String>, reason: String)`；`WatchDog`（`stalled: StateFlow<Boolean>`、`stallCount: StateFlow<Int>`）

- [ ] **Step 1: WatchDogPolicyTest（失败测试）** — 构造 `SubscriberMetrics`（lastRunTick 落后 600 ticks）→ `stalled=true` 且含该 id；全部订阅者新鲜 → `stalled=false`；无订阅者 → `stalled=false`；`lastRunTick=0`（未跑过）不计入。

- [ ] **Step 2: 实现 WatchDogPolicy.kt**：

```kotlin
package io.androidmcp.core.watchdog

import io.androidmcp.core.tick.SubscriberMetrics

data class Verdict(
    val stalled: Boolean,
    val stalledSubscribers: List<String>,
    val reason: String,
)

class WatchDogPolicy(
    private val stallTicks: Long = 500,   // 100Hz 下 = 5s
) {
    fun evaluate(metrics: Map<String, SubscriberMetrics>, currentTick: Long): Verdict {
        val stalled = metrics.filter { (_, m) ->
            m.lastRunTick > 0 && currentTick - m.lastRunTick > stallTicks
        }
        return if (stalled.isEmpty()) Verdict(false, emptyList(), "")
        else Verdict(true, stalled.keys.sorted(), "subscribers stalled > ${stallTicks / 100}s: ${stalled.keys}")
    }
}
```

- [ ] **Step 3: 实现 WatchDog.kt** — UiTicker 订阅者（1000 ticks = 10s）：

```kotlin
package io.androidmcp.core.watchdog

class WatchDog(
    private val policy: WatchDogPolicy = WatchDogPolicy(),
    private val restartEnabled: suspend () -> Boolean = { false },
    private val onRestart: suspend (() -> Unit)? = null,
) {
    private val _stalled = MutableStateFlow(false)
    val stalled = _stalled.asStateFlow()
    private val _stallCount = MutableStateFlow(0)
    val stallCount = _stallCount.asStateFlow()

    private var consecutiveStalled = 0

    suspend fun tick(currentTick: Long) {
        val verdict = policy.evaluate(UiTicker.metrics.value, currentTick)
        if (verdict.stalled) {
            consecutiveStalled++
            if (consecutiveStalled == 1 || consecutiveStalled % 6 == 0) {
                AppLogger.log("ERROR", "WatchDog", "stall detected (${consecutiveStalled}): ${verdict.reason}")
            }
            if (consecutiveStalled >= 3 && restartEnabled() && onRestart != null) {
                AppLogger.log("WARN", "WatchDog", "restarting server after $consecutiveStalled consecutive stalls")
                onRestart()
                consecutiveStalled = 0
            }
            _stalled.value = true
            _stallCount.value++
        } else {
            consecutiveStalled = 0
            _stalled.value = false
        }
    }
}
```

（`currentTick` 由订阅者 block 的 `tickIndex` 参数传入；注册在 AppContainer。）

- [ ] **Step 4: SettingsRepository** — `WATCHDOG_RESTART` bool key 默认 false，`watchdogRestart: Flow<Boolean>` + `setWatchdogRestart`。

- [ ] **Step 5: AppContainer 装配**：

```kotlin
val watchdog = WatchDog(
    restartEnabled = { settings.watchdogRestart.first() },
    onRestart = {
        if (httpServer.running.value) {
            httpServer.stop()
            httpServer.start()
        }
    },
)
// companion 或构造参数注入 UiTicker 注册：
init { UiTicker.register("watchdog", 1000) { tick -> watchdog.tick(tick) } }
```

- [ ] **Step 6: TickerDebugScreen 加 WatchDog 区** — 状态行（失速/正常 + 连续计数）+「失速自动重启 MCP server」开关（红字安全注释：重启会丢会话）；`stalled`/`stallCount` collect。

- [ ] **Step 7: 全量单测 + 构建 + 模拟器验证** — 调试页可见 WatchDog 状态「正常」；开关可切换并持久化。

### Task 13: 文档收尾

**Files:**
- Modify: `README.md`（特性/工具清单：37 工具分类表、通知授权引导段落、可观测性子页说明）
- Modify: `AGENTS.md`（「v1.1 已完成」追加本轮；剩余目标勾销 MCP 技能扩展/可观测性/功能三项；技术约定补通知/剪贴板/文件白名单要点）
- Modify: `docs/UI-GUIDELINES.md`（如需：矩阵灰显规则、可观测性子页条目）

**约束**：提交前必检清单全过（见本地 `.agents/AGENTS.md`「提交前必检清单」一节：路径中性/无密钥/身份统一/产物不入库）；无 token/密钥；commit message 中性 `类型: 简述`。

- [ ] **Step 1: README 更新** — 特性列表补 26 工具与可观测性；工具表按 3.1–3.7 分类；通知授权步骤（含 Android 13+ 受限设置提示）；会话上限/指纹/二维码段落保持原样。
- [ ] **Step 2: AGENTS.md 更新** — 已完成清单、剩余目标勾销、技术约定新增条目（通知脱敏、路径白名单、AOSP 为准）。
- [ ] **Step 3: 全量最终验证** — `./gradlew :app:testDebugUnitTest` + `assembleDebug`；`scripts/mcp.py tools/list` 计数 37；提交前必检清单逐项过。

---

## 任务依赖与顺序

```
T1 → T2 → T3 → T4（可并行 T5）→ T6 → T7 → T8 → T9 → T10 → T11 → T12 → T13
```

串行为主（ToolDefinitions 聚合点与 MatrixScreen 存在先后编辑）；T4 与 T5 无文件重叠可并行。**每个任务完成后：独立验收子代理验证（单测/构建/锚点 grep/模拟器 MCP 验证）→ 通过 → 主 agent commit → 派下一任务。**
