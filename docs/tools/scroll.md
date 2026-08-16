# scroll

## 功能
按方向滚动一屏（屏幕中心起止的方向滑动）；`direction=up` 时内容上移。典型场景：在长列表（设置、网页、通知）中翻页，替代多次手动 swipe。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| direction | string | 是 | — | 滚动方向: up/down/left/right（非法值抛 IllegalArgumentException） |
| ratio | number | 否 | 0.6 | 滑动距离占屏幕高度/宽度的比例（direction 为 up/down 时按高度、left/right 时按宽度） |
| durationMs | integer | 否 | 300 | 滑动时长（毫秒） |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义
- 屏幕尺寸取 `Resources.getSystem().displayMetrics`，经 `ScrollGeometry.compute(width, height, direction, ratio)` 计算起止坐标（起点=屏幕中心向滑动反方向偏移半跨、终点=对称点，即「屏幕中心起止的方向滑动」），再走 `router.swipe(x1,y1,x2,y2,duration)`。
- **a11y**：`GestureDescription` 单笔画 `dispatchGesture`。
- **shizuku**：`input swipe <x1> <y1> <x2> <y2> <durationMs>`。
- auto：按功能矩阵/基准首选通道执行，失败 fallback。

### 操作矩阵
`Operation.SWIPE`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`（复用 swipe 工具的矩阵行）。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `ScrollGeometry.compute` → `router.swipe` → `AccessibilityController.swipe` / `ShizukuController.swipe`
- 纯逻辑：`ScrollGeometry.compute(width, height, direction, ratio): ScrollPlan(x1,y1,x2,y2)`（非法 direction 抛 `IllegalArgumentException("direction 需为 up/down/left/right")`；span 最小 1px）
- Android API：`AccessibilityService.dispatchGesture`、`GestureDescription.StrokeDescription`
- shell 命令：`input swipe <x1> <y1> <x2> <y2> <durationMs>`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsGesture.kt`、`core/mcp/ScrollGeometry.kt`、`core/router/ChannelRouter.kt`（swipe）、`core/a11y/AccessibilityController.kt`（swipe）、`core/shizuku/ShizukuController.kt`（swipe）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call scroll '{"direction":"up"}'
python3 scripts/mcp.py call scroll '{"direction":"down","ratio":0.4,"durationMs":500}'
```
响应摘录：
```json
{"ok":true}
```
实测：设置页滚动前后快照树哈希变化（`direction=up` 内容上移）。
