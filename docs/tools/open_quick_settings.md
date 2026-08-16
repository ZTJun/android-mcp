# open_quick_settings

## 功能
展开快捷设置（Quick Settings）面板。典型场景：agent 需要查看/切换 WLAN、蓝牙、飞行模式等系统开关的状态。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```

### 通道语义（两通道结果不同，注意）
- **a11y**：`performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)`，**直接展开快捷设置面板**。
- **shizuku**：`cmd statusbar expand-settings`，**展开系统设置面板**——AOSP shell 无 QS 直达子命令（实测 `expand-quicksettings` 不存在、报 usage 且 exit 0 伪装成功），此为 AOSP 该通道最接近的官方子命令。
- auto：按功能矩阵/基准首选通道执行，失败 fallback。

### 操作矩阵
`Operation.GLOBAL_ACTION`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.globalAction("quick_settings", forced)` → `AccessibilityController.globalAction` / `ShizukuController.globalAction`
- Android API：`AccessibilityService.performGlobalAction`、`GLOBAL_ACTION_QUICK_SETTINGS`
- shell 命令：`cmd statusbar expand-settings`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsSystem.kt`、`core/router/ChannelRouter.kt`（globalAction）、`core/a11y/AccessibilityController.kt`（globalAction）、`core/shizuku/ShizukuController.kt`（globalAction）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call open_quick_settings '{"channel":"accessibility"}'
python3 scripts/mcp.py call open_quick_settings '{"channel":"shizuku"}'
```
响应摘录：
```json
{"ok":true}
```
a11y 通道直接展开快捷设置；shizuku 通道展开系统设置面板（AOSP shell 限制）。收起可 `press_key {"key":"home"}`。
