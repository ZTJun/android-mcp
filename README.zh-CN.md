<div align="center">

  <h1>Android MCP</h1>

  <img src="https://img.shields.io/badge/license-NCRL--1.0-green" alt="License">
  <img src="https://img.shields.io/badge/platform-Android%2012+-blue" alt="Platform">

</div>

> **源码可见 · [NCRL-1.0](LICENSE)**：适用于项目原创内容，第三方材料保留原许可。商业链接须遵守第 2 节。
> **AI 使用**：训练、评估或运行时集成前请查阅第 3–5 节。受约束方可能需要公开相关模型权重和推理代码。


<br>

# Android MCP

又一款可以跑在 Android 手机本地的 **MCP Server** App：让 AI Agent 实时操控你的手机。
UI 快照、点击、滑动、中文输入、截图、应用管理，全部通过标准 MCP 协议对外提供。
任何 MCP 客户端都可将其作为远程插件接入。

```
手机本地执行，无需电脑常驻
实时优先：99% 情况下，UI 快照用时 ~30ms，Fallback 备用通道仅需 ~2s
双通道互备：a11y + Shizuku shell 双通道，失败自动 fallback
```

## 特性

- **实时优先**：UI 快照优先走 AccessibilityService 事件驱动注册表（实测 30-40ms），非轮询
- **双通道互备**：AccessibilityService（手势、中文输入、截图）与 Shizuku（uiautomator、input、screencap、pm）互为 fallback。启动时自动基准选出每操作的最快通道。基准只压测只读操作，无副作用。
- **本地执行**：MCP server 内嵌在 APK 里（Ktor Netty + 官方 MCP Kotlin SDK），前台服务常驻，无需电脑
- **局域网 TLS**：局域网绑定下默认启用 HTTPS（设备自签证书 + SHA-256 指纹展示），token 不再明文暴露
- **远程插件**：标准 MCP Streamable HTTP（`/mcp`）+ Bearer token 鉴权，任意符合规范的 Agent 平台均可接入
- **健壮性**：server 期望状态持久化，进程被杀自动恢复。token 变更热更新，不中断会话。a11y 断连自动通知引导。
- **可观测日志**：独立进程提供 HTTP 日志端点。可用 `:8081/logs?tail=N` 拉取，或用 `/logs/stream` SSE 实时流监控。日志服务与 MCP 协议完全分离。
- **调试模式**：可选免 token 端点（MCP、日志）与监听地址（仅本地、局域网、公共网络），默认关闭且仅本机绑定
- **完整前端**：Material Design 3（动态取色与基线回退）。5 Tab 结构（MCP、设备、功能、日志、设置）。MCP 页含安全信息卡（证书指纹与令牌，点击展开）与扫码接入。功能页为功能矩阵：复选框精确控制每个工具暴露哪些通道实现；无实现的通道灰显禁用；勾选未启用通道时 Snackbar 引导跳转设备页开启。设备页含基准测试与通道健康。日志页含行数 SegmentedButtons 与右上角刷新。设置页含外观、调试、节拍器、可观测性与关于入口。
- **动态工具**：功能矩阵勾选变化即时增减 MCP 工具（`tools/listChanged`）
- **工具扩展（37 个）**：在既有 11 个操控工具基础上新增 26 个，覆盖 7 类：系统动作、查询、剪贴板、文件、手势、网络、通知（详见下方工具表）。`get_device_state` 扩展 battery、network、orientation 字段。`take_snapshot` 支持 `focusedOnly`/`depthLimit` 过滤。
- **可观测性**：设置页可观测性子页实时显示会话数与 SSE 连接数。会话上限可配（1-32，默认 8），超限新会话返回 429。WatchDog 失速看门狗：5s 无进展判定失速，连续 3 轮可自动拉起 server，开关默认关。

## 架构

```
┌────────────────────────────────────────────┐
│  Android App (Kotlin, minSdk 31)          │
│  ┌───────────────┐   ┌──────────────────┐  │
│  │  MCP Server   │   │ AccessibilitySrvc│  │
│  │ (Kotlin SDK + │──▶│ ── 实时元素注册表  │  │
│  │  Ktor Netty)  │   │ ── 事件流         │  │
│  └──────┬────────┘   └──────────────────┘  │
│         │ 调用                              │
│  ┌──────▼────────────────────────────────┐ │
│  │ ChannelRouter（基准优选 + fallback）    │ │
│  │  ├─ AccessibilityController（实时）     │ │
│  │  └─ ShizukuController（shell 特权）     │ │
│  └────────────────────────────────────────┘ │
│  前台服务（McpServerService，connectedDevice）│
└────────────────────────────────────────────┘
```

## 快速开始

需要 Android 12（API 31）或更高版本。授权前请阅读[隐私说明](PRIVACY.md)和[权限说明](docs/PERMISSIONS.md)。

### 安装发行版

从 [GitHub Releases](https://github.com/ZTJun/android-mcp/releases) 选择版本。当前版本为预发布版，请展开对应版本的 Assets。只需下载一个 APK 和同版本的 `.sha256` 文件。

| 设备 | APK 文件名后缀 |
|---|---|
| 64 位 ARM 设备 | `-arm64.apk` |
| x86_64 设备或模拟器 | `-x86_64.apk` |
| 不确定设备架构 | `-universal.apk` |

按[发行说明](docs/RELEASE.md)核对校验和，再在设备上打开 APK 安装。早期版本的文件名可能不同。

### 从源码构建并安装

准备 JDK 17、Android SDK Platform 35 和 Platform-Tools。设置 `ANDROID_HOME`，确保 `adb` 在 `PATH` 中。连接一台已授权调试的设备或启动一个模拟器。在仓库根目录执行：

```bash
./gradlew :app:assembleDebug
adb install app/build/outputs/apk/debug/app-universal-debug.apk
```

Windows 命令提示符下用 `gradlew.bat` 代替 `./gradlew`。构建还会生成 `app-arm64-v8a-debug.apk` 和 `app-x86_64-debug.apk`。CI 的 `app-debug` 归档包含这三个 APK。

> ⚠️ 警告：调试版与发行版签名不同，不能直接覆盖安装。卸载会清除应用数据，包括访问令牌和局域网证书。建议用单独的模拟器测试调试版。

### 首次配置（App 内引导）

1. 首启引导：开启**辅助功能**（实时 UI 树 + 手势）
2. 安装并启动 [Shizuku](https://shizuku.rikka.app/)（无线调试或 root 启动），用于 shell 级操作。Android 17、联发科或 Android TV 设备推荐使用 [thedjchi fork](https://github.com/thedjchi/Shizuku) 版 Shizuku。该 fork 增强 daemon 侧，与本 App 的 API 依赖协议兼容。
3. 生成**访问令牌**。所有 MCP 调用必须携带

### 启动服务

Server Tab 打开开关，前台服务随即启动，监听 `http://<host>:8080/mcp`。默认仅本机（127.0.0.1），可在功能页调试模式中改为局域网绑定。

### 局域网安全接入（TLS）

局域网绑定下（功能 Tab 的调试模式中，把监听地址设为局域网或公共网络），**HTTPS 默认开启**。服务额外监听 `https://<手机IP>:8443/mcp`。证书为设备自签，每台设备独立生成。

Server Tab 显示接入所需的全部信息，扫码或照抄即可：

- **地址**：`https://<手机IP>:8443/mcp`
- **证书指纹**：SHA-256（冒号分隔大写）。它是自签证书的**信任锚点**，客户端首次连接前人工核对
- **二维码**：内含完整接入串 `https://<ip>:8443/mcp?token=<token>&fp=<指纹>`（token 经 URL 传参仅在 HTTPS 连接下被接受；明文 HTTP 会拒绝 URL 内 token）

客户端信任（任选其一）：

```bash
# 用 App 显示的指纹严格校验（推荐；冒号与大小写可忽略）
MCP_FP="AA:BB:CC:..." MCP_URL=https://<ip>:8443/mcp python3 scripts/mcp.py

# 跳过校验（仅调试；指纹未核对 = 可能被中间人攻击）
MCP_INSECURE=1 MCP_URL=https://<ip>:8443/mcp python3 scripts/mcp.py
```

token 传递：`Authorization: Bearer <token>` 头（推荐）；`?token=<token>` URL 参数仅在 HTTPS 下可用。

## MCP 工具

### 基础操控（11 个）

| 工具 | 说明 |
|---|---|
| `take_snapshot` | 当前 UI 嵌套 JSON 树（稳定元素 id；`focusedOnly` 只返回焦点路径、`depthLimit` 限制树深） |
| `take_screenshot` | PNG 截图；`annotated=true` 在元素上绘制编号边框；支持缩放 |
| `wait_for_element` | 按 text、contentDesc、resourceId 等待元素出现或消失（事件驱动，非轮询） |
| `tap`、`swipe`、`long_press`、`double_tap` | 坐标或元素 id 交互 |
| `type_text` | 文本输入（a11y 通道支持中文；shizuku 仅 ASCII） |
| `press_key` | home、back、enter、volume 等 17 种按键 |
| `get_device_state` | 机型、屏幕、前台应用、通道健康，另加电量、网络与屏幕方向 |
| `list_installed_apps` | 用户安装应用列表（Shizuku 专属） |

### 扩展工具（26 个）

**系统动作（5）**

| 工具 | 说明 |
|---|---|
| `open_app` | 启动应用（输入包名；可用 `list_installed_apps` 查包名） |
| `open_notifications` | 展开通知栏 |
| `open_quick_settings` | 展开快捷设置。通道语义：a11y = 直接展开 QS；shizuku = 展开系统设置面板（AOSP shell 无 QS 直达子命令） |
| `dismiss_keyboard` | 收起当前软键盘（Shizuku 专属） |
| `close_app` | force-stop 应用（Shizuku 专属）；对本 App 自身调用会杀死 MCP server（自动恢复，会话丢失） |

**查询（3，纯 app 能力，无通道参数）**

| 工具 | 说明 |
|---|---|
| `find_nodes` | 按 text、contentDesc、resourceId 在当前 UI 树精确查找（AND 条件） |
| `get_node_details` | 按稳定 ID 返回节点全量信息（含子树） |
| `wait_for_idle` | 等待 a11y 事件流静默（无轮询延迟） |

**剪贴板（2，纯 app 能力）**

| 工具 | 说明 |
|---|---|
| `get_clipboard` | 读取剪贴板（Android 10+ 后台读取受限，返回 `source` 字段供判定） |
| `set_clipboard` | 写入剪贴板文本 |

**文件（6，Shizuku 专属；路径限定白名单 `/sdcard/`、`/storage/emulated/0/`、`/data/local/tmp/`）**

| 工具 | 说明 |
|---|---|
| `list_files` | 列目录（`recursive=true` 递归） |
| `read_file` | 读文本（`maxBytes` 上限，超限截断并标记 `truncated`） |
| `write_file` | 覆盖写（父目录自动创建；content ≤64KB） |
| `append_file` | 追加写（文件不存在则创建） |
| `delete_file` | 删除文件或目录（目录递归删除，不可逆） |
| `download_file` | 下载 http(s) 文件到设备（进程内下载：20MB 上限、30s 超时） |

**手势（2）**

| 工具 | 说明 |
|---|---|
| `scroll` | 按方向滚动一屏（up、down、left、right，可调距离比例） |
| `pinch` | 双指捏合缩放（Shizuku 专属；scale<1 缩小、>1 放大） |

**网络（2）**

| 工具 | 说明 |
|---|---|
| `get_network_usage` | 当前自然月每应用 rx、tx 字节。已授权走 NetworkStatsManager；未授权走 dumpsys 路径（Android 14+ 无数据，返回 `granted=false` + 授权引导文案）。 |
| `list_tcp_connections` | 设备当前 TCP 连接瞬时快照（四元组、状态、uid，Shizuku 专属） |

**通知（6，NLS 主通道 + Shizuku 副通道）**

| 工具 | 说明 |
|---|---|
| `notification_list` | 活动通知列表（双通道合并去重，含 actions 与可回复标记） |
| `notification_open` | 打开通知（触发 contentIntent；仅 NLS 已授权） |
| `notification_dismiss` | 关闭通知（仅 NLS 已授权） |
| `notification_snooze` | 小睡通知（NLS 或 shizuku `cmd notification snooze`） |
| `notification_action` | 触发通知内置操作按钮（仅 NLS 已授权） |
| `notification_reply` | 内联回复通知（仅 NLS 已授权） |

支持通道的工具可传 `channel: "auto" | "accessibility" | "shizuku"` 强制指定。Shizuku 专属工具仅有 shell 实现。纯 app 能力工具（查询、剪贴板、网络用量）不走通道路由。

### 通知工具授权

通知工具需要**通知使用权**授权（NLS）。

> **注意**：以下两点系统行为影响授权与可读性：

- **Android 13+**：侧载应用首次授权可能被「受限设置」拦截。先在系统设置的 App 信息页「允许受限设置」，再授予通知使用权。
- **Android 15+**：敏感通知（如 2FA 验证码）对未受信监听器遮蔽内容（标题与文本被系统替换）。Shizuku 副通道（`cmd notification list/get`）不受遮蔽影响、免授权可读全文。使用前提：Shizuku 存活，且功能矩阵中通知行的 shizuku 通道已启用。

通知内容属敏感数据：仅在已鉴权（Bearer token）的 MCP 响应中出现，不写入任何日志。

## 客户端接入

### OpenCode 样例

```jsonc
{
  "mcp": {
    "android-mcp": {
      "type": "remote",
      "url": "http://127.0.0.1:18081/mcp",   // 或经 adb forward 映射
      "headers": { "Authorization": "Bearer <App 内显示的 token>" }
    }
  }
}
```

### 通用接入

**通用**（任何 MCP 客户端）：URL `http://<host>:8080/mcp`（本机）或 `https://<ip>:8443/mcp`（局域网，见上文 TLS 说明）。HTTP header：`Authorization: Bearer <token>`。

**快速命令行**（开发调试用，见 `scripts/`）：

```bash
python3 scripts/mcp.py tools/list
python3 scripts/mcp.py snap               # 紧凑快照视图（scripts/snap.py 更详细）
python3 scripts/mcp.py tap 672 439
python3 scripts/mcp.py press home
```

## 开发

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
```

- [贡献指南](CONTRIBUTING.md) · [安全报告](SECURITY.md) · [变更记录](CHANGELOG.md)
- [技术约定和版本锁定](AGENTS.md) · [架构](docs/ARCHITECTURE.md)
- [历史设计](docs/superpowers/specs/)和[实现计划](docs/superpowers/plans/)记录当时的决策，不作为当前安装指南。

每个 MCP 工具的功能、参数与用例见 `docs/tools/<工具名>.md`（模板 `docs/tools/SAMPLE.md`）。权限分类见 [docs/PERMISSIONS.md](docs/PERMISSIONS.md)。

## 已知限制

- 局域网 TLS 为设备自签证书：客户端须按指纹做首次信任（TOFU）；证书随卸载重装重新生成，指纹会变化
- MCP 会话无 TTL，但 server 重启（监听地址变更、进程重启）后旧会话失效，客户端会自动重建 initialize
- 网络抓包需 root/VpnService（未实现）
- 文件工具路径限定三前缀白名单：`/sdcard/`、`/storage/emulated/0/`、`/data/local/tmp/`。app 私有目录不可达。
- 当前应用未声明 `PACKAGE_USAGE_STATS`。系统设置中可能没有使用情况访问入口。此时 `get_network_usage` 尝试通过 Shizuku 查询，返回 `granted=false`，统计结果可能为空。
- 通知工具依赖通知使用权授权。Android 13+ 可能被受限设置拦截。Android 15+ 敏感通知在 NLS 侧被遮蔽（Shizuku 副通道可读全文，见上）。
- Shizuku 每次重启手机需重新启动（无线调试方式）；shizuku uiautomator 会短暂顶掉 a11y 服务（系统固有）
- 调试模式免 token 加局域网绑定会无凭据暴露端点（App 内红字警告，默认关闭）

## License

[NCRL-1.0](LICENSE) · [第三方声明](NOTICE)
