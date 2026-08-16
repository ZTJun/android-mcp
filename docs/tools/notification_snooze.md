# notification_snooze

## 功能
小睡通知：暂时隐藏一条通知，`duration_ms` 后自动重新出现。典型场景：稍后处理的通知（如"一小时后提醒我"），先移除干扰、到期自动恢复。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| notification_id | string | 是 | — | 通知 ID，来自 notification_list 的 `id` 字段（必须为 6 位 hex） |
| duration_ms | integer | 否 | 900000（15 分钟） | 小睡时长（毫秒），必须为正数 |

参数校验：缺少 id 报 `缺少 notification_id`；格式不符报 `notification_id 必须为 6 位 hex 字符（来自 notification_list 的 id 字段）`；`duration_ms <= 0` 报 `duration_ms 必须为正数`。

### 返回
```json
{ "ok": true }
```
失败时为 MCP isError 响应：
```json
{ "error": "通知不存在: 5e4e7a" }
```

### 通道语义
无 channel 参数，内部按可用性选择：
- NLS 已授权 → 主通道：按 id 反查 key 后 `snoozeNotification(key, durationMs)`
- NLS 未授权 + 矩阵启用 shizuku → 副通道：`cmd notification snooze --for <ms> '<key>'`（key 单引号包裹 + `'\''` 转义；A14 实测存在该子命令），失败报 `cmd notification snooze 失败(<exitCode>)`
- 两者都不可用 → 报 `"副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）"`
- 副通道按 id 反查 key 需重跑 `cmd notification list`（SHA-256 匹配），找不到报 `通知不存在: <id>`（小睡中的通知同样会因不在活动列表而报此错）

### 注册条件
NOTIFICATIONS 特殊注册条件：NLS 已授权（`listenerGranted=true`）**或**功能矩阵启用了 NOTIFICATIONS 的 shizuku 通道；两者都不满足时工具不出现。NLS 授权状态变化会自动重新同步工具列表。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → NLS 走 `NotificationProvider.snooze(id, ms)` → `McpNotificationListenerService.snoozeByKey(key, ms)`；副通道走 `ShizukuManager.runShell` 持久 shell
- Android API：NotificationListenerService.snoozeNotification(String key, long durationMs)（NLS 实例方法）
- shell 命令（副通道）：`cmd notification snooze --for <msec> <notification-key>`（Android 12+ NotificationShellCmd，A14 实测）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`、`core/notification/NotificationProvider.kt`、`core/notification/McpNotificationListenerService.kt`、`core/notification/NotificationDumpParser.kt`（副通道 id→key 反查）、`core/mcp/McpToolController.kt`（注册分支）
- 限制：副通道仅小睡能力（无 dismiss/open/action）；小睡中的通知从活动列表消失，重复 snooze 会报"通知不存在"；通知内容不进日志

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call notification_snooze '{"notification_id":"f16da9","duration_ms":4000}'
```
响应摘录（MCP 方法 `tools/call`）：
```json
{ "ok": true }
```
实测（Android 14）：
- NLS 通道：调用后通知从 `cmd notification list` 消失，4 秒后自动重现
- 副通道（未授权）：`cmd notification snooze` 生效，通知从活动列表消失
未授权 + shizuku 矩阵未启用的引导错：
```json
{ "error": "副通道仅支持列表读取：请授予通知使用权（Android 13+ 需先在应用信息中允许受限设置）" }
```
