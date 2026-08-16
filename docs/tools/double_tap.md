# double_tap

## 功能
双击坐标或元素（elementId 优先于 x/y）。典型场景：双击放大图片/地图、触发票房类 App 的「双击喜欢」。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| x | integer | 否 | — | 屏幕 x 坐标（未提供 elementId 时必填；缺 x 或 elementId 抛「缺少 x 或 elementId」） |
| y | integer | 否 | — | 屏幕 y 坐标（未提供 elementId 时必填） |
| elementId | integer | 否 | — | 元素 ID（来自 take_snapshot），与 x/y 二选一；提供时双击元素边界中心 |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义
- **elementId 模式**：经 `router.snapshot()` 取元素中心，再走普通双击。
- **a11y**：同一路径两笔画（第一笔 0–50ms，第二笔 80–50ms，间隔约 30ms），一次 `dispatchGesture` 完成。
- **shizuku**：`input tap <x> <y> && input tap <x> <y>`（连续两次 tap）。
- **auto 路由**：基准首选 ∩ 启用矩阵，失败 fallback；forced ∈ 启用集时严格，∉ 时先试 forced 再 fallback。
- 注：双击间隔为各通道内置固定值，无 durationMs 参数。

### 操作矩阵
`Operation.DOUBLE_TAP`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.doubleTap(x, y, forced)` → `AccessibilityController.doubleTap` / `ShizukuController.doubleTap`
- Android API：`GestureDescription.Builder.addStroke` ×2（同 path 两次 stroke）、`AccessibilityService.dispatchGesture`
- shell 命令：`input tap <x> <y> && input tap <x> <y>`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/tools/ToolKit.kt`（coordsSchema）、`core/router/ChannelRouter.kt`（doubleTap）、`core/a11y/AccessibilityController.kt`（doubleTap）、`core/shizuku/ShizukuController.kt`（doubleTap）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call double_tap '{"x":540,"y":960}'
python3 scripts/mcp.py call double_tap '{"elementId":123456789}'
```
响应摘录：
```json
{"ok":true}
```
