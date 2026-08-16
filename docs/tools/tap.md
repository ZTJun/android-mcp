# tap

## 功能
点击屏幕坐标或 UI 元素中心（elementId 优先于 x/y）。典型场景：先 `take_snapshot` 取元素 id 再点击（元素变动后仍命中），或已知坐标时直接点击。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| x | integer | 否 | — | 屏幕 x 坐标（未提供 elementId 时必填；缺 x 或 elementId 抛「缺少 x 或 elementId」） |
| y | integer | 否 | — | 屏幕 y 坐标（未提供 elementId 时必填，缺 y 抛「缺少 y」） |
| elementId | integer | 否 | — | 元素 ID（来自 take_snapshot），与 x/y 二选一；提供时点击元素边界中心、忽略 x/y |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```
失败（坐标缺失、elementId 不存在、通道全失败）由 McpToolController 统一包装为错误响应。

### 通道语义
- **elementId 模式**：先经 `router.snapshot()`（auto 路由）重建/取快照，按稳定 ID 查找节点取 `bounds` 中心再走普通点击；id 不存在抛「元素 <id> 不存在（请先 take_snapshot）」。
- **a11y**：`GestureDescription` 单点笔画（50ms），`dispatchGesture` 在服务主线程执行，返回 false 抛「a11y dispatchGesture 失败」。
- **shizuku**：`input tap <x> <y>`（经持久 shell，exit 非 0 抛错）。
- **auto 路由**：首选通道 = 基准首选 ∩ 启用矩阵（无基准取启用集首项），失败按顺序 fallback；两通道全败抛 `ChannelFailureException`。forced ∈ 启用集时严格（失败即抛），∉ 时先试 forced 再 fallback 启用集。启用集为空抛 `FeatureDisabledException`。

### 操作矩阵
`Operation.TAP`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → （elementId 模式）`ToolKit.elementCenter` → `router.tap(x, y, forced)` → `AccessibilityController.tap` / `ShizukuController.tap`
- Android API：`GestureDescription.Builder`/`StrokeDescription`、`AccessibilityService.dispatchGesture`（主线程 `withService`）
- shell 命令：`input tap <x> <y>`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/tools/ToolKit.kt`（coordsSchema/elementCenter）、`core/router/ChannelRouter.kt`（tap）、`core/a11y/AccessibilityController.kt`（tap）、`core/shizuku/ShizukuController.kt`（tap）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call tap '{"elementId":123456789}'
python3 scripts/mcp.py call tap '{"x":540,"y":1200}'
```
响应摘录：
```json
{"ok":true}
```
