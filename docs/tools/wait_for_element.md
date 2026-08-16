# wait_for_element

## 功能
等待满足条件的元素出现/消失（事件驱动，无轮询延迟），返回元素信息；超时返回 found=false。典型场景：点击后等待新页面加载完成再操作、等待对话框关闭、等待网络加载结果出现。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| text | string | 否 | — | 节点 text 精确匹配（提供多个条件时 AND 关系） |
| contentDesc | string | 否 | — | 节点 contentDesc 精确匹配 |
| resourceId | string | 否 | — | 节点 resourceId 精确匹配 |
| appear | boolean | 否 | true | 等待出现（true）或消失（false） |
| timeoutMs | integer | 否 | 10000 | 超时毫秒，实际取值被钳制到 1–300000 |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku（schema 已声明；当前实现不读取该字段，轮询兜底恒走 auto 快照） |

### 返回
```json
{"found":true,"element":{"id":123456789,"role":"Button","text":"确定","bounds":{"left":100,"top":200,"right":400,"bottom":260}}}
```
- `found`：是否在 timeoutMs 内命中条件
- `element`：命中且 appear=true 时的匹配节点（UiNode 全字段，此处为摘录）；appear=false 命中时无该字段
- 超时返回 `{"found":false}`

### 通道语义
等待本身不直接驱动通道，而是两级判定（单一 deadline = 当前时间 + timeoutMs）：
1. **事件阶段**（订阅 a11y 事件流 `ElementRegistry.live`，零轮询延迟）：先做**事件流活性判定**——`registry.version > 0` 且距 `lastPublishAt` 不足 5s（STALE_MS）才认为流活着；流不活（a11y 从未发布/崩溃停流）则事件预算为 0 直接进轮询。事件预算 = timeoutMs − reserve（reserve = min(1000, timeoutMs/2)，末尾轮询兜底窗口）；预算内每次快照发布即比对整棵树，命中立即返回。
2. **轮询兜底**：预算耗尽或流不活时，循环 `router.snapshot(forced=null)`（auto 路由；a11y 快照自带 400ms 树龄兜底重建），间隔 min(500, 剩余时间)，**不越过 deadline**。
- 匹配规则：text/contentDesc/resourceId 全树递归**精确匹配**，仅比对调用方提供的字段（AND）；appear=false 时「树中不存在匹配节点」即命中（返回 found=true 无 element）。
- 依赖 a11y 事件流活性（`lastPublishAt`）；纯 shizuku 操作不会刷新该时间戳。

### 操作矩阵
`Operation.SNAPSHOT`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`（与 take_snapshot 同一矩阵行）。轮询兜底走 auto 路由（受矩阵/基准约束）。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `WaitForElement.wait(router, registry, text, desc, resId, appear, timeoutMs)` → `ElementRegistry.live`（事件阶段）/ `router.snapshot`（轮询兜底）
- Android API：无直接 Android API（事件流来自 a11y 服务发布，逻辑为 JVM 可测纯逻辑）
- shell 命令：无（轮询快照按 auto 路由可走 shizuku `uiautomator dump`）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/mcp/WaitForElement.kt`（wait/matches/anyMatch、STALE_MS=5000）、`core/a11y/ElementRegistry.kt`（live/version/lastPublishAt）、`core/router/ChannelRouter.kt`（snapshot）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call wait_for_element '{"text":"设置","timeoutMs":5000}'
python3 scripts/mcp.py call wait_for_element '{"resourceId":"com.example:id/progress","appear":false,"timeoutMs":30000}'
```
响应摘录：
```json
{"found":true,"element":{"id":123456789,"role":"TextView","text":"设置","bounds":{"left":72,"top":128,"right":312,"bottom":192}}}
```
超时示例：
```json
{"found":false}
```
