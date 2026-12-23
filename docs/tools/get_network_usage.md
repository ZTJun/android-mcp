# get_network_usage

## 功能
获取设备当前自然月的网络用量（按应用聚合 rx/tx 字节）。典型场景：agent 排查流量异常、统计某应用本月上传/下载量。此工具恒可用、不抛错。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| （无） | — | — | — | 本工具无参数，schema 为空对象 |

### 返回
> **注意**：当前应用未声明 `PACKAGE_USAGE_STATS`。即使返回的 `note` 建议授予使用情况访问，系统设置中也可能没有此入口。此时工具尝试通过 Shizuku 查询，结果可能为空。

系统已授予使用情况访问时的响应格式：
```json
{
  "granted": true,
  "apps": [
    { "package": "com.android.chrome", "rxBytes": 1048576, "txBytes": 65536 }
  ],
  "deviceTotal": { "rxBytes": 2097152, "txBytes": 131072 }
}
```
未授权（Android 14+ 常见，dumpsys 路径无数据）：
```json
{
  "granted": false,
  "apps": [],
  "note": "Android 14+ 的 dumpsys 路径无数据：请在系统设置→使用情况访问中授予本应用权限"
}
```
- `apps`：按 `rxBytes+txBytes` 降序；仅含当月流量非零且有包名映射的 uid（未授权路径如 dumpsys 有数据则为 `granted=false` + 数据 + 不完整提示 note）
- `deviceTotal`：仅 granted=true 路径返回（WIFI/MOBILE 两片设备汇总）
- `note` 三态：shizuku 不可用/失败 → 引导授予使用情况访问或启用 Shizuku；dumpsys 空数据 → 引导授予权限（上文）；dumpsys 有数据 → 提示数据可能不完整

### 通道语义
无 `channel` 参数、不走 ChannelRouter 矩阵路由，级联顺序（R7 裁定）：
1. `AppOpsManager.checkOpNoThrow(OPSTR_GET_USAGE_STATS)` 已授权 → NetworkStatsManager 主路径（当前自然月时间窗 `[当月1日00:00, now]`；公开 SDK 无 INTERVAL 常量，以时间窗实现；WIFI/MOBILE 分片 `querySummaryForDevice` + `querySummary` per-uid bucket 聚合，uid→包名经 `pm.getPackagesForUid`）
2. 未授权或主路径异常 → `ShizukuController.netUsage()`（dumpsys 路径，Android 14+ 实测空数据属预期）
3. shizuku daemon 死 / 矩阵未启用 / 步骤 2 失败 → `granted=false` + 空 apps + 引导 note

任何分支均不抛错（此工具恒可用）。

### 操作矩阵
`operation=null`（纯 app 能力）——**恒注册**，不依赖功能矩阵勾选；未授权时依赖 shizuku 通道做 fallback。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `ToolsNetwork`（usageGranted → queryViaNetworkStats / fallbackBody → `container.shizukuController.netUsage()`）
- Android API：AppOpsManager（OPSTR_GET_USAGE_STATS）、android.app.usage.NetworkStatsManager（querySummaryForDevice/querySummary、Bucket.getUid）、PackageManager.getPackagesForUid、ConnectivityManager.TYPE_WIFI/TYPE_MOBILE
- shell 命令（fallback）：`dumpsys netstats --uid`（NetStatsParser 按 Uid: 段聚合 rx/tx）、`pm list packages -U`（uid→包名映射）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNetwork.kt`、`core/shizuku/ShizukuController.kt`（netUsage）、`core/shizuku/NetStatsParser.kt`、`core/model/NetModels.kt`
- 限制：Android 14+ dumpsys 路径无 per-uid 数据（返回空 + 引导 note，属预期）；统计范围为 WIFI+MOBILE 两片（不含以太网/蓝牙）；应用需在系统设置→使用情况访问中授权后才有完整数据

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call get_network_usage '{}'
```
响应摘录（未授权场景，不抛错）：
```json
{"granted":false,"apps":[],"note":"Android 14+ 的 dumpsys 路径无数据：请在系统设置→使用情况访问中授予本应用权限"}
```
