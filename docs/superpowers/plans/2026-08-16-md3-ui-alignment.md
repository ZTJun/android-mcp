# MD3 UI 全量对齐实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 按 M3 baseline 规范（material3 1.4.0）全量对齐 App UI：版本基线升级、逐页修补、图标统一、日志页重设计、Tab 重命名、系统导航栏染色修复、可配置过渡动画。

**Architecture:** 纯 UI 层改造，无业务逻辑变更。依赖升级（BOM 2025.08.01 + material3 1.4.0）先行，随后按页面逐个对齐（组件/文案/布局），最后文档与全量回归。测试策略：本仓库 Android 框架类不引入 Robolectric（AGENTS.md），UI 改动验证 = 构建 + JVM 单测回归 + 模拟器视觉/像素验证。

**Tech Stack:** Kotlin 2.4.0 / Compose BOM 2025.08.01 / material3 1.4.0 / AGP 8.7.3（均不动）

**Spec:** `docs/superpowers/specs/2026-08-16-md3-ui-alignment-design.md`

## Global Constraints

- `composeBom` → `2025.08.01`；`material3` 显式 `1.4.0`（覆盖 BOM 的 1.3.2）；`material-icons-core` 移除
- 改 `libs.versions.toml` 后必须全量 `clean` 再构建（AGENTS.md 铁律）
- compileSdk 35 / AGP 8.7.3 / Gradle 8.10.2 / Kotlin 2.4.0 一律不动
- UI 文案遵循 M3 设置规范：标签用名词、说明以动词开头（「开启后：…」句式）
- 保留既有约定：`collectAsState(initial=...)`、LazyColumn 唯一键、`semantics(mergeDescendants=true)`、error 红字、页面契约 `(app: AppContainer, modifier: Modifier) -> Unit`
- 图标统一 outlined 风格；Back/ChevronRight 必须保 RTL（`android:autoMirrored="true"`）
- 官方 XML 图标必须剥掉 `android:tint` 行（Compose 无法解析 MDC 主题属性）
- 新设置键必须 `distinctUntilChanged`
- 每次改动后跑 `./gradlew :app:assembleDebug`（快验证）与 `:app:testDebugUnitTest`（回归）

---

### Task 1: 依赖升级 + 自封装 FilledCard 容器色对齐官方 token

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/src/main/java/io/androidmcp/ui/components/FilledCard.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt`、`app/src/main/java/io/androidmcp/ui/device/DeviceScreen.kt`、`app/src/main/java/io/androidmcp/ui/features/FeaturesScreen.kt`（如需）

**Interfaces:**
- Consumes: 无（第一个任务）
- Produces: 官方 material3 1.4.0；自封装 FilledCard 容器色 = `surfaceContainerHighest`（AAR 实证 FilledCardTokens.ContainerColor=SurfaceContainerHighest）；后续任务沿用

> API 实证：material3 1.4.0 **无** FilledCard/InlineAlert 组件（1.5.0 才有），CardDefaults 无 filledCardColors——自封装必须保留，不可删除。

- [ ] **Step 1: 修改 libs.versions.toml**

```toml
[versions]
composeBom = "2025.08.01"

[libraries]
compose-material3 = { group = "androidx.compose.material3", name = "material3", version = "1.4.0" }
# 删除 compose-material-icons-core 行（本任务可先留，Task 3 移除）
```

- [ ] **Step 2: 自封装 FilledCard 容器色对齐官方 token**

`FilledCard.kt` 中：

```kotlin
colors: CardColors = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
),
```

（surfaceVariant → surfaceContainerHighest，官方 FilledCardTokens 实证值；暗色下容器色会略深，属对齐预期）

- [ ] **Step 3: 全量 clean + 构建定位编译错误**

Run: `./gradlew clean :app:assembleDebug`
Expected: BUILD SUCCESSFUL；若有 material3 1.3→1.4 API 差异报错（SegmentedButton/LinearProgressIndicator 等按实证应兼容），以 IDE 提示就地修正

- [ ] **Step 4: 构建 + 单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL，112 单测通过

- [ ] **Step 5: 提交**

```bash
git add gradle/libs.versions.toml app/src/main/java/io/androidmcp/ui/components/FilledCard.kt
git commit -m "build: BOM 2025.08.01 + material3 1.4.0，FilledCard 容器色对齐官方 token"
```

---

### Task 2: A6 系统导航栏染色修复

**Files:**
- Modify: `app/src/main/java/io/androidmcp/MainActivity.kt`

**Interfaces:**
- Consumes: 无
- Produces: 系统导航栏区域显示 NavigationBar 容器色（动态 surfaceContainer），消除默认 20% 黑纱

- [ ] **Step 1: 修改 enableEdgeToEdge**

```kotlin
import androidx.activity.SystemBarStyle

override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
        navigationBarStyle = SystemBarStyle.auto(
            lightScrim = android.graphics.Color.TRANSPARENT,
            darkScrim = android.graphics.Color.TRANSPARENT,
        ),
    )
    // 关键：API 29+ 下 auto() 强制开启系统导航栏对比 scrim（androidx.activity 1.9.3 字节码实证），
    // 必须显式关闭才能让系统导航栏区显示 App NavigationBar 容器色
    window.setNavigationBarContrastEnforced(false)
    ...
}
```

- [ ] **Step 2: 构建安装**

Run: `./gradlew :app:assembleDebug` 且 `adb install -r app/build/outputs/apk/debug/app-universal-debug.apk`
Expected: 安装成功

- [ ] **Step 3: 像素验证（系统导航栏区 == NavigationBar 容器色）**

Run: `adb exec-out screencap -p > /tmp/shot.png`，用临时 Java 采样工具（见 Task 2 验证脚本）采样 `x=4-16, y=2840-2960` 与 `x=4-16, y=2700-2820`
Expected: 两区域 avgRGB 一致（修复前系统栏区被 20% 黑纱压暗：(31,31,35)→(26,29,33)）

验证脚本（临时文件，不入库）：`PixelSample.java` 采样区域平均色（ImageIO + getRGB），用法：

```java
// 编译：javac PixelSample.java
// 运行：java PixelSample <png> <x1> <y1> <x2> <y2>  输出区域平均 RGB
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

public class PixelSample {
    public static void main(String[] args) throws Exception {
        BufferedImage img = ImageIO.read(new File(args[0]));
        int x1 = Integer.parseInt(args[1]), y1 = Integer.parseInt(args[2]);
        int x2 = Integer.parseInt(args[3]), y2 = Integer.parseInt(args[4]);
        long r = 0, g = 0, b = 0; int n = 0;
        for (int y = y1; y < y2; y += 4) for (int x = x1; x < x2; x += 4) {
            int c = img.getRGB(x, y);
            r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF; n++;
        }
        System.out.printf("region=%d,%d-%d,%d avgRGB=(%d,%d,%d)%n", x1, y1, x2, y2, r / n, g / n, b / n);
    }
}
```

- [ ] **Step 4: 提交**

```bash
git add app/src/main/java/io/androidmcp/MainActivity.kt
git commit -m "fix: 系统导航栏透明（enableEdgeToEdge 去掉默认黑纱 scrim），与主题同步染色"
```

---

### Task 3: A4 图标统一 outlined

**Files:**
- Create: `app/src/main/res/drawable/ic_settings.xml`、`ic_info.xml`、`ic_refresh.xml`、`ic_lock.xml`、`ic_build.xml`、`ic_arrow_back.xml`、`ic_chevron_right.xml`
- Modify: `app/src/main/java/io/androidmcp/ui/icon/McpIcons.kt`
- Modify: `gradle/libs.versions.toml`（移除 material-icons-core 依赖行，若 Task 1 未移除）
- Modify: `app/src/main/java/io/androidmcp/ui/MainScreen.kt`、`ServerScreen.kt`、`FeaturesScreen.kt`、`TickerDebugScreen.kt`、`LogsScreen.kt`（若 import material-icons 或使用 ImageVector 类型）

**Interfaces:**
- Consumes: 官方 FilledCard（Task 1）
- Produces: `McpIcons.SettingsTab/InfoTab/Refresh/Lock/Build/Back/ChevronRight` 全部变为 `Painter @Composable get() = painterResource(R.drawable.ic_xxx)`；MainScreen 的 `Tab.vectorIcon` 分支删除（全部 painter）

- [ ] **Step 1: 拉取 7 个 Material Symbols outlined XML**

```bash
base="https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android"
for n in settings info refresh lock build arrow_back chevron_right; do
  curl -sSL "$base/$n/materialsymbolsoutlined/${n}_24px.xml" -o "app/src/main/res/drawable/ic_${n}.xml"
done
```

每个文件：删除 `android:tint="?attr/colorControlNormal"` 行；`<vector ... >` 根元素加 `android:autoMirrored="true"`（仅 ic_arrow_back、ic_chevron_right）。检查文件内是否还有其它 `?attr/` 引用，有则一并删除。

- [ ] **Step 2: 改写 McpIcons**

```kotlin
object McpIcons {
    // ---- 统一 outlined（Material Symbols 24dp 手工 vector）----
    val SettingsTab: Painter @Composable get() = painterResource(R.drawable.ic_settings)
    val InfoTab: Painter @Composable get() = painterResource(R.drawable.ic_info)
    val Refresh: Painter @Composable get() = painterResource(R.drawable.ic_refresh)
    val Lock: Painter @Composable get() = painterResource(R.drawable.ic_lock)
    val Build: Painter @Composable get() = painterResource(R.drawable.ic_build)
    val Back: Painter @Composable get() = painterResource(R.drawable.ic_arrow_back)
    val ChevronRight: Painter @Composable get() = painterResource(R.drawable.ic_chevron_right)
    val ServerTab: Painter @Composable get() = painterResource(R.drawable.ic_storage)
    val DeviceTab: Painter @Composable get() = painterResource(R.drawable.ic_smartphone)
    val LogsTab: Painter @Composable get() = painterResource(R.drawable.ic_terminal)
    val QrCode: Painter @Composable get() = painterResource(R.drawable.ic_qr_code_2)
    val Speed: Painter @Composable get() = painterResource(R.drawable.ic_speed)
}
```

删除全部 material-icons import（`androidx.compose.material.icons.*`）。

- [ ] **Step 3: 修正调用点**

MainScreen：`Tab` 类删除 `vectorIcon` 字段与分支，`tabs` 全部用 `painterIcon = { McpIcons.Xxx }`。其余文件：`Icon(imageVector = ...)` → `Icon(painter = ...)`（或直接 `Icon(McpIcons.Xxx, ...)`，Icon 有 Painter 重载）。删 `ImageVector` import。

- [ ] **Step 4: 移除 icons-core 依赖**

`gradle/libs.versions.toml` 删除 `compose-material-icons-core` 行与 `app/build.gradle.kts` 中 `implementation(libs.compose.material.icons.core)`。

- [ ] **Step 5: 构建 + 单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL；RTL 检查：TickerDebugScreen 返回箭头与 FeaturesScreen 右箭头方向正确（模拟器验证）

- [ ] **Step 6: 提交**

```bash
git add app/src/main/res/drawable/ic_*.xml app/src/main/java/io/androidmcp/ui/icon/McpIcons.kt app/src/main/java/io/androidmcp/ui gradle/libs.versions.toml app/build.gradle.kts
git commit -m "feat: 图标统一 outlined（Material Symbols XML），移除 material-icons-core 依赖"
```

---

### Task 4: D3 Tab 重命名 + Server 页文案（D2 部分）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/MainScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt`

**Interfaces:**
- Consumes: 官方 FilledCard（Task 1）、全部 Painter 图标（Task 3）
- Produces: Tab 0 标签 "MCP"；Server 页文案「监听信息」→「监听地址」、「重新生成」→「重新生成令牌」

- [ ] **Step 1: MainScreen Tab 重命名**

```kotlin
private val tabs = listOf(
    Tab("MCP", painterIcon = { McpIcons.ServerTab }),
    ...
)
```

- [ ] **Step 2: ServerScreen 文案**

- `Text("监听信息", ...)` → `Text("监听地址", ...)`
- `Text("重新生成")` → `Text("重新生成令牌")`
- 卡内「MCP Server」保留（产品名）

- [ ] **Step 3: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: 提交**

```bash
git add app/src/main/java/io/androidmcp/ui/MainScreen.kt app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt
git commit -m "feat: Server Tab 重命名为 MCP + Server 页选项文案名词化"
```

---

### Task 5: A1 DeviceScreen 嵌套卡修复 + 文案

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/device/DeviceScreen.kt`

**Interfaces:**
- Consumes: 官方 material3 1.4.0（Task 1）
- Produces: a11y 断连提示改为 Surface 内联提示条（errorContainer、medium 圆角、clickable）；「当前前台」→「当前应用」

> 说明：material3 1.4.0 无 InlineAlert 组件（1.5.0 才有），用 Surface 自绘内联提示条（M3 语义：内容容器而非卡片，无嵌套层级）。

- [ ] **Step 1: 替换嵌套卡为 Surface 内联提示条**

删除 `FilledCard(...).clickable { ... errorContainer ... }` 嵌套块（约第 112-127 行），替换为：

```kotlin
if (a11yGuidance) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Text(
            "辅助功能已断开（系统仍显示已开启），点击重新开启",
            modifier = Modifier.padding(16.dp),
        )
    }
}
```

import：`androidx.compose.material3.Surface`（若未引入）；删除不再使用的 `CardDefaults` import（若无其他使用）。

- [ ] **Step 2: 文案**

`Text("当前前台", ...)` → `Text("当前应用", ...)`

- [ ] **Step 3: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL（若 InlineAlert API 签名与 1.4.0 有出入，以 IDE 提示为准调整参数）

- [ ] **Step 4: 提交**

```bash
git add app/src/main/java/io/androidmcp/ui/device/DeviceScreen.kt
git commit -m "feat: a11y 断连提示改用 InlineAlert（消除卡片嵌套）+ 文案规范"
```

---

### Task 6: A2 功能矩阵去卡 + 动画开关 + 文案

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/features/FeaturesScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/MainScreen.kt`（动画开关读取——本任务只加设置键与外观行，动画接入在 Task 8）

**Interfaces:**
- Consumes: 官方 FilledCard（Task 1）
- Produces: `SettingsRepository.uiAnimations: Flow<Boolean>`（键 `ui_animations`，默认 false）与 `setUiAnimations(Boolean)`；功能矩阵无卡化

- [ ] **Step 1: SettingsRepository 新键**

```kotlin
// Keys object 内
val UI_ANIMATIONS = booleanPreferencesKey("ui_animations")

// 属性（与其他设置一致，distinctUntilChanged）
val uiAnimations: Flow<Boolean> =
    context.dataStore.data.map { it[Keys.UI_ANIMATIONS] ?: false }.distinctUntilChanged()

// 方法
suspend fun setUiAnimations(enabled: Boolean) {
    context.dataStore.edit { it[Keys.UI_ANIMATIONS] = enabled }
}
```

- [ ] **Step 2: 功能矩阵去卡**

删除 `items(Operation.entries)` 中的 FilledCard 包裹，改为：

```kotlin
items(Operation.entries) { op ->
    val enabled = matrix[op] ?: emptySet()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            operationLabels[op] ?: op.name,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Checkbox(
            checked = Channel.ACCESSIBILITY in enabled,
            onCheckedChange = { checked ->
                scope.launch {
                    app.settings.setEnabled(op, Channel.ACCESSIBILITY, checked)
                    AppLogger.log("INFO", "Features", "${op.name} a11y=$checked")
                }
            },
            modifier = Modifier.width(72.dp),
        )
        Checkbox(
            checked = Channel.SHIZUKU in enabled,
            onCheckedChange = { checked ->
                scope.launch {
                    app.settings.setEnabled(op, Channel.SHIZUKU, checked)
                    AppLogger.log("INFO", "Features", "${op.name} shizuku=$checked")
                }
            },
            modifier = Modifier.width(72.dp),
        )
    }
}
```

表头同步改为固定列宽对齐（删除硬编码 padding）：

```kotlin
item {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("功能", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Text("a11y", Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
        Text("shizuku", Modifier.width(72.dp), style = MaterialTheme.typography.labelLarge)
    }
}
```

- [ ] **Step 3: 外观 Section 加动画开关**

AppearanceRow 内动态取色 ListItem 之后追加：

```kotlin
val uiAnimations by app.settings.uiAnimations.collectAsStateWithLifecycle(initialValue = false)
ListItem(
    headlineContent = { Text("界面过渡动画") },
    supportingContent = { Text("开启后：切换页面时显示淡入淡出动画") },
    trailingContent = {
        Switch(
            checked = uiAnimations,
            onCheckedChange = { want ->
                scope.launch {
                    app.settings.setUiAnimations(want)
                    AppLogger.log("INFO", "Features", "ui animations=$want")
                }
            },
        )
    },
)
```

- [ ] **Step 4: 文案「免 token」→「免令牌验证」**

- [ ] **Step 5: 构建 + 单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: 提交**

```bash
git add app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt app/src/main/java/io/androidmcp/ui/features/FeaturesScreen.kt
git commit -m "feat: 功能矩阵去卡片化 + 外观新增界面过渡动画开关 + 免令牌验证文案"
```

---

### Task 7: D1 日志页重设计

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/logs/LogsScreen.kt`

**Interfaces:**
- Consumes: 自封装 `io.androidmcp.ui.components.FilledCard`（Task 1 保留，容器色 surfaceContainerHighest）
- Produces: 日志页三段结构（服务开关行 + 端点卡 + 显示设置卡 + 列表）；行数选择改为 Radio（lineChoice 值域不变："100"/"500"/"1000"/"custom"）

- [ ] **Step 1: 重构布局**

保留：服务开关 ListItem、AnimatedVisibility 端点块（改为 FilledCard 包裹）、LazyColumn 列表。

端点卡：

```kotlin
AnimatedVisibility(logServerOn) {
    FilledCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("端点", style = MaterialTheme.typography.titleMedium)
            // 原有 4 条 Monospace/说明 Text 原样移入
        }
    }
}
```

显示设置卡（替换原 FilterChip 行与自动刷新 Row）：

```kotlin
FilledCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("显示设置", style = MaterialTheme.typography.titleMedium)
        Text("显示行数", style = MaterialTheme.typography.labelLarge)
        listOf(
            "100" to "最近 100 行",
            "500" to "最近 500 行",
            "1000" to "最近 1000 行",
            "custom" to "自定义…",
        ).forEach { (value, label) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onLineChoiceChange(value) }
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = lineChoice == value, onClick = { onLineChoiceChange(value) })
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (lineChoice == "custom") {
            OutlinedTextField(
                value = customInput,
                onValueChange = { input -> onCustomInputChange(input.filter { it.isDigit() }.take(4)) },
                label = { Text("行数（1-$MAX_CUSTOM_LINES）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ListItem(
            headlineContent = { Text("自动刷新") },
            supportingContent = { Text("开启后：日志列表自动更新") },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { refreshTick++ }) {
                        Icon(McpIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("刷新")
                    }
                    Spacer(Modifier.width(16.dp))
                    Switch(
                        checked = autoRefresh,
                        onCheckedChange = { onAutoRefreshChange(it) },
                    )
                }
            },
        )
    }
}
```

import 变更：删除 `FilterChip`；新增 `androidx.compose.foundation.clickable`、`androidx.compose.material3.RadioButton`、`io.androidmcp.ui.components.FilledCard`（自封装，Task 1 保留）。

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: 提交**

```bash
git add app/src/main/java/io/androidmcp/ui/logs/LogsScreen.kt
git commit -m "feat: 日志页卡片式重设计（显示设置卡/Radio 行数选择/自动刷新 ListItem）"
```

---

### Task 8: 节拍器 SegmentedButton + 底部空隙统一

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/features/TickerDebugScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/device/DeviceScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/features/FeaturesScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/logs/LogsScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/onboarding/OnboardingScreen.kt`（仅当需底部空隙时）

**Interfaces:**
- Consumes: 无新接口
- Produces: ①PolicyRow 的「关闭/每次/仅首次」改 SegmentedButton 三段式（单选语义，与功能页监听地址一致）；②全部滚动容器底部与 NavigationBar 统一 24dp 空隙

> 用户反馈补充项：节拍器策略选择用 Radio 不符合"三选一即时设置"的紧凑语义，改 SegmentedButton；同时全 App 滚动内容底部统一留 24dp（列表页 contentPadding bottom=24，Column 页 padding bottom=24），消除内容贴 Tab 栏。

- [ ] **Step 1: TickerDebugScreen PolicyRow 改 SegmentedButton**

```kotlin
@Composable
private fun PolicyRow(title: String, code: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("off" to "关闭", "every" to "每次", "first" to "仅首次").forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = code == value,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                ) { Text(label) }
            }
        }
    }
}
```

import：`androidx.compose.material3.SegmentedButton`、`androidx.compose.material3.SegmentedButtonDefaults`、`androidx.compose.material3.SingleChoiceSegmentedButtonRow`；删除 `RadioButton` 与 `clickable`（若 PolicyRow 外无其他使用）。

- [ ] **Step 2: 运行指标卡片化 + 字段说明**

`SubscriberTunerSection` 中替换裸 Monospace 指标 Text（metrics 为 `SubscriberMetrics?`，未注册时为 null 显示 "-"），改为 FilledCard + 逐字段中文标签行：

```kotlin
FilledCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("运行指标", style = MaterialTheme.typography.titleMedium)
        MetricRow("最近执行耗时", metrics?.lastCostMs?.let { "${it}ms" } ?: "-")
        MetricRow("错过到期点（引擎忙/订阅者慢）", metrics?.missedRuns?.toString() ?: "-")
        MetricRow("并发跳过（上一轮未结束）", metrics?.skippedRuns?.toString() ?: "-")
        MetricRow("超时次数（1s 预算）", metrics?.timeoutCount?.toString() ?: "-")
        MetricRow("最近超时时长", metrics?.lastTimeoutMs?.let { "${it}ms" } ?: "-")
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    }
}
```

字段语义来源 `core/tick/UiTicker.kt` 的 SubscriberMetrics KDoc（missedRuns=静态缺口、skippedRuns=并发跳过）；保持现有 5 字段展示集，不新增字段。import：自封装 `io.androidmcp.ui.components.FilledCard`（若 PolicyRow 改造后仍需要）。

- [ ] **Step 3: 统一底部空隙 24dp**

| 页面 | 当前 | 改为 |
|---|---|---|
| ServerScreen | Column `verticalScroll(...).padding(16.dp)` | `padding(start=16.dp, top=16.dp, end=16.dp, bottom=24.dp)` |
| DeviceScreen | 同上 | 同上 |
| FeaturesScreen | LazyColumn `padding(horizontal=16.dp)` | `contentPadding = PaddingValues(bottom = 24.dp)`（保留 horizontal 16） |
| LogsScreen | LazyColumn `contentPadding = PaddingValues(4.dp)` | `contentPadding = PaddingValues(top=4.dp, bottom=24.dp)` |
| TickerDebugScreen | LazyColumn `padding(horizontal=16.dp)`（外层 Scaffold padding 后） | 追加 `contentPadding = PaddingValues(bottom = 24.dp)` |
| OnboardingScreen | 全屏向导（非滚动 Tab 页） | 不改（Tab 栏不在此页） |

import 变更：各 LazyColumn 页加 `androidx.compose.foundation.layout.PaddingValues`（若未引入）。

- [ ] **Step 4: 构建 + 单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL，112 单测通过

- [ ] **Step 5: 提交**

```bash
git add app/src/main/java/io/androidmcp/ui
git commit -m "feat: 节拍器策略选择改 SegmentedButton + 运行指标卡片化 + 各页底部统一 24dp 空隙"
```

---

### Task 9: A5 Onboarding 等宽 + 条件过渡动画

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/onboarding/OnboardingScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/MainScreen.kt`

**Interfaces:**
- Consumes: `SettingsRepository.uiAnimations`（Task 6）
- Produces: Onboarding token 等宽；MainScreen 内容切换按开关条件走 AnimatedContent fade 160ms

- [ ] **Step 1: Onboarding token 等宽**

```kotlin
Text(
    text = "Token: ${generatedToken.ifBlank { token }}",
    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
    modifier = Modifier.padding(vertical = 8.dp),
)
```

import `androidx.compose.ui.text.font.FontFamily`。

- [ ] **Step 2: MainScreen 条件过渡动画**

将现有 `when (selected)` 块提取为独立 composable（保持 MainScreen 中全部 rememberSaveable 状态不变，作为参数传入）：

```kotlin
@Composable
private fun TabContent(
    selected: Int,
    modifier: Modifier,
    app: AppContainer,
    logLineChoice: String,
    onLogLineChoiceChange: (String) -> Unit,
    logCustomInput: String,
    onLogCustomInputChange: (String) -> Unit,
    logAutoRefresh: Boolean,
    onLogAutoRefreshChange: (Boolean) -> Unit,
    featuresShowTickerDebug: Boolean,
    onFeaturesShowTickerDebugChange: (Boolean) -> Unit,
) {
    when (selected) {
        0 -> ServerScreen(app, modifier)
        1 -> DeviceScreen(app, modifier)
        2 -> FeaturesScreen(app, modifier, featuresShowTickerDebug, onFeaturesShowTickerDebugChange)
        3 -> LogsScreen(app, modifier, logLineChoice, onLogLineChoiceChange, logCustomInput, onLogCustomInputChange, logAutoRefresh, onLogAutoRefreshChange)
        else -> AboutScreen(modifier)
    }
}
```

MainScreen 中：

```kotlin
val uiAnimations by app.settings.uiAnimations.collectAsState(initial = false)
...
} { innerPadding ->
    val contentModifier = Modifier.padding(innerPadding)
    if (uiAnimations) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(160))
            },
            label = "tab-switch",
        ) { tab ->
            TabContent(tab, contentModifier, app, logLineChoice, { logLineChoice = it }, logCustomInput, { logCustomInput = it }, logAutoRefresh, { logAutoRefresh = it }, featuresShowTickerDebug, { featuresShowTickerDebug = it })
        }
    } else {
        TabContent(selected, contentModifier, app, logLineChoice, { logLineChoice = it }, logCustomInput, { logCustomInput = it }, logAutoRefresh, { logAutoRefresh = it }, featuresShowTickerDebug, { featuresShowTickerDebug = it })
    }
}
```

import：`androidx.compose.animation.AnimatedContent`、`androidx.compose.animation.fadeIn`、`androidx.compose.animation.fadeOut`、`androidx.compose.animation.core.tween`、`androidx.compose.animation.togetherWith`、`androidx.compose.runtime.collectAsState`。

- [ ] **Step 3: 构建 + 单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL；模拟器验证：功能页开关默认关（无动画）、开启后切 Tab 有淡入淡出

- [ ] **Step 4: 提交**

```bash
git add app/src/main/java/io/androidmcp/ui/onboarding/OnboardingScreen.kt app/src/main/java/io/androidmcp/ui/MainScreen.kt
git commit -m "feat: Onboarding token 等宽 + 可配置页面过渡动画（AnimatedContent fade）"
```

---

### Task 10: 文档更新

**Files:**
- Modify: `docs/UI-GUIDELINES.md`
- Modify: `AGENTS.md`

**Interfaces:**
- Consumes: 全部既有任务事实
- Produces: 版本锚定声明与能力边界表更新

- [ ] **Step 1: UI-GUIDELINES.md**

- 新增「规范版本锚定」章节（置于第 1 节之前或之内）：
  - 基线：Material 3 baseline，视觉快照 2024.12
  - 依赖：material3 **1.4.0**（Expressive 大重构前最后 stable；1.5.0 为 Expressive 系列仍 alpha，不跟随，记为未来候选）
  - composeBom 2025.08.01（compose 1.9.0）
- 第 1 节能力边界表：删除"FilledCard 自封装"行，改为"官方 FilledCard/InlineAlert（1.4.0 可用）"
- 第 5 节逐屏模板：`Server` → `MCP`；日志页结构更新（服务开关行 + 端点卡 + 显示设置卡 + 列表）
- 第 7 节图标政策：统一 outlined；material-icons-core 已移除；Back/ChevronRight 手工 vector 用 `android:autoMirrored`
- 第 6 节组件用法：补充 InlineAlert（内联提示，替代卡片内嵌错误块）；页面过渡动画开关说明

- [ ] **Step 2: AGENTS.md**

- 版本锁定表：Compose BOM 行更新为 2025.08.01 + material3 1.4.0，锁定原因 = "M3 Expressive（1.5.0）前最后 stable，FilledCard/InlineAlert 官方组件可用"
- v1.1 完成项补：MD3 全量审计对齐（版本锚定/逐页修补/图标统一/日志页重设计/系统导航栏染色）

- [ ] **Step 3: 提交**

```bash
git add docs/UI-GUIDELINES.md AGENTS.md
git commit -m "docs: MD3 规范版本锚定（material3 1.4.0）与逐页模板/图标政策更新"
```

---

### Task 11: 全量验证

**Files:** 无（验证）

- [ ] **Step 1: clean 全量构建 + 单测**

Run: `./gradlew clean :app:assembleDebug :app:testDebugUnitTest`
Expected: BUILD SUCCESSFUL，112 单测通过

- [ ] **Step 2: 安装 + 模拟器视觉回归**

Run: `adb install -r app/build/outputs/apk/debug/app-universal-debug.apk`

回归清单（UI-GUIDELINES 8.0）：
- 深/浅两模式 × 动态取色开/关：各 Tab 浏览，主题一致无固定色残留
- 系统导航栏区颜色 == NavigationBar 容器色（像素采样复核 Task 2 结论）
- Server/MCP Tab：卡片层级、二维码、指纹展示
- 设备 Tab：InlineAlert 显示（可断开 a11y 触发）；「当前应用」
- 功能 Tab：矩阵无卡行对齐、动画开关、免令牌验证文案
- 日志 Tab：端点卡/显示设置卡、Radio 行数切换、自定义输入、自动刷新、刷新按钮
- 关于 Tab：App Icon、Apache License 2.0
- 动画开关开/关两态切换行为
- a11y 开启下各页滚动（LazyColumn 无卡顿）、RTL 箭头方向

- [ ] **Step 3: 收尾提交（如有验证期修正）**

```bash
git add -A
git commit -m "fix: 视觉回归修正"
```

---

## 风险与决策记录（摘录自 spec）

| 项 | 决策 |
|---|---|
| FilledCard 组件 | 1.4.0 无（1.5.0 才有，AAR 实证）→ 保留自封装，容器色对齐官方 token SurfaceContainerHighest |
| InlineAlert 组件 | 1.4.0 无 → A1 用 Surface(errorContainer) 内联提示条 |
| material3 1.4.0 API 偏差 | 已 AAR 反查验证：SegmentedButton/LinearProgressIndicator/CenterAlignedTopAppBar 兼容 |
| M3 Expressive | 不跟随（1.5.0 未 stable） |
| 图标 core 移除 | 全 outlined 后零引用 |
