# long_press

## 功能
长按坐标或元素（elementId 优先于 x/y）。典型场景：打开上下文菜单、触发拖拽手柄、图标长按进编辑态（卸载/移动）。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| x | integer | 否 | — | 屏幕 x 坐标（未提供 elementId 时必填；缺 x 或 elementId 抛「缺少 x 或 elementId」） |
| y | integer | 否 | — | 屏幕 y 坐标（未提供 elementId 时必填） |
| elementId | integer | 否 | — | 元素 ID（来自 take_snapshot），与 x/y 二选一；提供时长按元素边界中心 |
| durationMs | integer | 否 | 800 | 长按时长（毫秒） |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义
- **elementId 模式**：经 `router.snapshot()` 取元素中心，再走普通长按。
- **a11y**：`GestureDescription` 单点笔画、时长为 durationMs，`dispatchGesture` 返回 false 抛「a11y dispatchGesture 失败」。
- **shizuku**：用 `input swipe <x> <y> <x> <y> <durationMs>` 实现（起点=终点即按住不动）。
- **auto 路由**：基准首选 ∩ 启用矩阵，失败 fallback；forced ∈ 启用集时严格，∉ 时先试 forced 再 fallback。

### 操作矩阵
`Operation.LONG_PRESS`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.longPress(x, y, durationMs, forced)` → `AccessibilityController.longPress` / `ShizukuController.longPress`
- Android API：`GestureDescription.StrokeDescription`（单点、持续 durationMs）、`AccessibilityService.dispatchGesture`
- shell 命令：`input swipe <x> <y> <x> <y> <durationMs>`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/tools/ToolKit.kt`（coordsSchema）、`core/router/ChannelRouter.kt`（longPress）、`core/a11y/AccessibilityController.kt`（longPress）、`core/shizuku/ShizukuController.kt`（longPress）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call long_press '{"x":540,"y":1200,"durationMs":1000}'
python3 scripts/mcp.py call long_press '{"elementId":123456789}'
```
响应摘录：
```json
{"ok":true}
```
