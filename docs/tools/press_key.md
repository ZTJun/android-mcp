# press_key

## 功能
模拟系统按键（home/back/enter/tab/menu/recents/app_switch/delete/volume_up/volume_down/power/space/escape/dpad_up/dpad_down/dpad_left/dpad_right）。典型场景：返回上一页、回桌面、多任务切换、方向键导航。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| key | string | 是 | — | 按键名，枚举全集以 KeyCodes.map 为准：home/back/enter/tab/menu/recents/app_switch/delete/volume_up/volume_down/power/space/escape/dpad_up/dpad_down/dpad_left/dpad_right（recents 与 app_switch 同义，均映射 KEYCODE_APP_SWITCH）。未知键抛 IllegalArgumentException「未知按键: …，可选: …」 |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```
`ok` 为实际执行通道的返回值（shizuku 恒 true；a11y 仅支持的键返回 true，不支持返回 false 并触发 fallback，见通道语义）。

### 通道语义
- **a11y**：仅 back、home、app_switch（recents）有对应全局动作（`GLOBAL_ACTION_BACK/HOME/RECENTS`），`performGlobalAction` 成功返回 true；其余键返回 **false**——router 以 `isSuccess = { it }` 判定为 declined，**自动 fallback shizuku**；若 a11y 为唯一启用通道且键不支持，抛 `ChannelFailureException`。
- **shizuku**：`input keyevent <keycode>`（AOSP 标准 keycode），恒返回 true。
- **auto 路由**：基准首选 ∩ 启用矩阵，失败 fallback；forced ∈ 启用集时严格，∉ 时先试 forced 再 fallback。

### 操作矩阵
`Operation.PRESS_KEY`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `KeyCodes.map` 查表 → `router.pressKey(keycode, forced)`（`isSuccess = { it }`）→ `AccessibilityController.pressKey` / `ShizukuController.pressKey`
- Android API：`AccessibilityService.performGlobalAction`（BACK/HOME/RECENTS/NOTIFICATIONS 映射，NOTIFICATIONS 分支当前无键名可达）、`android.view.KeyEvent.KEYCODE_*`
- shell 命令：`input keyevent <keycode>`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/ToolDefinitions.kt`（KeyCodes.map）、`core/router/ChannelRouter.kt`（pressKey）、`core/a11y/AccessibilityController.kt`（pressKey）、`core/shizuku/ShizukuController.kt`（pressKey）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call press_key '{"key":"back"}'
python3 scripts/mcp.py call press_key '{"key":"home","channel":"shizuku"}'
```
响应摘录：
```json
{"ok":true}
```
未知按键错误示例：
```json
{"error":"未知按键: f1，可选: [app_switch, back, delete, dpad_down, dpad_left, dpad_right, dpad_up, enter, escape, home, menu, power, recents, space, tab, volume_down, volume_up]"}
```
