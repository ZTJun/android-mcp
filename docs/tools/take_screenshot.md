# take_screenshot

## 功能
截取当前屏幕 PNG；`annotated=true` 时在元素上绘制边框与编号。典型场景：agent 需要视觉确认界面状态、调试 UI 时用标注图对照 `take_snapshot` 的节点 ID 定位元素。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |
| annotated | boolean | 否 | false | 是否在元素上绘制编号边框（true 时额外取一次快照） |
| scale | integer | 否 | 100 | 缩放百分比 1–100，实际取值被钳制到 1–100 |

### 返回
响应含两个 content：
```json
[
  { "type": "text", "text": "{\"format\":\"png\",\"width\":1344,\"height\":2697,\"annotated\":false}" },
  { "type": "image", "data": "<PNG base64>", "mimeType": "image/png" }
]
```
- text 部分为元信息：`format` 恒为 png；`width`/`height` 为缩放后像素尺寸；`annotated` 回显请求值
- image 部分为 PNG 的 base64（NO_WRAP）
- `annotated=true` 时对快照树中 `clickable` 或有 text/contentDesc 的节点（最多 30 个）绘制红色边框与从 0 开始的编号；快照获取失败时静默降级为普通截图（不报错）

### 通道语义
- **a11y**：`takeScreenshot`（380ms 节流，防高频调用打爆 binder）。
- **shizuku**：shell `screencap`。
- auto：按功能矩阵/基准首选通道执行，失败自动 fallback 到另一通道。

### 操作矩阵
`Operation.SCREENSHOT`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.screenshot(forced)` → `ScreenshotProcessor.process(png, snapshot, annotated, scale)`（解码 → 可选缩放 → 标注绘制 → PNG 压缩）
- Android API：`BitmapFactory.decodeByteArray`、`Canvas`（红框 Paint 描边 + 编号文本）、`Base64.encodeToString(NO_WRAP)`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/ScreenshotProcessor.kt`、`core/router/ChannelRouter.kt`
- 限制：标注的编号基于标注时的快照，与稍后再次 `take_snapshot` 的节点顺序可能有偏差；缩放 <100 时标注坐标按比例映射

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call take_screenshot '{"annotated":true,"scale":50}'
```
响应摘录（text 元信息）：
```json
{"format":"png","width":672,"height":1349,"annotated":true}
```
