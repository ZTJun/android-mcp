# notification_action

## 功能
触发通知的内置操作按钮（actionIntent），如"标记已读""播放/暂停""回复（打开回复界面）"。典型场景：`notification_list` 返回 `actions` 数组后，按 `index` 执行对应按钮。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| notification_id | string | 是 | — | 通知 ID，来自 notification_list 的 `id` 字段（必须为 6 位 hex） |
| action_index | integer | 是 | — | 操作序号，来自 notification_list 的 `actions[].index` |

参数校验：缺少 id 报 `缺少 notification_id`；格式不符报 `notification_id 必须为 6 位 hex 字符（来自 notification_list 的 id 字段）`；缺少 index 报 `缺少 action_index`。

### 返回
```json
{ "ok": true }
```
失败时为 MCP isError 响应：
```json
{ "error": "操作序号越界: 2（共 1 个）" }
```

### 通道语义
仅 NLS 主通道可用（无 channel 参数）：按 id 反查 sbn，取 `notification.actions[action_index]` 的 actionIntent 发送，Android 14+ 附 BAL 显式放行选项。
- NLS 未授权 → 报 `"副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"`
- id 不存在 → 报 `通知不存在: <id>`；序号越界 → 报 `操作序号越界: <index>（共 <N> 个）`
- 操作无 Intent → 报 `该操作无可发送 Intent`；Intent 已失效 → 报 `操作 Intent 已失效: …`

### 注册条件
NOTIFICATIONS 特殊注册条件：NLS 已授权（`listenerGranted=true`）**或**功能矩阵启用了 NOTIFICATIONS 的 shizuku 通道；两者都不满足时工具不出现。NLS 授权状态变化会自动重新同步工具列表。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `NotificationProvider.action(id, index)`（action.actionIntent.send）
- Android API：NotificationListenerService（经 provider 持有的实例）、Notification.Action.actionIntent、PendingIntent.send、ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)（API 34+ BAL）
- shell 命令（副通道）：无（副通道 dump 无法恢复 actionIntent，不支持本操作）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`、`core/notification/NotificationProvider.kt`、`core/mcp/McpToolController.kt`（注册分支）
- 限制：`actions` 仅在 NLS 主通道提供（副通道条目恒为空数组），故本工具本质上依赖 NLS 授权；`action_index` 对应按钮语义由来源 App 决定，agent 应结合 `actions[].title` 判断；通知内容不进日志

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call notification_action '{"notification_id":"0dcb10","action_index":0}'
```
响应摘录（MCP 方法 `tools/call`）：
```json
{ "ok": true }
```
未授权场景的引导错（本工具副通道不支持）：
```json
{ "error": "副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）" }
```
