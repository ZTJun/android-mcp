# list_installed_apps

## 功能
列出用户安装的已启用应用包名（Shizuku 专属）。典型场景：`open_app` 前查询可用包名、盘点设备 App 清单、核对某 App 是否安装。

## API 细节

### 参数
无参数。

### 返回
```json
{"apps":["com.android.settings","com.example.app"],"count":2}
```
- `apps`：包名字符串数组（`package:` 前缀已剥离，按 `pm` 输出顺序）
- `count`：包名数量

### 通道语义
- **仅 shizuku**：`shizukuOnly(Operation.LIST_APPS)`——先校验启用矩阵中 SHIZUKU 已勾选，未勾选抛 `FeatureDisabledException`（「功能未启用: LIST_APPS（请在设置中至少勾选一个通道实现）」），无 fallback、无 auto 路由。
- a11y 无该操作实现（`Operation.LIST_APPS.supportedChannels={SHIZUKU}`，功能矩阵中 a11y 列灰显）。

### 操作矩阵
`Operation.LIST_APPS`，`supportedChannels={SHIZUKU}`。SHIZUKU 未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.listInstalledApps()` → `shizukuOnly(Operation.LIST_APPS)` → `ShizukuController.listInstalledApps`
- Android API：无（shell 命令 + 纯解析）
- shell 命令：`pm list packages -3 -e`（`-3` 第三方/用户安装，`-e` 已启用），exit 非 0 抛「pm list packages 失败」
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/router/ChannelRouter.kt`（listInstalledApps/shizukuOnly）、`core/router/Channel.kt`（Operation.LIST_APPS）、`core/shizuku/ShizukuController.kt`（listInstalledApps）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call list_installed_apps '{}'
```
响应摘录：
```json
{"apps":["com.android.settings","com.android.chrome","com.example.app"],"count":3}
```
未启用 SHIZUKU 时错误示例：
```json
{"error":"功能未启用: LIST_APPS（请在设置中至少勾选一个通道实现）"}
```
