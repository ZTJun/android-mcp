# notification_reply

## 功能
回复通知：对第一个支持内联回复的操作（remoteInputs 非空）填入文本并发送。典型场景：`notification_list` 显示 `canReply=true` 的消息类通知时，直接回复而无需进入应用。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| notification_id | string | 是 | — | 通知 ID，来自 notification_list 的 `id` 字段（必须为 6 位 hex） |
| text | string | 是 | — | 回复文本 |

参数校验：缺少 id 报 `缺少 notification_id`；格式不符报 `notification_id 必须为 6 位 hex 字符（来自 notification_list 的 id 字段）`；缺少 text 报 `缺少 text`。

### 返回
```json
{ "ok": true }
```
失败时为 MCP isError 响应：
```json
{ "error": "该通知无可回复操作" }
```

### 通道语义
仅 NLS 主通道可用（无 channel 参数）：按 id 反查 sbn，取第一个 `remoteInputs != null` 的 action，用 `RemoteInput.addResultsToIntent` 组装回复 Intent 后发送，Android 14+ 附 BAL 显式放行选项。
- NLS 未授权 → 报 `"副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"`
- id 不存在 → 报 `通知不存在: <id>`；无 remoteInputs 的 action → 报 `该通知无可回复操作`
- 回复操作无 Intent → 报 `回复操作无可发送 Intent`；Intent 已失效 → 报 `回复 Intent 已失效: …`

### 注册条件
NOTIFICATIONS 特殊注册条件：NLS 已授权（`listenerGranted=true`）**或**功能矩阵启用了 NOTIFICATIONS 的 shizuku 通道；两者都不满足时工具不出现。NLS 授权状态变化会自动重新同步工具列表。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `NotificationProvider.reply(id, text)`（RemoteInput.addResultsToIntent + action.actionIntent.send）
- Android API：NotificationListenerService（经 provider 持有的实例）、Notification.Action.remoteInputs、RemoteInput.addResultsToIntent、Bundle.putCharSequence（按 remoteInput 的 resultKey 写入）、PendingIntent.send、ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)（API 34+ BAL）
- shell 命令（副通道）：无（副通道 dump 无法恢复 remoteInputs/actionIntent，不支持本操作）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`、`core/notification/NotificationProvider.kt`、`core/mcp/McpToolController.kt`（注册分支）
- 限制：仅作用于第一个支持回复的操作（多 remoteInput 场景语义由来源 App 决定）；`canReply` 仅在 NLS 主通道提供（副通道条目恒 false），本工具本质上依赖 NLS 授权；通知内容不进日志

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call notification_reply '{"notification_id":"0dcb10","text":"收到，马上处理"}'
```
响应摘录（MCP 方法 `tools/call`）：
```json
{ "ok": true }
```
未授权场景的引导错（本工具副通道不支持）：
```json
{ "error": "副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）" }
```
