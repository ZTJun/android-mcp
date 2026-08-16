# open_app

## 功能
启动一个已安装的应用（输入包名）。典型场景：agent 需要进入设置改配置、打开目标 App 后再截图/取快照；可用 `list_installed_apps` 查询可用包名。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| package | string | 是 | — | 应用包名（如 com.android.settings），工具层校验正则 `^[a-zA-Z0-9._]+$`，不合法报「非法包名」 |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |

### 返回
```json
{"ok":true}
```
失败（未安装、包名非法、通道全失败）由 McpToolController 统一包装为错误响应。

### 通道语义
- **a11y**：`packageManager.getLaunchIntentForPackage()` 找启动入口（未安装或不可见抛「找不到应用…的启动入口」），加 `FLAG_ACTIVITY_NEW_TASK` 后 `startActivity()`。
- **shizuku**：`monkey -p <包名> -c android.intent.category.LAUNCHER 1`（经持久 shell）。
- auto：按功能矩阵/基准首选通道执行，失败 fallback。

### 操作矩阵
`Operation.OPEN_APP`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.openApp(pkg, forced)` → `AccessibilityController.openApp` / `ShizukuController.openApp`
- Android API：`PackageManager.getLaunchIntentForPackage`、`Context.startActivity`、`FLAG_ACTIVITY_NEW_TASK`
- shell 命令：`monkey -p '<包名>' -c android.intent.category.LAUNCHER 1`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsSystem.kt`、`core/router/ChannelRouter.kt`（openApp）、`core/a11y/AccessibilityController.kt`（openApp）、`core/shizuku/ShizukuController.kt`（openApp）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call open_app '{"package":"com.android.settings"}'
```
响应摘录：
```json
{"ok":true}
```
随后 `take_snapshot` 可见 `packageName: com.android.settings`。包名非法示例：
```json
{"error":"非法包名: com.1nvalid!!"}
```
