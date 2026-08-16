# open_notifications

## 功能
展开系统通知栏（notification shade）。典型场景：agent 主动拉下通知栏查看/交互通知，或配合截图确认通知到达。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义
- **a11y**：`performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)`，直接展开通知栏。
- **shizuku**：`cmd statusbar expand-notifications`（经持久 shell）。
- auto：按功能矩阵/基准首选通道执行，失败 fallback。

### 操作矩阵
`Operation.GLOBAL_ACTION`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.globalAction("notifications", forced)` → `AccessibilityController.globalAction` / `ShizukuController.globalAction`
- Android API：`AccessibilityService.performGlobalAction`、`GLOBAL_ACTION_NOTIFICATIONS`
- shell 命令：`cmd statusbar expand-notifications`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsSystem.kt`、`core/router/ChannelRouter.kt`（globalAction）、`core/a11y/AccessibilityController.kt`（globalAction）、`core/shizuku/ShizukuController.kt`（globalAction）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call open_notifications '{}'
```
响应摘录：
```json
{"ok":true}
```
随后快照可见前台为 `com.android.systemui` 的 `notification_panel`。收起可 `press_key {"key":"home"}`。
