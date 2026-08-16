# UI/UX 开发规范（Material Design 3）

> 本文件是 Android MCP 的 UI 开发规范（设计令牌、页面结构、组件用法、图标政策与验证流程）。
> 技术约定（Compose 版本限制、a11y 语义合并等）见根 [AGENTS.md](../AGENTS.md) 第 17 条与第 10 条。
> 规范依据：m3.material.io 官方文档（2025 改版后 URL）+ android/nowinandroid、android/compose-samples、
> JunkFood02/Seal 三个生产级 Compose MD3 应用的落地取证。

## 0. 规范版本锚定

- **基线**：Material 3 baseline，视觉快照 2024.12
- **依赖**：material3 **1.4.0**（Expressive 大重构前最后 stable；1.5.0 为 Expressive 系列仍 alpha，不跟随，记为未来候选）
- **composeBom**：2025.08.01（compose 1.9.0）

## 1. 能力边界（Compose BOM 2025.08.01 = material3 1.4.0）

| 能力 | 现状 | 结论 |
|---|---|---|
| Typography | baseline 15 级角色 | 够用；display* 仅预留，本项目不引入大标题页 |
| Shape | 5 级（4/8/12/16/28/full） | 够用；无 expanded token |
| Spacing | 无 token API | 用 dp 字面量按 8dp 网格走 |
| Emphasized 样式 / spacing tokens | 无 | 不引入 |
| FilledCard 组件 | material3 1.4.0 无（1.5.0 才有，AAR 实证） | 保留自封装 `ui/components/FilledCard.kt`（容器色 surfaceContainerHighest，对齐官方 FilledCardTokens） |
| InlineAlert 组件 | material3 1.4.0 无（1.5.0 才有） | 设备页用 `Surface(errorContainer)` 内联提示条（A1） |
| M3 Expressive（2025-05 更新） | medium/large TopAppBar 与 segmented button "不再推荐" | 本项目不用 medium/large TopAppBar；SegmentedButton 不用于导航，仅用于单选分段（功能页监听地址、节拍器调试页日志策略）；Expressive list（2025-12 起对新设计的推荐）在 material3 1.4.0 不可用，继续 baseline list 合规 |

## 2. 方案选型

### 主题实现：手写四件套（骨架 = Reply + nowinandroid 构型）

主题位于 `ui/theme/`，四文件职责固定（不使用任何第三方主题库）：

- `Color.kt` —— 色板常量（light/dark 各一组，覆盖 primary/secondary/tertiary/error/surface 等 ~30 个角色）
- `Theme.kt` —— 主题入口：`when` 三分支（动态色 → 深色固定 → 浅色固定）+ `MaterialTheme(...)`
- `Type.kt` —— `Typography`；`Shapes.kt` —— `Shapes`

选择依据：
1. **Material Theme Builder**（<https://material-foundation.github.io/material-theme-builder/>）仅作一次性色板生成器。它可导出 Compose 四件套（含 6 套对比度变体），但产物冗长、改色需重新生成——只借鉴其"动态取色 + 固定回退"写法，不直接采用导出物
2. 动态取色用 material3 内置 `dynamicLightColorScheme/dynamicDarkColorScheme`，minSdk 31 全量可用；固定回退保证一致性
3. **不引入第三方取色库**：MaterialKolor 4.x/5.x 依赖 CMP material3 alpha 与 Kotlin 2.3+，与本项目 BOM 2025.08.01 冲突（仅 2.1.1 勉强对齐但已老旧）；kyant/monet 已归档；官方 API 已覆盖"壁纸取色 + 固定回退"全部需求
4. 参考构型：compose-samples/Reply（Theme Builder 生成物形态）与 nowinandroid designsystem（生产级打磨版）

### 图标：全 outlined（icons-core 已移除）+ 按需拉取 Material Symbols XML

- material-icons-core/-extended 已**全部移除**（全 outlined 后零引用，见第 7 节）；项目图标统一 outlined 风格、经 `ui/icon/McpIcons` 引用
- 缺图标时从官方仓库**直接取现成 VectorDrawable XML**（无需 SVG 转换）：
  `https://github.com/google/material-design-icons/tree/master/symbols/android/<图标名>/materialsymbolsoutlined/<图标名>_24px.xml`
  放入 `res/drawable`，`painterResource` 使用；选图标在 <https://fonts.google.com/icons> 浏览

## 3. 主题架构

- **动态取色优先**：Android 12+ 默认 `dynamicLight/DarkColorScheme(context)`（Material You 随壁纸）
- **可选固定色**：设置项「外观」开关（`use_dynamic_color`，默认开）。关闭时回退**显式定义的品牌基线色板**（全角色显式赋值的 `lightColorScheme(...)`/`darkColorScheme(...)`，不要用空参默认色板——动态/固定两态共用一个角色映射，只换来源）
- **深色模式**：跟随系统（`isSystemInDarkTheme()`），不提供手动深浅色开关
- 主题选择逻辑（nowinandroid 标准写法，本项目的简化版）：

```kotlin
val scheme = when {
    useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    else -> if (dark) BaselineDarkScheme else BaselineLightScheme
}
```

- 设置项位置：功能页新增「外观」Section（ListItem + trailing Switch），键走 DataStore（`distinctUntilChanged` 约定）
- 动态取色下**设计时用 baseline 方案验证**（角色映射不变、值随壁纸变）

## 4. 设计令牌用法

### 4.1 Typography 角色

| 角色 | 用途 |
|---|---|
| headlineMedium | 无 AppBar 页面的页面大标题（设备仪表盘） |
| titleLarge | CenterAlignedTopAppBar 标题、卡片主标题 |
| titleMedium | Section 标题、卡片 headline |
| bodyLarge | 主文案、列表行主文本 |
| bodyMedium | 卡片 supporting text、列表行副文本 |
| bodySmall | 次要元信息、说明文字 |
| labelLarge | 按钮文字 |
| labelMedium | NavigationBar 标签、徽标 |
| labelSmall | 辅助信息、单位 |

### 4.2 Shape

| 级 | 值 | 用途 |
|---|---|---|
| small | 8dp | 信息卡、控件行 |
| medium | 12dp | Card 默认（MaterialTheme.shapes.medium） |
| large | 16dp | 分组容器、二维码展示卡 |
| extraLarge | 28dp | 引导页卡片、大对话框 |
| full | — | 按钮/FAB/Switch（Material3 默认） |

嵌套光学圆角规则：外层 padding 与内层圆角差相同步，勿同值。

### 4.3 间距（8dp 网格）

- 页面左右边距 16dp；卡间距 8-12dp；Section 间 16-24dp
- Section 标题规格：`titleMedium` + `padding(top = 16.dp, bottom = 8.dp)`
- 优先级：padding > gap > margin；margin 定义在父容器

### 4.4 颜色语义

- **error 是 M3 唯一语义色**：危险警告、红字提示用 `colorScheme.error`（既有约定保留）
- 运行/正常态：`primaryContainer + onPrimaryContainer`（或 tertiaryContainer）
- 停止/中性态：`surfaceContainerHighest + onSurfaceVariant`
- 异常态：`errorContainer + onErrorContainer`
- 状态徽标：状态 dot/图标 + AssistChip（或 Badge）；指标数值 `titleLarge` + 单位 `labelSmall`
- 无 success/warning 语义角色——不要自造绿色/黄色语义

## 5. 页面结构规范（逐屏模板）

通用：顶层 5 Tab 由 MainScreen 装配，页面契约 `(app: AppContainer, modifier: Modifier) -> Unit` 不变。
Tab 顺序：**MCP / 设备 / 功能 / 日志 / 设置**（设置最右）；除设置 Tab 外所有 Tab 的 AppBar 右上角放「设置」齿轮全局入口；日志 Tab 右上角另有「刷新」action。

| 页面 | 结构 |
|---|---|
| **所有顶层 Tab** | `CenterAlignedTopAppBar`（titleLarge、居中）+ NavigationBar 5 目的地；AppBar 不换行 |
| **MCP** | AppBar（≤1 action）；状态总览 **ElevatedCard**（开关行 + primaryContainer/errorContainer 状态徽标）；监听地址卡（FilledCard：URL + 「绑定: X」按档位）；**安全信息卡**（FilledCard：证书指纹/访问令牌两分区，HorizontalDivider 分隔，标题持久显示、点击展开/收起，disclosure 无障碍：stateDescription + chevron，折叠内容不渲染）；**扫码接入卡**（FilledCard：标题统一「扫码接入」，注释按档位复读「局域网 HTTPS」设置项警告：仅本机=「当前仅绑定本机（127.0.0.1），其他设备无法访问该地址」/TLS 开=「局域网服务使用 TLS 加密传输」/TLS 关=「局域网服务使用明文 HTTP，token 可被嗅探」error） |
| **设备** | AppBar + **基准测试卡**（最上方，FilledCard：Speed 图标 + 重新测试按钮 + 各操作双通道延迟表）+ 设备信息/通道健康（a11y 断连横幅 errorContainer 深链）/当前应用三张 FilledCard；通道状态 2s ticker 刷新 |
| **功能** | AppBar + **功能矩阵页**（ui/matrix/MatrixScreen.kt）：描述文案 titleMedium、无标点、手动换行（「勾选启用的通道实现\n均不勾选则该功能不暴露为 MCP 工具」）；17 行 × 2 通道 Checkbox（Operation.entries 全量）；**灰显规则**：无实现的通道（`supportedChannels` 不含）Checkbox 常驻但 Disabled 置灰不可点，有实现通道维持勾选交互；**NOTIFICATIONS 特殊行**：a11y 列 = NLS 授权状态指示（Disabled 展示、点击行内跳系统通知使用权设置），shizuku 列为正常开关；**勾选不可用通道时**：a11y 读实时连接态、shizuku 异步 refreshState → Snackbar（辅助功能未开启 / Shizuku 未运行 / Shizuku 未授权）+「去开启」转跳设备 Tab，**不误勾选**；SnackbarHost 底部 |
| **设置** | AppBar + Section 分节（「外观」「调试」「可观测性」「关于」）：设置行 = **ListItem + trailing Switch**（文案按状态双态：动态取色「跟随壁纸取色/使用基线配色方案」、界面过渡动画「显示/无过渡动画」、调试模式「选项生效/不可用」；安全类开关开态红字：MCP/日志端点「无需 Bearer Token 验证」、TLS 关「明文 HTTP，token 可被嗅探」）；监听地址三档 SegmentedButton + 档位注释（仅本机地址可访问/局域网内设备可访问/公共网络危险红字）；「可观测性」与「关于本应用」为子页入口（ListItem + ChevronRight） |
| **日志** | AppBar（右上角刷新 action）；**服务开关行**（ListItem + Switch，不用卡片）+ **端点卡**（FilledCard，服务开启时显示）+ **显示设置卡**（FilledCard：行数 SegmentedButtons 100/500/1000/自定义 + 自定义输入框 + HorizontalDivider + 自动刷新 ListItem）+ **日志列表** LazyColumn（保留 `semantics(mergeDescendants = true)` 与唯一键；底部 padding 避让 Snackbar） |
| **关于（子页）** | `TopAppBar`（small）+ ArrowBack leading（AutoMirrored）+ BackHandler；居中内容（App 图标 Bitmap 绘制 + 版本 + License） |
| **首启引导** | 无 AppBar 全屏向导（规范见 5.1）；进度指示 + 主按钮 Filled（完成/下一步）、次按钮 FilledTonal（下一步）、最低 Text（跳过） |
| **二级页（节拍器调试/可观测性）** | `TopAppBar`（small）+ ArrowBack leading（AutoMirrored）+ 返回 + BackHandler；节拍器调试页：设置行用 **SegmentedButton 单选行**（日志策略：关闭/每次/仅首次）/ **OutlinedTextField 数字输入**（刷新间隔）/ switch 行 + WatchDog 状态段（失速判定/计数/拉起开关，Seal 模板：Scaffold + topBar + LazyColumn + Preference 行组件）；可观测性子页：统计卡（会话数/SSE 连接数，`titleLarge` 等宽数值 + `bodySmall` 注释）+ 会话上限 SegmentedButton 单选（1/2/4/8/16/32，默认 8）+ 429 语义注释 |

> 设置 Tab 自身不显示齿轮入口；设置页子页（节拍器调试/可观测性/关于）显示时隐藏顶层 AppBar 防双栏。

### 5.1 引导页（Onboarding）规范

来源：<https://m1.material.io/growth-communications/onboarding.html>（2025 改版后官方站下线该页，用归档版；浏览器渲染核验）。

- 只对首启用户展示，回访不再显示（`onboardingComplete` 门控）
- **本项目属 Self-Select 模型**（setup-and-consent：a11y/Shizuku/令牌三步）
- Keep it short：≤3 步、每步一个概念/一个动作；多屏要"感觉连贯"
- 分页指示：page indicator（dots）或「X of Y」+ 线性进度条
- **CTA 全程可见**：每步 Filled 主按钮 + 跳过入口全程可用（TextButton 最低强调）
- 最终 CTA 动作导向（「完成」而非「结束」）；引导后落地到可立即行动的首屏
- 设置型引导允许深链系统设置（a11y/Shizuku），回跳后继续
- M3 无 stepper 组件（M2 stepper 已弃用）；full-screen dialog 仅用于确认类流程
- 不要展示用户未见过的 App UI 截图（纯文字 + 图标即可）

## 6. 组件用法约定

- **Card 三变体**：Elevated（主视觉、阴影分离）、Filled（subtle、分组卡片）、Outlined（边界强调）。同一屏幕内卡片集合统一一种变体（coplanar），不混用；"能用 spacing/标题/divider 表达时不要硬塞卡片"（日志页服务开关行/普通控件行）
- **按钮层级**（高→低）：Filled（每页理想 1 个主动作）→ FilledTonal（次级强调）→ Outlined（与 Filled 搭配的中强调/破坏性但可点）→ Text（最低优先级）。AppBar 不堆按钮（≤1 action，其余进内容区）
- **选择控件语义**：Switch = 立即生效的设置项（配行内说明）；Checkbox = 多选集合（父 checkbox 全选）；Radio = 单选；**SegmentedButton** = 单选分段（功能页监听地址、节拍器调试页日志策略）。行组织优先 **ListItem**（headline/supporting/leading/trailing 槽位），不自绘 Row
- **InlineAlert（内联提示条）**：material3 1.4.0 无官方组件（1.5.0 才有）→ 用 `Surface(errorContainer)` + 文案 实现（设备页 a11y 断连横幅），替代卡片内嵌错误块
- **页面过渡动画开关**：Tab 切换默认无动画；功能页「外观」Section 开关（`uiAnimations`，默认关）开启后 MainScreen 用 `AnimatedContent` fade 160ms
- **状态行**：Section 标题 titleMedium；列表分组用 gap 或 divider 二选一
- **开关注释规范**：所有 Switch/Checkbox 的 supporting 文案**按状态双态**（开/关各一句，中性色）；安全类开关（免 token、TLS 明文）开态用 error 红字；多处出现的同类状态警告**复读同一文案**（如扫码卡注释复读「局域网 HTTPS」设置项警告），不新增语义变体；开关行内不要重复其它行的警告
- **通道监测引导**：勾选未启用通道时异步监测（a11y 读连接态、shizuku refreshState），Snackbar +「去开启」转跳设备 Tab，不误勾选
- **设置类页面**（来源：<https://material.io/archive/guidelines/patterns/settings.html>）：Section 标题须具体（避免「Other/其他」类）；设置说明以动词开头描述开启后效果（「开启后：…」句式）；标签用名词（忌 Set/Change/Manage 类通用动词）；分组用 gap 不用逐条 divider
- 既有约定必须保留：LazyColumn `semantics(mergeDescendants = true)`、`collectAsState(initial)`、LazyColumn 唯一键、error 红字、页面插线契约

## 7. 图标政策

- **material-icons-core/-extended 均已移除**（extended 原 AAR 35.7MB / 2084 图标 ×5 styles，官方 POM 明示"should not be included directly"；全 outlined 后 core 零引用）；项目图标统一 **outlined** 风格
- RTL 敏感图标（ArrowBack/ArrowForward/KeyboardArrow*/List/Send/ExitToApp）**必须用 AutoMirrored 变体**（手工 vector XML 用 `android:autoMirrored="true"`：`ic_arrow_back.xml`/`ic_chevron_right.xml`）
- 缺图标从官方仓库**直取现成 VectorDrawable XML**（可溯源）：
  `https://github.com/google/material-design-icons/tree/master/symbols/android/<图标名>/materialsymbolsoutlined/<图标名>_24px.xml` → `res/drawable/ic_<名>.xml`，`painterResource` 使用；选图标在 fonts.google.com/icons 浏览
- **坑**：官方 XML 带 `android:tint="?attr/colorControlNormal"`（MDC 主题属性，Compose 项目无法解析，AAPT 链接失败）——**必须剥离该行**；路径数据零改动，染色交给 Compose `Icon` 的 `LocalContentColor`
- 全项目图标引用集中到 `McpIcons` object（仿 nowinandroid 的 NiaIcons 封装），切换来源零成本

## 8. 验证流程

- 每次 UI 改动：`./gradlew :app:testDebugUnitTest`（全量）+ `:app:assembleDebug`
- 模拟器视觉回归清单（见 `.agents/AGENTS.md` 测试步骤）：深/浅两模式 × 动态取色开/关 × a11y 开启下各页滚动与点击
- 新增 UI 若含列表必须复查语义合并与键唯一；新设置键必须 distinctUntilChanged

## 9. 减包体评估（终判，2026-08-16）

已做：移除 material-icons-extended（后连带移除 icons-core）→ debug APK 84MB → **54MB**（-36%）。终态构成实测：dex ≈46MB、lib ≈7.9MB（conscrypt_jni.so × 4 ABI）、res ≈0.3MB。

| 候选 | 终判 | 理由 |
|---|---|---|
| extended 图标移除 | ✅ 已完成 | 最大单项收益 |
| ABI 拆分（.so 7.9MB → 单 ABI ~2MB） | ⏭ release 策略 | debug 通用 APK 服务于多 ABI 模拟器；发布期走 App Bundle 拆分 |
| R8 minify（dex 46MB 可大幅压缩 netty/BC 未用类） | ⏭ release 策略 | debug 保持不混淆是刻意决策；发布期开启 |
| netty 模块裁剪（传递依赖 trim） | ❌ 不做 | 收益 <5MB、API 断裂风险高 |
| bcpkix 轻量化 | ❌ 不做 | 仅证书构造用，R8 后自然瘦身 |

结论：debug 54MB 为合理终点；剩余收益全部归入未来发布策略（App Bundle + R8 + ABI split）。
