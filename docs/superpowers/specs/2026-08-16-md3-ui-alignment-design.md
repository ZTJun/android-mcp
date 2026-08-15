# MD3 UI 全量对齐 + 规范版本锚定（设计）

日期：2026-08-16
状态：已批准（v2）

## 1. 背景与目标

项目 UI 基于 MD3 做了逐屏重构（commit 043badf），但审计发现与 M3 官方规范仍有系统性差距：
图标风格混用（filled/outlined）、卡片过度使用与嵌套、设置行未走 ListItem 槽位、选项文案
不符合 M3 设置规范。同时项目缺少明确的"MD3 规范版本锚定"声明——M3 是 living spec，
2025-05 后推出 Expressive 大改版，必须明确本项目遵循的规范快照。

目标：
1. 敲定并文档化 MD3 规范版本基线
2. 按基线全量审计并对齐 UI（布局、组件、文案）
3. 保持功能与行为不变（纯 UI 对齐，不引入新功能）

## 2. 规范版本锚定（决策）

**基线：Material 3 baseline（视觉快照 2024.12），依赖 material3 1.4.0。**

调研证据：
- material3 版本线：1.3.1（2024-12）→ 1.3.2 → **1.4.0（2025-06，最后 stable）** → 1.5.0（Expressive 系列，至今 alpha26 未 stable）
- material3 1.4.0 基于 compose 1.8.1/1.8.2 构建（POM 实证），与 BOM 2025.08.01（compose 1.9.0）兼容（向下兼容运行）
- BOM 映射：2025.06.01→1.3.2；2025.07~09→1.3.2；**2025.10.00 起→1.4.0**（2025.12.01 仍 1.4.0）
- 1.5.0（Expressive）视觉默认变化，属"新设计推荐"，**不跟随**；记为未来候选

**依赖变更**：
| 项 | 现值 | 目标值 | 理由 |
|---|---|---|---|
| composeBom | 2024.12.01 | **2025.08.01** | compose 1.9.0；compileSdk 35/AGP 8.7.3/Gradle 8.10.2 全兼容 |
| material3 | BOM 映射 1.3.1 | **显式 1.4.0** | Expressive 前最后 stable；bug 修复与新 API |
| material-icons-core | 1.7.8 | **移除依赖** | 全图标转 outlined 后无引用；APK 再瘦身 |

**API 实证（material3-1.4.0 AAR 反查，2026-08-16）**：
- **FilledCard 组件不存在**（1.5.0 才有，仅 token 类 FilledCardTokens 存在）→ **保留自封装 FilledCard.kt**，容器色从 surfaceVariant 对齐官方 token **SurfaceContainerHighest**
- **InlineAlert 组件不存在**（1.5.0 才有）→ A1 改用 Surface(errorContainer) 内联提示条
- `CardDefaults.filledCardColors` 不存在 → 自封装继续用 `CardDefaults.cardColors`
- SegmentedButton（SingleChoiceSegmentedButtonRowScope + itemShape）✓ 兼容；LinearProgressIndicator ✓（7 重载）；CenterAlignedTopAppBar ✓

**官方规范核对（2026-08-16，material3 1.4.0 AAR token 字节码 + m3.material.io 文档）**：

| 项 | 官方值 | 项目现状/计划 | 结论 |
|---|---|---|---|
| Filled Card 容器 | SurfaceContainerHighest | 自封装改此值 | 已对齐 |
| NavigationBar 容器 | SurfaceContainer | 组件默认（未显式设色） | 已对齐 |
| NavigationBar 选中指示器 | SecondaryContainer | 组件默认 | 已对齐 |
| SegmentedButton 选中容器 | SecondaryContainer | 组件默认 | 已对齐 |
| Elevated Card 容器 | SurfaceContainerLow | 组件默认 | 已对齐 |
| Outlined Card 容器/边框 | Surface / Outline | 未使用 OutlinedCard | 不涉及 |
| Typography baseline 15 | 1.3.1==1.4.0（float 常量零差异） | Type.kt 显式写出 | 已对齐 |
| Shapes 5 级 | 1.3.1==1.4.0（零差异） | Shapes.kt 4/8/12/16/28 | 已对齐 |
| Expressive 新增 token（emphasized 字体/20/32/48dp 形状） | 1.4.0 已内置字段但组件默认不用 | 不跟随（基线锚定） | 决策记录 |
| 图标风格 | Outlined 为官方推荐默认 | 统一 outlined | 已对齐 |
| Motion | Expressive 起物理系统取代 duration 方案 | fade 160ms 属旧规范可接受范围 | 决策记录 |

风险：material3 1.4.0 个别 API deprecation/破坏（SegmentedButton 等）→ 编译验证就地处理。
约束：改 `libs.versions.toml` 后必须全量 clean 构建（AGENTS.md 铁律）。

## 3. 逐页修补清单

### A 类（规范违反，必改）

| # | 位置 | 现状 | 修改 |
|---|---|---|---|
| A1 | DeviceScreen | a11y 断连提示 = errorContainer FilledCard **嵌套**在通道健康卡内 | **Surface(errorContainer, shapes.medium, clickable) 内联提示条**（material3 1.4.0 无 InlineAlert，1.5.0 才有；Surface 自绘符合 M3 内联提示语义，替代嵌套卡） |
| A2 | FeaturesScreen 功能矩阵 | 每操作一张 FilledCard（9 张） | 无卡列表行：表头（功能/a11y/shizuku，labelLarge + 固定列宽对齐）+ 每行（操作名 bodyLarge + 2×Checkbox）+ 行间 8dp 间距 |
| A3 | LogsScreen | 裸 `Row(Text+Switch)` 自动刷新行 | ListItem（headline=自动刷新，supporting=「开启后：日志列表自动更新」，trailing=Row{刷新按钮+Switch}） |
| A4 | 图标 | core filled（Settings/Info/Refresh/Lock/Build/Back/ChevronRight）与手工 outlined 混用 | 统一 **outlined**：7 个新 Material Symbols XML（剥 `android:tint` 行；Back/ChevronRight 加 `android:autoMirrored="true"` 保 RTL）；McpIcons 全走 painterResource |
| A5 | Onboarding | token 展示 bodyLarge 无等宽 | 加 `FontFamily.Monospace`（bodySmall）防溢出 |
| A6 | MainActivity | 系统导航栏被系统对比 scrim 压暗（androidx.activity 1.9.3 实证：auto() 强制开 scrim，像素实测 NavigationBar 容器 (31,31,35)→系统栏区 (26,29,33)），不随主题染色 | `enableEdgeToEdge(navigationBarStyle = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT))` **+ `window.setNavigationBarContrastEnforced(false)`**（API 29+ auto 无效，必须显式关 scrim）——系统栏区显示 NavigationBar 容器色（动态 surfaceContainer），完全同步主题；API 35+ 由系统对比度保护兜底 |

### D1 日志页重设计（卡片式 + 选项说明明确化）

```
Column (spacedBy 12.dp)
├─ ListItem「日志服务」开关行（保留）
├─ FilledCard「端点信息」（服务开启时 AnimatedVisibility 显示）
│    └─ titleMedium 标题 + Monospace URL/curl 示例 + 说明
├─ FilledCard「显示设置」
│    ├─ titleMedium「显示设置」
│    ├─ 显示行数：Radio 单选 × 4（带说明）：
│    │    「最近 100 行」/「最近 500 行」/「最近 1000 行」/「自定义…」
│    │    「自定义…」选中时展开 OutlinedTextField「行数（1-5000）」
│    ├─ ListItem「自动刷新」supporting=「开启后：日志列表自动更新」trailing=Switch
│    └─「刷新」FilledTonalButton 与 Switch 同放该 ListItem 的 trailing（Row 并列）
└─ 日志列表 LazyColumn（无卡，保留 semantics(mergeDescendants=true) + 唯一键）
```

FilterChip（筛选语义，单选视图选项不合适且无说明）→ **Radio 行**（M3 单选语义 + 可带说明文案）。

### D2 选项名称规范化（M3 设置规范：名词标签、动词开头说明）

- 日志页：「行数」→「显示行数」；自动刷新补「开启后：…」说明
- 功能页：「免 token」→「免令牌验证」；现有「开启后：…」句式保持；逐条核查 supporting 动词开头
- Server 页：「访问令牌」→「访问令牌」（名词 ✓）；「重新生成」→「重新生成令牌」；「监听信息」→「监听地址」
- 设备页：「当前前台」→「当前应用」
- 外观 Section 新增：ListItem「界面过渡动画」supporting=「开启后：切换页面时显示淡入淡出动画」trailing Switch（新设置键 `ui_animations`，默认关，distinctUntilChanged 约定）
- 实施时按规范逐条审查全部设置行标签与说明

### D3 "Server" Tab → "MCP" Tab

- MainScreen `tabs[0].label = "MCP"`（AppBar 标题随 tabs 自动变）
- 卡内标题「MCP Server」保留（产品名）
- 文档同步：UI-GUIDELINES 5.0 表格、AGENTS.md 提及处

### B 类（选定/跳过）

- **做（可配置）**：页面切换过渡动画——**外观设置新增「界面过渡动画」开关（默认关闭）**；开启时 MainScreen 内容切换走 AnimatedContent fade 160ms，关闭时直接切换（保持现状行为）
- **做（用户反馈补充）**：节拍器调试页「关闭/每次/仅首次」策略选择从 Radio 改 **SegmentedButton**（与功能页「监听地址」三段式一致；覆盖 UI-GUIDELINES "新 UI 不新增 segmented button" 决策，文档同步更新）
- **做（用户反馈补充）**：节拍器调试页**运行指标卡片化**——裸 Monospace 文本改 FilledCard「运行指标」+ 逐字段中文标签行（最近执行耗时/错过到期点/并发跳过/超时次数/最近超时时长，等宽值，未注册显示 "-"）
- **做（用户反馈补充）**：全部滚动容器底部与 NavigationBar 之间统一留 **24dp** 空隙（LazyColumn 页 contentPadding bottom=24dp；Column+verticalScroll 页 padding bottom=24dp）——消除内容贴 Tab 栏
- **跳过（写入决策记录）**：TopAppBar 滚动收缩（顶层页面少、收益低）；功能矩阵全选父 checkbox（UI-GUIDELINES 标"可选"，范围克制不引入）

## 4. 文档更新

- **UI-GUIDELINES.md**：
  - 新增「规范版本锚定」章节：M3 baseline 2024.12 视觉快照 / material3 1.4.0 = Expressive 前最后 stable / 不跟随 1.5.0 Expressive（理由 + 未来候选）
  - 第 1 节能力边界表更新：FilledCard/InlineAlert 官方化（删自封装说明）
  - 第 5 节逐屏模板：Server→MCP、日志页新结构
  - 第 6/7 节：图标政策更新（全 outlined、core 依赖移除）
- **AGENTS.md**：版本锁定表补 composeBom 2025.08.01 + material3 1.4.0 锁定原因；v1.1 完成项补「MD3 全量审计对齐」

## 5. 验证

1. 改 `libs.versions.toml` 后全量 `clean` 构建
2. `./gradlew :app:assembleDebug` + `:app:testDebugUnitTest`（112 单测）
3. 模拟器视觉回归：深/浅两模式 × 动态取色开/关 × a11y 开启下各页滚动与点击（UI-GUIDELINES 8.0）
4. 图标 RTL 检查（Back/ChevronRight 镜像）

## 6. 风险与决策记录

| 项 | 决策 | 理由 |
|---|---|---|
| M3 Expressive | 不跟随 | 1.5.0 未 stable（alpha26）；视觉大改与 BOM 能力不匹配；工具类 App 收益低 |
| compose 1.9.x | 不升 | 需 compileSdk 36 / AGP 升级连锁，1.4.0 基于 1.8.x 构建无需 |
| FilterChip → Radio | 改 | 单选视图选项 + 无说明，Radio 语义正确且支持说明文案 |
| 日志页卡片化 | 改 | 用户决策：MD3 卡片式规划（覆盖原"日志不用卡片"约定） |
| icons-core 移除 | 改 | 全 outlined 后零引用；APK 瘦身 |
| AppBar 滚动收缩 | 跳过 | 顶层页面少、收益低 |
| 全选父 checkbox | 跳过 | 可选功能，范围克制 |
