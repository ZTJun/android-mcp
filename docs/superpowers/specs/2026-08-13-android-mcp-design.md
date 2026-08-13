# Android MCP Server（on-device）设计文档

日期：2026-08-13
状态：已确认（用户评审通过）

## 1. 背景与目标

构建一个跑在 Android 手机本地的 MCP server App（类 chrome-devtools 体验），让 AI agent 能实时操作手机：

- **实时性优先**：UI 交互链路毫秒级响应，不依赖 `adb shell` 的秒级进程开销
- **双通道互备**：AccessibilityService（实时）与 Shizuku（特权）互为 fallback
- **本地执行**：MCP server 内嵌在 APK 中，无需电脑
- **可被远程调用**：标准 MCP Streamable HTTP 端点，第三方 API / MCP 客户端可直接接入

第一版（v1）目标：**操作手机**（UI 交互核心集）+ **完整前端 UI**（Material Design 3）。

## 2. 核心决策（已确认）

| 决策点 | 结论 |
|---|---|
| 部署形态 | 原生 Kotlin Android App（APK），MCP server 内嵌 |
| 最低版本 | minSdk 31（Android 12+），自有设备 |
| 通道 | AccessibilityService（实时）+ Shizuku（rish / Shizuku API），互备 |
| 通道选择 | 启动时并行基准测试测延迟，生成"每操作首选通道"；运行时按健康状态自动切换；客户端可显式指定 |
| 功能启用 | 设置页 checkbox 矩阵：每功能 a11y / shizuku 各一行，均未勾选则不注册该工具 |
| 快照格式 | edge-devtools 风格嵌套 JSON 树（role、text、desc、bounds、clickable、focused、children），不做扩展性预留 |
| MCP 传输 | 官方 Kotlin SDK + Streamable HTTP（`/mcp`）+ Bearer token |
| UI | Material Design 3（Material You 模板） |
| 常驻 | 前台服务 |
| 开发顺序 | UI 先行（先交付完整前端），MCP 引擎与通道随后接入 |

## 3. 总体架构

```
┌──────────────────────────────────────────────────────────────┐
│  Android App (Kotlin, minSdk 31)                             │
│                                                              │
│  ┌──────────────────┐    ┌──────────────────────────────┐   │
│  │  MCP Server      │    │  AccessibilityService        │   │
│  │  (Kotlin SDK +   │    │  ├─ 实时元素注册表             │   │
│  │   Ktor HTTP)     │───▶│  └─ AccessibilityEvent 事件流 │   │
│  └────────┬─────────┘    └──────────────────────────────┘   │
│           │                                                  │
│  ┌────────▼────────────────────────────────────────────┐    │
│  │  ChannelRouter（基准测试结果 + 健康状态 + 路由决策）   │    │
│  │  ┌────────────────────┐   ┌──────────────────────┐  │    │
│  │  │ AccessibilityCtrl  │   │ ShizukuController    │  │    │
│  │  │ (实时通道，首选)     │   │ (rish/API，特权+备选) │  │    │
│  │  └────────────────────┘   └──────────────────────┘  │    │
│  └─────────────────────────────────────────────────────┘    │
│                                                              │
│  ┌──────────────────────────────────────────────────────┐   │
│  │  Settings（DataStore 持久化：token、绑定、功能矩阵、  │   │
│  │  基准测试结果）                                        │   │
│  └──────────────────────────────────────────────────────┘   │
│                                                              │
│  ┌──────────────────────────────────────────────────────┐   │
│  │  UI（MD3）：首启引导 / 5 个 Tab / 功能矩阵 / 基准页    │   │
│  └──────────────────────────────────────────────────────┘   │
└──────────────────────────────────────────────────────────────┘
```

### 3.1 组件职责

| 组件 | 职责 | 依赖 |
|---|---|---|
| MCP Server | 注册/暴露工具、HTTP 传输、鉴权、动态工具列表 | Kotlin SDK、Ktor |
| AccessibilityService | 维护实时元素注册表、推送事件流、执行 a11y 操作 | 系统服务 |
| AccessibilityController | a11y 通道实现（快照读表、手势、设置文本、截屏） | a11y 服务 |
| ShizukuController | Shizuku 通道实现（rish 执行 shell 命令、uiautomator dump、input 注入、screencap） | Shizuku API |
| ChannelRouter | 基准测试、健康状态跟踪、按操作路由、fallback 决策 | 两个 Controller |
| Settings | 配置持久化 | DataStore |
| UI | 引导、状态、功能矩阵、基准结果、日志 | Compose MD3 |

## 4. 双通道职责与 Fallback 矩阵

| 操作 | a11y 实现 | Shizuku 实现 | 备注 |
|---|---|---|---|
| take_snapshot | 读实时元素注册表（~10ms） | `uiautomator dump` 解析（1-2s） | Compose/WebView 内容 a11y 拿不到时切换 |
| tap / swipe / long_press / double_tap | `dispatchGesture` | `input tap/swipe` | 部分安全界面 a11y 受限时切换 |
| type_text | `ACTION_SET_TEXT`（**支持中文**） | `input text`（仅 ASCII） | 中文输入是 a11y 通道优势 |
| press_key | `dispatchKeyEvent` | `input keyevent` | |
| take_screenshot | `takeScreenshot`（API 30+） | `screencap` | |
| wait_for_element | 订阅事件流（事件驱动，零轮询） | 轮询 snapshot | 实时性核心特性 |
| 应用安装/强制停止/settings | — | Shizuku 专属 | 纯特权操作，无 a11y 实现 |
| get_device_state | 前台应用等部分字段 | `dumpsys` 补全 | 混合 |
| list_installed_apps | — | `pm list packages` | 纯特权操作 |

## 5. 通道选择机制（ChannelRouter）

### 5.1 启动基准测试

App 启动时（后台线程并行）对**两个通道都启用的重叠功能**逐项压测：

- 测试项：snapshot（读树）、tap、swipe、type_text、press_key、screenshot
- 每项测 N 轮取中位数（N=5，防抖动）
- 生成 `operation → preferredChannel` 映射，持久化到 DataStore
- 设置页提供"重新测试"按钮，结果以对比表展示（每项 a11y 延迟 vs shizuku 延迟 + 首选通道标记）

### 5.2 运行时路由

- 首选通道可用且健康 → 首选
- 首选失败/超时 → 自动切备选（若备选已启用）
- 备选也失败 → 返回可操作错误信息（含原因与建议）
- 客户端可通过工具参数 `channel: "auto" | "accessibility" | "shizuku"` 显式指定
- 通道健康状态：`available / degraded / failed`，由连续失败计数与心跳维护

## 6. 功能矩阵设置（checkbox）

- 设置页"功能设置"子页，**每个 MCP 功能一行**，两列 checkbox：`[x] a11y`、`[x] shizuku`
- 两列均未勾选 → 该工具不注册、不暴露
- 两列均勾选 → 由 ChannelRouter 按基准测试结果自动选择，且互为 fallback
- 只勾一列 → 固定使用该实现
- MCP `listTools` 返回动态生成的已启用工具列表
- 默认值：全部功能两列均勾选

## 7. MCP 工具清单（v1）

### 快照类
- `take_snapshot`：返回当前 UI 嵌套 JSON 树；参数 `channel`；可选 `focusedOnly`、`depthLimit`
- `take_screenshot`：PNG 返回；可选 `annotated: true` 在元素上绘制边框与编号；参数 `channel`、`scale`
- `wait_for_element`：按条件（text/desc/id 存在、出现/消失、超时）订阅事件流等待；参数 `timeoutMs`、`channel`

### 交互类
- `tap`：坐标或元素 id；参数 `x, y` 或 `elementId`、`channel`
- `swipe`：`x1, y1, x2, y2, durationMs`
- `long_press`：坐标或元素 id、`durationMs`
- `double_tap`：坐标或元素 id
- `type_text`：`text`（a11y 通道支持中文）、目标元素可选
- `press_key`：`keycode`（HOME/BACK/ENTER/VOLUME 等）、可选组合键

### 设备类
- `get_device_state`：前台应用、屏幕开关/分辨率/方向、电池、网络状态
- `list_installed_apps`：包名 + 应用名 + 版本（Shizuku 通道）

## 8. 快照 JSON 格式（v1 定稿）

edge-devtools 风格嵌套树，节点字段固定如下（不做扩展预留）：

```json
{
  "package": "com.example.app",
  "activity": "MainActivity",
  "screen": { "width": 1080, "height": 2400, "density": 3.0 },
  "timestamp": 1723543200000,
  "root": {
    "id": 1,
    "role": "FrameLayout",
    "text": null,
    "contentDesc": null,
    "resourceId": "content",
    "clickable": false,
    "focused": false,
    "selected": false,
    "enabled": true,
    "visible": true,
    "bounds": { "left": 0, "top": 0, "right": 1080, "bottom": 2400 },
    "children": [
      {
        "id": 2,
        "role": "Button",
        "text": "发送",
        "contentDesc": null,
        "resourceId": "com.example.app:id/btn_send",
        "clickable": true,
        "focused": false,
        "selected": false,
        "enabled": true,
        "visible": true,
        "bounds": { "left": 280, "top": 450, "right": 720, "bottom": 530 },
        "children": []
      }
    ]
  }
}
```

- `id` 为元素注册表中的稳定 ID（类似 CDP nodeId），同一元素在多次快照间保持稳定，供 tap/long_press 引用
- 注册表容量上限（如 2000 节点）防止失控

## 9. 前端 UI（MD3 模板套用）

### 9.1 首启引导（First-run Wizard）

1. 欢迎页：说明用途与风险
2. 授权 AccessibilityService（跳转系统设置，返回校验状态）
3. 引导启动 Shizuku：检测是否已安装/运行 → 引导无线调试配对步骤（逐步指引）
4. 设置访问令牌（自动生成 + 可修改）
5. 完成 → 进入主界面

### 9.2 主界面（5 个 Tab）

| Tab | 内容 |
|---|---|
| Server | 服务开关（启动/停止）、运行状态、监听地址与端口、token 展示/轮换、连接数、二维码（局域网快速接入） |
| Device | 设备信息（型号、Android 版本、分辨率、屏幕状态）、当前前台应用、通道健康状态（a11y 是否运行、Shizuku 是否连接） |
| Features | 功能矩阵 checkbox 子页 + 基准测试结果对比表 + "重新测试"按钮 |
| Logs | 日志查看器：MCP 调用记录、通道切换事件、错误信息 |
| About | 版本、许可、项目信息 |

- Material Design 3（Material You 动态取色），深色模式适配
- Server 状态横幅：权限缺失时显示警告与快捷引导

### 9.3 前台服务

- `foregroundServiceType: connectedDevice`
- 常驻通知：显示服务状态与监听地址，点击进入 App

## 10. 安全与远程接入

- 端点：`/mcp`（Streamable HTTP），绑定默认 `127.0.0.1`，可在设置中改为局域网
- 鉴权：Bearer token（启动引导时生成，可轮换）；所有工具调用校验
- 工具级启用开关：功能矩阵同时控制远程暴露面
- v1 不做：HTTPS 自签、隧道（Cloudflare/ngrok）——后置迭代

## 11. 错误处理与日志

- 工具返回结构化错误：错误码 + 人类可读信息 + 修复建议（如"a11y 服务未运行，请到设置-辅助功能开启，或使用 channel=shizuku"）
- 事件日志记录：MCP 调用（工具、参数摘要、耗时、通道）、通道切换、通道失败原因
- 日志在 App 内 Logs Tab 可查，滚动保留最近 2000 条

## 12. 测试策略

- MCP 协议验证：官方 MCP Inspector 连接 `http://<host>:<port>/mcp` 逐工具调用
- 单元测试：ChannelRouter 路由决策、快照解析、功能矩阵→工具列表映射
- 真机验证：双通道各功能实测，记录延迟对比；中文输入、WebView/Compose 场景 fallback 验证
- 手工回归清单：引导流程、权限拒绝路径、Shizuku 断开/重连

## 13. 里程碑（开发顺序）

| 里程碑 | 内容 | 产出 |
|---|---|---|
| M1 | 工程脚手架（Gradle、Compose MD3、基础导航） | 可运行空壳 App |
| M2 | **完整前端 UI（mock 数据驱动）**：引导 Wizard、5 Tab、功能矩阵、基准测试页、日志页 | UI 全量可用 |
| M3 | AccessibilityService + 实时元素注册表 + 事件流 | a11y 快照能力 |
| M4 | Shizuku 集成（rish 执行 + API 调用）+ uiautomator/input/screencap | shizuku 通道能力 |
| M5 | DeviceController 抽象 + ChannelRouter（基准测试、健康、路由） | 通道选择机制 |
| M6 | MCP Server 接入（Kotlin SDK + HTTP + 鉴权 + 动态工具列表） | 可远程调用 |
| M7 | 端到端联调 + MCP Inspector + 真机双通道验证 | v1 完成 |

## 14. 风险与对策

| 风险 | 对策 |
|---|---|
| a11y 服务被系统/用户关闭 | 通道健康检测 + Device Tab 状态显示 + 引导提示 |
| WebView/游戏内容 a11y 拿不到 | 自动 fallback uiautomator + 截图编号标注兜底 |
| Android 13+ "keep a11y service on" 弹窗 | 引导流程中说明 + 服务异常检测提示 |
| Shizuku 无线调试每次重启需重新启动 | Device Tab 显示 Shizuku 状态，一键引导重启 |
| Kotlin SDK 在 Android 端协程/生命周期坑 | M6 先用单连接场景跑通，MCP Inspector 验证 |
| 基准测试结果抖动 | 多轮取中位数、设置页可重测 |
