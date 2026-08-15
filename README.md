# Android MCP

跑在 Android 手机本地的 **MCP server** App：让 AI agent 实时操控你的手机——UI 快照、点击、滑动、中文输入、截图、应用管理，全部通过标准 MCP 协议对外提供，可作为任何 MCP 客户端的远程插件。

```
手机本地执行，无需电脑常驻
实时优先：AccessibilityService 快照 30-40ms（Shizuku 通道需 ~2s）
双通道互备：a11y 实时通道 + Shizuku shell 特权通道，失败自动 fallback
```

## 特性

- **实时优先**：UI 快照走 AccessibilityService 事件驱动注册表（实测 30-40ms），非轮询
- **双通道互备**：AccessibilityService（手势/中文输入/截图）与 Shizuku（uiautomator/input/screencap/pm）互为 fallback；启动时自动基准选出每操作的最快通道（只压测只读操作，无副作用）
- **本地执行**：MCP server 内嵌在 APK 里（Ktor Netty + 官方 MCP Kotlin SDK），前台服务常驻，无需电脑
- **局域网 TLS**：局域网绑定下默认启用 HTTPS（设备自签证书 + SHA-256 指纹展示），token 不再明文暴露
- **远程插件**：标准 MCP Streamable HTTP（`/mcp`）+ Bearer token 鉴权，Claude/opencode/Cursor/自建 agent 平台均可接入
- **健壮性**：server 期望状态持久化（进程被杀自动恢复）；token 变更热更新不中断会话；a11y 断连自动通知引导
- **可观测日志**：latest.log 追加落盘；独立 `:log` 进程提供 HTTP 日志端点（`:8081/logs?tail=N` 与 `/logs/stream` SSE 实时流），与 MCP 协议完全分离
- **调试模式**：可选免 token 端点（MCP/日志）与监听地址（仅本地/局域网/公共网络），默认关闭且仅本机绑定
- **完整前端**：Material Design 3——首启引导、Server 控制台（含二维码）、设备状态、功能矩阵（checkbox 精确控制每个工具暴露哪些通道实现）、基准测试页、日志页（行数选择/自动刷新）、节拍器调试页
- **动态工具**：功能矩阵勾选变化即时增减 MCP 工具（`tools/listChanged`）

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

### 构建与安装

```bash
./gradlew :app:assembleDebug          # 产出 app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/debug/app-debug.apk
```

环境要求：JDK 17、Android SDK（platform 35）、gradle wrapper 8.10.2。详见 [AGENTS.md](AGENTS.md)。

### 首次配置（App 内引导）

1. 首启引导：开启**辅助功能**（实时 UI 树 + 手势）
2. 安装并启动 [Shizuku](https://shizuku.rikka.app/)（无线调试或 root 启动），用于 shell 级操作。Android 17/联发科/Android TV 设备推荐使用 [thedjchi fork](https://github.com/thedjchi/Shizuku) 版 Shizuku（daemon 侧增强，与本 App 的 API 依赖协议兼容）
3. 生成**访问令牌**——所有 MCP 调用必须携带

### 启动服务

Server Tab 打开开关 → 前台服务启动，监听 `http://<host>:8080/mcp`。默认仅本机（127.0.0.1），可在功能页调试模式中改为局域网绑定。

### 局域网安全接入（TLS）

局域网绑定（功能 Tab → 调试模式 → 监听地址 = 局域网/公共网络）下，**HTTPS 默认开启**：服务额外监听 `https://<手机IP>:8443/mcp`（证书为设备自签，每台设备独立生成）。

Server Tab 显示接入所需的全部信息，扫码或照抄即可：

- **地址**：`https://<手机IP>:8443/mcp`
- **证书指纹**：SHA-256（冒号分隔大写）——自签证书的**信任锚点**，客户端首次连接前人工核对
- **二维码**：内含完整接入串 `https://<ip>:8443/mcp?token=<token>&fp=<指纹>`（token 经 URL 传参仅在 HTTPS 连接下被接受；明文 HTTP 会拒绝 URL 内 token）

客户端信任（任选其一）：

```bash
# 用 App 显示的指纹严格校验（推荐；冒号/大小写可忽略）
MCP_FP="AA:BB:CC:..." MCP_URL=https://<ip>:8443/mcp python3 scripts/mcp.py

# 跳过校验（仅调试；指纹未核对 = 可能被中间人攻击）
MCP_INSECURE=1 MCP_URL=https://<ip>:8443/mcp python3 scripts/mcp.py
```

token 传递：`Authorization: Bearer <token>` 头（推荐）；`?token=<token>` URL 参数仅在 HTTPS 下可用。

> 在功能 Tab 调试模式中可关闭「局域网 HTTPS（自签证书）」退回明文 HTTP——App 会红字警告 token 可被嗅探，仅建议在完全信任的网络内临时使用。

## MCP 工具

| 工具 | 说明 |
|---|---|
| `take_snapshot` | 当前 UI 嵌套 JSON 树（稳定元素 id，可传 channel） |
| `take_screenshot` | PNG 截图；`annotated=true` 在元素上绘制编号边框；支持缩放 |
| `wait_for_element` | 按 text/contentDesc/resourceId 等待元素出现/消失（事件驱动，非轮询） |
| `tap` / `swipe` / `long_press` / `double_tap` | 坐标或元素 id 交互 |
| `type_text` | 文本输入（a11y 通道支持中文；shizuku 仅 ASCII） |
| `press_key` | home/back/enter/volume 等 17 种按键 |
| `get_device_state` | 机型/屏幕/前台应用/通道健康 |
| `list_installed_apps` | 用户安装应用列表（Shizuku 专属） |

所有工具支持 `channel: "auto" | "accessibility" | "shizuku"` 强制指定通道。

## 客户端接入

**opencode**（项目级 `opencode.jsonc`）：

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

**通用**（任何 MCP 客户端）：URL `http://<host>:8080/mcp`（本机）或 `https://<ip>:8443/mcp`（局域网，见上文 TLS 说明），HTTP header `Authorization: Bearer <token>`。

**快速命令行**（开发调试用，见 `scripts/`）：

```bash
python3 scripts/mcp.py tools/list
python3 scripts/mcp.py snap               # 紧凑快照视图（scripts/snap.py 更详细）
python3 scripts/mcp.py tap 672 439
python3 scripts/mcp.py press home
```

## Demo：AI 卸载应用（纯 MCP 驱动）

实测仅用上述工具完成的完整流程（模拟器 Android 14，全程不碰 adb 设备控制）：

```
press_key home → tap 设置 → tap 应用 → tap 查看所有应用
→ tap 搜索 + type_text "小红书"（中文）
→ tap 搜索结果 → tap 卸载 → tap 确定
→ list_installed_apps 验证 com.xingin.xhs 已消失
```

## 开发

```bash
./gradlew :app:testDebugUnitTest    # 112 个 JVM 单测（router/parser/codec/auth/ticker/tls/a11y）
./gradlew :app:assembleDebug
```

代码结构、版本锁定原因（shizuku 13.1.0 等）、模拟器验证流程、技术约定详见 [AGENTS.md](AGENTS.md)。设计文档在 `docs/superpowers/specs/`，实现计划在 `docs/superpowers/plans/`。

## 已知限制

- 局域网 TLS 为设备自签证书：客户端须按指纹做首次信任（TOFU）；证书随卸载重装重新生成，指纹会变化
- MCP 会话无 TTL，但 server 重启（监听地址变更、进程重启）后旧会话失效，客户端会自动重建 initialize
- 网络抓包需 root/VpnService（未实现）
- Shizuku 每次重启手机需重新启动（无线调试方式）；shizuku uiautomator 会短暂顶掉 a11y 服务（系统固有）
- 调试模式免 token + 局域网绑定会无凭据暴露端点（App 内红字警告，默认关闭）

## License

MIT
