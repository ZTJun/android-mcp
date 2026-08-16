# notification_open

## 功能
打开通知：触发该通知的 contentIntent 拉起对应应用（如点击消息通知进入聊天页）。典型场景：`notification_list` 发现一条消息通知后，用其 `id` 直接打开来源应用。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| notification_id | string | 是 | — | 通知 ID，来自 notification_list 的 `id` 字段（必须为 6 位 hex） |

参数校验：缺少报 `缺少 notification_id`；格式不符报 `notification_id 必须为 6 位 hex 字符（来自 notification_list 的 id 字段）`。

### 返回
```json
{ "ok": true }
```
失败时为 MCP isError 响应：
```json
{ "error": "通知不存在: 606024" }
```

### 通道语义
仅 NLS 主通道可用（无 channel 参数）：`contentIntent.send()`，Android 14+ 附 BAL 显式放行选项（后台拉起目标 App）。
- NLS 未授权 → 报 `"副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"`
- 通知无 contentIntent → 报 `该通知无内容 Intent`；PendingIntent 已失效 → 报 `通知内容 Intent 已失效: …`

### 注册条件
NOTIFICATIONS 特殊注册条件：NLS 已授权（`listenerGranted=true`）**或**功能矩阵启用了 NOTIFICATIONS 的 shizuku 通道；两者都不满足时工具不出现。NLS 授权状态变化会自动重新同步工具列表。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `NotificationProvider.open(id)`（按 id 反查 sbn → contentIntent.send）
- Android API：NotificationListenerService（经 provider 持有的实例）、PendingIntent.send、ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)（API 34+ BAL）
- shell 命令（副通道）：无（副通道不支持本操作）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`、`core/notification/NotificationProvider.kt`、`core/mcp/McpToolController.kt`（注册分支）
- 限制：依赖通知携带 contentIntent（系统通知多具备、部分 App 无）；副通道无 `cmd notification` 打开子命令；通知内容不进日志

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call notification_open '{"notification_id":"8f37ff"}'
```
响应摘录（MCP 方法 `tools/call`）：
```json
{ "ok": true }
```
实测（Android 14）：对系统通知（id=8f37ff）调用后目标 Activity 被拉起至前台（BAL 放行生效）。
未授权场景的引导错：
```json
{ "error": "副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）" }
```
