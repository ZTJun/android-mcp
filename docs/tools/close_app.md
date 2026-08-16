# close_app

## 功能
强制停止一个应用（force-stop，等价于系统设置里「强行停止」）。典型场景：清理目标 App 的状态后重新冷启动、结束后台占资源的进程。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| package | string | 是 | — | 应用包名（如 com.android.settings），工具层校验正则 `^[a-zA-Z0-9._]+$`，不合法报「非法包名」 |

### 返回
```json
{"ok":true}
```
失败（包名非法、通道失败）由 McpToolController 统一包装为错误响应。

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行：`am force-stop <包名>`。

> ⚠️ 注意：对 `io.androidmcp.app`（Android MCP 自身）调用会杀死 MCP server——会话全部丢失，客户端需重建 initialize（server 由前台服务自动恢复）。勿用于自毁。

### 操作矩阵
`Operation.CLOSE_APP`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 CLOSE_APP 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.closeApp(pkg)`（shizukuOnly）→ `ShizukuController.closeApp`
- shell 命令：`am force-stop '<包名>'`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsSystem.kt`、`core/router/ChannelRouter.kt`（closeApp）、`core/shizuku/ShizukuController.kt`（closeApp）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call close_app '{"package":"com.android.settings"}'
```
响应摘录：
```json
{"ok":true}
```
实测：调用后设置任务退出、焦点回到桌面（Launcher）。
