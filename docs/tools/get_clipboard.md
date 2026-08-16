# get_clipboard

## 功能
读取剪贴板文本（Android 10+ 后台读取受限；App 前台时直读）。典型场景：agent 需要读取用户复制的内容（如复制的链接/验证码）再继续后续操作。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| （无） | — | — | — | 本工具无参数，schema 为空对象 |

### 返回
```json
{
  "text": "hello mcp",
  "source": "direct",
  "note": "Android 10+ 后台读取限制；返回 null 可能是被拒或空剪贴板，可先聚焦输入框后重试"
}
```
- `text`：剪贴板文本；读不到为 null
- `source` 三态（direct 需 App 进程持有窗口焦点，MCP server 通常后台运行，实测多为 focus-window）：
  - `direct` —— 直读成功（App/无障碍窗口有焦点时典型）
  - `focus-window` —— 直读被拒，经可聚焦 overlay 窗口重试成功
  - `denied-or-empty` —— 两种路径都失败（被拒或剪贴板为空，二者无法区分）

### 通道语义
不依赖通道（无 `channel` 参数，不走 ChannelRouter）。两段式读取：先经 a11y 服务上下文直读 `ClipboardManager.primaryClip`；失败则创建 1×1 的 `TYPE_ACCESSIBILITY_OVERLAY` 可聚焦窗口（`FLAG_ALT_FOCUSABLE_IM`，IME 存在时也可获得焦点）抢焦点后等待 120ms 重读，读完立即移除窗口。

### 操作矩阵
`operation=null`（纯 app 能力）——**恒注册**，不依赖功能矩阵勾选。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `ClipboardBridge.read()`（直读 → overlay 重试）
- Android API：`ClipboardManager.getPrimaryClip`、`ClipData.Item.coerceToText`、`WindowManager.addView/removeView`（TYPE_ACCESSIBILITY_OVERLAY）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsQuery.kt`、`core/a11y/ClipboardBridge.kt`、`core/a11y/McpAccessibilityService.kt`（current 实例供应）
- 限制：Android 10+ 仅焦点窗口所属应用可读剪贴板，后台读取会被拒（与空剪贴板表现相同）；内容不进 AppLogger 日志（脱敏铁律）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call get_clipboard '{}'
```
响应摘录（App 前台、直读命中）：
```json
{"text":"中文测试123","source":"direct","note":"Android 10+ 后台读取限制；返回 null 可能是被拒或空剪贴板，可先聚焦输入框后重试"}
```
读不到时：
```json
{"text":null,"source":"denied-or-empty","note":"Android 10+ 后台读取限制；返回 null 可能是被拒或空剪贴板，可先聚焦输入框后重试"}
```
