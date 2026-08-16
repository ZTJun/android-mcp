# notification_dismiss

## 功能
关闭（清除）一条活动通知，等价于用户手动滑掉通知。典型场景：处理完某条通知后将其移除，再 `notification_list` 时不再出现。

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
{ "error": "通知不存在: 216c29" }
```

### 通道语义
仅 NLS 主通道可用（无 channel 参数）：按 id 反查 key 后调用 NLS 的 `cancelNotification(key)`。
- NLS 未授权 → 报 `"副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"`
- id 不存在 → 报 `通知不存在: <id>`（副通道也没有 cancel 能力，`cmd notification` 无 dismiss 子命令）

### 注册条件
NOTIFICATIONS 特殊注册条件：NLS 已授权（`listenerGranted=true`）**或**功能矩阵启用了 NOTIFICATIONS 的 shizuku 通道；两者都不满足时工具不出现。NLS 授权状态变化会自动重新同步工具列表。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `NotificationProvider.dismiss(id)` → `McpNotificationListenerService.cancelByKey(key)`
- Android API：NotificationListenerService.cancelNotification(String key)（NLS 实例方法，仅授权后系统绑定可用）
- shell 命令（副通道）：无（AOSP `NotificationShellCmd` 无 cancel/dismiss 子命令，副通道不支持本操作）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`、`core/notification/NotificationProvider.kt`、`core/notification/McpNotificationListenerService.kt`、`core/mcp/McpToolController.kt`（注册分支）
- 限制：仅能关闭当前活动的通知（小睡/稍后提醒状态的通知不在活动列表，先 list 确认）；通知内容不进日志

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call notification_dismiss '{"notification_id":"216c29"}'
```
响应摘录（MCP 方法 `tools/call`）：
```json
{ "ok": true }
```
实测（Android 14）：调用后 `cmd notification list` 中该 key 消失（计数 1→0），再 `notification_list` 不再包含该通知。
未授权场景的引导错：
```json
{ "error": "副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）" }
```
