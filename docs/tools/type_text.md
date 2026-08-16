# type_text

## 功能
向输入框输入文本（a11y 通道支持中文；shizuku 通道仅 ASCII）。未指定 elementId 时输入到当前聚焦输入框。典型场景：搜索框填词、表单填写、登录；中文输入务必走 a11y 通道。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| text | string | 是 | — | 要输入的文本（缺失抛「缺少 text」） |
| elementId | integer | 否 | — | 目标元素 ID（来自 take_snapshot）；不指定时输入到当前聚焦输入框 |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义
- **a11y**：`rootInActiveWindow` 按稳定 ID 路径下钻找 elementId（`findByStableId`），未指定则 `findFocus(FOCUS_INPUT)` 取当前聚焦输入框；两者皆无抛「未找到可输入目标（请先点击输入框聚焦，或指定 elementId）」。通过 `ACTION_SET_TEXT` + `ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE` 写入，**支持任意字符（含中文）**；`performAction` 返回 false 抛「a11y ACTION_SET_TEXT 失败」。
- **shizuku**：`input text '<转义文本>'`——**仅 ASCII**，含 `code > 127` 字符抛「input text 仅支持 ASCII；中文请使用 a11y 通道（channel=accessibility）」；文本单引号包裹、`'` 转义为 `'\''`。**忽略 elementId**（无法定位元素，只发到当前焦点）。
- **auto 路由**：基准首选 ∩ 启用矩阵，失败 fallback；若首选为 shizuku 而文本含中文，shizuku 抛错后自动 fallback a11y。forced ∈ 启用集时严格，∉ 时先试 forced 再 fallback。

### 操作矩阵
`Operation.TYPE_TEXT`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.typeText(text, elementId, forced)` → `AccessibilityController.typeText` / `ShizukuController.typeText`
- Android API：`AccessibilityNodeInfo.ACTION_SET_TEXT`、`ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE`、`performAction`、`findFocus(FOCUS_INPUT)`
- shell 命令：`input text '<转义文本>'`（仅 ASCII）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/router/ChannelRouter.kt`（typeText）、`core/a11y/AccessibilityController.kt`（typeText、findByStableId）、`core/shizuku/ShizukuController.kt`（typeText）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call type_text '{"text":"android mcp","channel":"auto"}'
python3 scripts/mcp.py call type_text '{"text":"你好，手机","channel":"accessibility"}'
```
响应摘录：
```json
{"ok":true}
```
未聚焦输入框时（a11y 通道）错误示例：
```json
{"error":"所有通道均失败: TYPE_TEXT (未找到可输入目标（请先点击输入框聚焦，或指定 elementId）)"}
```
