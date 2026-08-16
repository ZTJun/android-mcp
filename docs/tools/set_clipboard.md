# set_clipboard

## 功能
写入剪贴板文本。典型场景：agent 准备好一段内容（链接、账号、代码片段）后写入剪贴板，配合 `tap`/`type_text` 或用户手动粘贴完成落盘。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| text | string | 是 | — | 要写入的文本（缺省报「缺少 text」） |

### 返回
```json
{"ok": true}
```
失败（AccessibilityService 未连接）报 `IllegalStateException: AccessibilityService 未连接`，由 McpToolController 统一包装为错误响应。

### 通道语义
不依赖通道（无 `channel` 参数，不走 ChannelRouter）。写入经 a11y 服务上下文调用 `ClipboardManager.setPrimaryClip(ClipData.newPlainText("mcp", text))`。

### 操作矩阵
`operation=null`（纯 app 能力）——**恒注册**，不依赖功能矩阵勾选。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `ClipboardBridge.write(text)`
- Android API：`ClipboardManager.setPrimaryClip`、`ClipData.newPlainText`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsQuery.kt`、`core/a11y/ClipboardBridge.kt`、`core/a11y/McpAccessibilityService.kt`（current 实例供应）
- 限制：内容不进 AppLogger 日志（脱敏铁律）；写入后可用 `get_clipboard` 回读验证（App 前台时 source=direct）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call set_clipboard '{"text":"中文测试123"}'
```
响应摘录：
```json
{"ok":true}
```
随后回读：
```json
{"text":"中文测试123","source":"direct","note":"Android 10+ 后台读取限制；返回 null 可能是被拒或空剪贴板，可先聚焦输入框后重试"}
```
