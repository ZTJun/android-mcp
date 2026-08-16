# swipe

## 功能
从 (x1,y1) 滑动到 (x2,y2)，durationMs 为时长。典型场景：列表翻页、下拉刷新、解锁滑动、拖拽；`scroll` 工具是其「屏幕中心起止」的封装。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| x1 | integer | 是 | — | 起点 x |
| y1 | integer | 是 | — | 起点 y |
| x2 | integer | 是 | — | 终点 x |
| y2 | integer | 是 | — | 终点 y |
| durationMs | integer | 否 | 300 | 滑动时长（毫秒） |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义
- **a11y**：`GestureDescription` 单笔画（moveTo→lineTo，时长 durationMs），`dispatchGesture` 返回 false 抛「a11y dispatchGesture 失败」。
- **shizuku**：`input swipe <x1> <y1> <x2> <y2> <durationMs>`。
- **auto 路由**：基准首选 ∩ 启用矩阵，失败 fallback；forced ∈ 启用集时严格，∉ 时先试 forced 再 fallback。

### 操作矩阵
`Operation.SWIPE`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`（`scroll` 工具复用同一矩阵行）。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.swipe(x1, y1, x2, y2, durationMs, forced)` → `AccessibilityController.swipe` / `ShizukuController.swipe`
- Android API：`GestureDescription.StrokeDescription`（path、起始偏移、时长）、`AccessibilityService.dispatchGesture`
- shell 命令：`input swipe <x1> <y1> <x2> <y2> <durationMs>`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/router/ChannelRouter.kt`（swipe）、`core/a11y/AccessibilityController.kt`（swipe）、`core/shizuku/ShizukuController.kt`（swipe）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call swipe '{"x1":540,"y1":1600,"x2":540,"y2":600,"durationMs":300}'
```
响应摘录：
```json
{"ok":true}
```
