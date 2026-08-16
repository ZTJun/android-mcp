# take_snapshot

## 功能
获取当前 UI 嵌套树快照（JSON），节点含 id/text/bounds/children，id 可用于后续点击。典型场景：agent 先取快照了解界面结构，再用节点 ID 调 `tap`/`find_nodes`/`get_node_details`；`focusedOnly` 适合只看焦点链（如输入场景），`depthLimit` 适合裁剪大树降 token。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| channel | string | 否 | auto | 通道: auto/accessibility/shizuku |
| focusedOnly | boolean | 否 | false | 仅返回根→焦点节点路径链（每层只保留 focused 分支；无焦点节点时 root 为 null） |
| depthLimit | integer | 否 | 0 | 限制树最大深度，0 = 不限制；N>0 时保留根以下 N 层子节点，第 N 层节点的 children 清空 |

### 返回
```json
{
  "packageName": "io.androidmcp.app",
  "activity": "io.androidmcp.MainActivity",
  "screen": { "width": 1344, "height": 2697, "density": 3.0 },
  "timestamp": 1786844338958,
  "root": {
    "id": 3729694651,
    "role": "TextView",
    "text": "运行中",
    "contentDesc": null,
    "resourceId": null,
    "clickable": false,
    "focused": false,
    "selected": false,
    "enabled": true,
    "visible": true,
    "bounds": { "left": 0, "top": 0, "right": 100, "bottom": 50 },
    "children": []
  }
}
```
- `root` 为整棵 UiNode 树（递归含 children）；值为 null 的字段与**空 children 数组**在 JSON 中省略（例如无焦点节点时整个 `"root"` 键不出现；叶子节点的 `children` 键不输出）
- 节点 `id` 为稳定 ID（windowId 高 32 位 | path 哈希低 32 位，恒 <2^53，JS 安全），可直接用于 `tap` 的 `elementId`
- `focusedOnly=true`：输出 根→焦点 的链式树——每层仅 focused 分支、祖先节点被标记 `focused=true`、焦点节点保留完整子树；树中无焦点节点时 `root` 为 null
- `depthLimit` 与 `focusedOnly` 组合时先取焦点链再做深度裁剪

### 通道语义
- **a11y**：AccessibilityService 建树，30–40ms 级实时。
- **shizuku**：`uiautomator dump` 解析，约 2s；执行时会短暂顶掉 a11y 服务（系统固有，无修复计划）。
- auto：按功能矩阵/基准首选通道执行，失败自动 fallback 到另一通道。

### 操作矩阵
`Operation.SNAPSHOT`，`supportedChannels={ACCESSIBILITY, SHIZUKU}`。两通道均未勾选时工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.snapshot(forced)` → `AccessibilityController.snapshot` / `ShizukuController.snapshot` → `SnapshotFilter.filter(snap, focusedOnly, depthLimit)`
- 过滤实现：`SnapshotFilter.focusedChain`（根→焦点链，无焦点返回 null）/ 私有 `limitDepth`（N 层深度裁剪）
- Android API：AccessibilityService rootInActiveWindow / uiautomator dump 解析
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsCore.kt`、`core/model/SnapshotFilter.kt`、`core/model/UiModels.kt`（Snapshot/UiNode）、`core/router/ChannelRouter.kt`
- 限制：快照为某一时刻的树，界面变化后需重新调用；`focusedOnly` 依赖树中节点被 a11y 标记 focused（部分界面无焦点节点属正常）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call take_snapshot '{"focusedOnly":true}'
```
响应摘录（焦点在搜索输入框，链式树，每节点单分支、祖先被标记 focused）：
```json
{"packageName":"com.android.settings","screen":{"width":1344,"height":2697,"density":3.0},"timestamp":1786844338958,"root":{"id":45776819,"role":"EditText","text":"搜索设置","focused":true,"bounds":{"left":0,"top":0,"right":1344,"bottom":150},"children":[]}}
```
裁剪示例：
```bash
python3 scripts/mcp.py call take_snapshot '{"depthLimit":2}'
```
