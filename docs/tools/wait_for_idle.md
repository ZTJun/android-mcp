# wait_for_idle

## 功能
等待 UI 事件流静默（无 a11y 事件）指定窗口或超时。典型场景：执行一系列 tap/滚动后等待界面稳定，再取快照做断言，避免在动画/过渡期间采样到中间状态。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| timeoutMs | integer | 否 | 5000 | 最大等待毫秒，实际取值被钳制到 1–60000 |
| windowMs | integer | 否 | 500 | 静默判定窗口毫秒（距最近一次 a11y 事件 ≥ 该值即视为 idle），钳制到 1–60000 |

### 返回
```json
{"idle": true, "elapsedMs": 137}
```
- `idle`：是否在 `timeoutMs` 内进入静默
- `elapsedMs`：实际等待时长（≤ 约 timeoutMs + 轮询粒度）
- 事件流从未发布（`lastPublishAt==0`）视为立即 idle（返回 elapsedMs≈0）

### 通道语义
不依赖通道（无 `channel` 参数，不走 ChannelRouter），但读取的是 a11y 事件流活性（`ElementRegistry.lastPublishAt`，由 a11y 服务的 publish/touch 记账）。Shizuku 通道操作不会刷新该时间戳。

### 操作矩阵
`operation=null`（纯 app 能力）——**恒注册**，不依赖功能矩阵勾选。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `IdleWait.wait(registry::lastPublishAt, timeoutMs, windowMs)`（50ms 间隔轮询；超时后再做最后一次判定）
- 判定逻辑：`lastPublishAt == 0 || now - lastPublishAt >= windowMs`
- Android API：无（纯时钟判定，JVM 可测）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsQuery.kt`、`core/mcp/IdleWait.kt`、`core/a11y/ElementRegistry.kt`（lastPublishAt）
- 限制：`windowMs` 越小判定越严格但可能永远不满足直到超时；窗口内持续的动画（如转圈加载）会让 `idle=false` 直到超时

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call wait_for_idle '{"timeoutMs":3000,"windowMs":500}'
```
响应摘录：
```json
{"idle":true,"elapsedMs":0}
```
