# get_device_state

## 功能
获取设备状态：机型、系统版本、屏幕、前台应用、通道健康、电池、网络、屏幕方向。典型场景：agent 会话开始时先摸清设备环境，或判断双通道是否可用以决定后续交互策略。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| （无） | — | — | — | 本工具无参数，schema 为空对象 |

### 返回
```json
{
  "device": "{\"manufacturer\":\"Google\",\"model\":\"Pixel 8\",\"brand\":\"google\",\"androidVersion\":\"14\",\"sdkInt\":34}",
  "screen": "{\"width\":1344,\"height\":2697,\"density\":3.0}",
  "foreground": "{\"package\":\"io.androidmcp.app\",\"activity\":\"io.androidmcp.MainActivity\"}",
  "channels": "{\"accessibility\":true,\"shizuku\":true}",
  "battery": "{\"level\":100,\"charging\":false}",
  "network": "{\"connected\":true,\"transport\":\"wifi\"}",
  "orientation": "{\"value\":\"portrait\",\"rotationDegrees\":0}"
}
```
- 七个子对象（`device/screen/foreground/channels/battery/network/orientation`）的值均为**字符串化 JSON**（既有 DeviceStateBuilder 模式，客户端需二次 parse）
- `battery`：`level` 电量百分比；`charging` 充电/已满为 true
- `network`：`connected` 是否有活动网络；`transport` ∈ `wifi`/`cellular`/`other`
- `orientation`：`value` ∈ `portrait`/`landscape`；`rotationDegrees` ∈ 0/90/180/270
- 容错语义：内部快照失败时 `foreground.package/activity` 为 null；`battery/network/orientation` 各自的取值逻辑整体 try/catch，异常时对应字段置 null（不抛错）

### 通道语义
- 主体数据不依赖通道（系统服务直查）。
- `foreground` 与 `channels` 除外：`foreground` 来自一次 `router.snapshot()`（走矩阵路由，失败则为 null）；`channels.accessibility` = a11y 连接状态，`channels.shizuku` = Shizuku binder 活性（`pingBinder`）。

### 操作矩阵
`Operation.SNAPSHOT`（foreground 部分走快照矩阵路由）；battery/network/orientation 为纯系统查询，不受矩阵影响。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.snapshot()`（失败吞为 null）→ `DeviceStateBuilder.build(snap)`
- Android API：`BatteryManager.getIntProperty`（BATTERY_PROPERTY_CAPACITY/STATUS）、`ConnectivityManager.activeNetwork + getNetworkCapabilities`（需 `ACCESS_NETWORK_STATE` 权限）、`DisplayManager.getDisplay(DEFAULT_DISPLAY).rotation`、`Resources.configuration.orientation`、`Build.MANUFACTURER/MODEL/BRAND/VERSION`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/DeviceStateBuilder.kt`、`app/src/main/AndroidManifest.xml`（ACCESS_NETWORK_STATE）
- 限制：屏幕尺寸/密度取自系统 DisplayMetrics（`Resources.getSystem()`）；快照失败时前台应用信息缺失；各传感器类字段异常时静默置 null

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call get_device_state '{}'
```
响应摘录（子对象为字符串化 JSON）：
```json
{"battery":"{\"level\":100,\"charging\":false}","network":"{\"connected\":true,\"transport\":\"wifi\"}","orientation":"{\"value\":\"portrait\",\"rotationDegrees\":0}"}
```
