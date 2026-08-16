# pinch

## 功能
双指捏合缩放（Shizuku 专属）：`scale<1` 缩小、`scale>1` 放大，作用于 `(cx,cy)` 中心。典型场景：地图/相册/网页缩放，桌面捏合进入编辑态。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| scale | number | 是 | — | 缩放系数（0.1-10，1 为原始大小；越界报「scale 需在 0.1-10 之间」） |
| cx | integer | 否 | 屏幕中心 | 捏合中心 x |
| cy | integer | 否 | 屏幕中心 | 捏合中心 y |
| durationMs | integer | 否 | 500 | 时长（毫秒） |

### 返回
```json
{"ok":true}
```

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行——双指同时滑动（双线 `input swipe` 并发 + `wait`）：
```
input swipe <cx-300> <cy> <cx-300*scale> <cy> <dur> & input swipe <cx+300> <cy> <cx+300*scale> <cy> <dur>; wait
```
- 工具层校验 `scale in 0.1..10`；实现层另要求 `scale > 0 && scale != 1`（`scale=1` 无缩放意义，会被实现层拒绝）。

### 操作矩阵
`Operation.PINCH`，`supportedChannels={SHIZUKU}`（a11y 列在矩阵中置灰）。功能矩阵未勾选 PINCH 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.pinch(scale, cx, cy, duration)`（shizukuOnly）→ `ShizukuController.pinch`
- shell 命令：双线 `input swipe … & input swipe …; wait`（spread 固定 300px）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsGesture.kt`、`core/router/ChannelRouter.kt`（pinch）、`core/shizuku/ShizukuController.kt`（pinch）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call pinch '{"scale":0.5}'
python3 scripts/mcp.py call pinch '{"scale":1.5,"cx":540,"cy":1200,"durationMs":800}'
```
响应摘录：
```json
{"ok":true}
```
scale 越界示例：
```json
{"error":"scale 需在 0.1-10 之间: 0.05"}
```
