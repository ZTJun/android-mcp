# notification_list

## 功能
列出当前所有活动通知，NLS 主通道与 Shizuku 副通道合并、按 key 去重、postTime 倒序。典型场景：agent 检查设备上待处理的通知（消息、系统提示），拿到每条通知的 6 位 hex `id` 供后续 open/dismiss/snooze/action/reply 使用。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| （无） | — | — | — | 本工具无参数，schema 为空对象 |

### 返回
```json
{
  "notifications": [
    {
      "id": "0dcb10",
      "package": "com.android.shell",
      "app": "Shell",
      "title": "测试标题",
      "text": "消息内容",
      "bigText": "长文本内容",
      "postTime": 1786846677116,
      "canReply": true,
      "actions": [
        { "index": 0, "title": "回复" }
      ]
    }
  ],
  "count": 1,
  "channels": { "nls": true, "shizuku": true },
  "note": "NLS 主通道 + Shizuku 副通道合并（按 key 去重）。Android 15 起敏感通知在 NLS 侧可能被系统遮蔽（标题/文本隐藏），副通道可读全文。通知内容仅在此响应中出现，不落日志。"
}
```
- `id`：通知稳定标识 = SHA-256(key) 前 6 位 hex（key 形如 `0|pkg|id|tag|uid`），两条通道同一通知 id 一致；App 重装导致 uid 变化时 id 会变
- `title`/`text`/`bigText` 可能为 `null`（通知无对应内容）；`postTime` 为 epoch 毫秒（副通道取 dump 的 `when=` 字段，缺失为 0）
- `canReply`/`actions`：仅 NLS 主通道提供真实值（副通道条目恒 `canReply=false`、`actions=[]`）
- `channels`：本次结果实际启用的通道（nls/shizuku 布尔值）

### 通道语义
无 `channel` 参数，不走 ChannelRouter 矩阵路由；内部固定执行合并策略：
- NLS 已授权 + 矩阵启用 shizuku → 双通道合并（key 去重，NLS 条目优先保留）
- 仅其一可用 → 单通道；某通道失败仅降级（`channels` 对应 false），不整体报错
- 副通道 = `cmd notification list` + 逐条 `cmd notification get`，单条失败/无内容静默跳过；本 App 自身通知与 ranker 伪记录（key 第 6 段为 `ranker_group`）两边均过滤

### 注册条件
NOTIFICATIONS 特殊注册条件：NLS 已授权（`listenerGranted=true`）**或**功能矩阵启用了 NOTIFICATIONS 的 shizuku 通道；两者都不满足时工具不出现。NLS 授权状态变化会自动重新同步工具列表。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `ToolsNotification.mergedList()`（NLS 走 `NotificationProvider.active()`；副通道走 Shizuku 持久 shell）
- Android API：NotificationListenerService（activeNotifications 播种 + onNotificationPosted/Removed 增量）、StatusBarNotification.extras（EXTRA_TITLE/TEXT/BIG_TEXT）、PackageManager.loadLabel、JVM MessageDigest（SHA-256）
- shell 命令（副通道）：`cmd notification list`、`cmd notification get '<key>'`（key 单引号包裹 + `'\''` 转义）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNotification.kt`、`core/notification/NotificationProvider.kt`、`core/notification/McpNotificationListenerService.kt`、`core/notification/NotificationDumpParser.kt`、`core/mcp/McpToolController.kt`（注册分支）
- 限制：Android 15 起敏感通知在 NLS 侧被系统遮蔽（标题/文本隐藏），副通道 shell dump（redact=false）可读全文；Android 13+ 侧载应用首次授予通知使用权可能被受限设置拦截；通知内容不进 AppLogger（脱敏铁律，仅记条数与通道健康）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call notification_list '{}'
```
响应摘录（MCP 方法 `tools/call`；未授权 + shizuku 副通道场景）：
```json
{
  "notifications": [
    {
      "id": "5e4e7a",
      "package": "com.android.shell",
      "app": "Shell",
      "title": "副通道测试",
      "text": "内容副通道",
      "bigText": "长文本副通道",
      "postTime": 1786847199020,
      "canReply": false,
      "actions": []
    }
  ],
  "count": 1,
  "channels": { "nls": false, "shizuku": true },
  "note": "NLS 主通道 + Shizuku 副通道合并（按 key 去重）。Android 15 起敏感通知在 NLS 侧可能被系统遮蔽（标题/文本隐藏），副通道可读全文。通知内容仅在此响应中出现，不落日志。"
}
```
