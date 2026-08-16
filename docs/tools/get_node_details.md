# get_node_details

## 功能
按稳定 ID 获取节点完整信息（含完整子树，id 来自 `take_snapshot`/`find_nodes`）。典型场景：agent 拿到元素 ID 后展开其子节点结构，或核对节点的 focused/clickable/selected 等完整属性再决定交互方式。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| elementId | integer | 是 | — | 元素稳定 ID（来自 take_snapshot 的节点 id） |

### 返回
完整 UiNode JSON（递归含子树）：
```json
{
  "id": 118478847,
  "role": "TextView",
  "text": "设置",
  "contentDesc": null,
  "resourceId": null,
  "clickable": false,
  "focused": false,
  "selected": false,
  "enabled": true,
  "visible": true,
  "bounds": { "left": 1181, "top": 2750, "right": 1257, "bottom": 2802 },
  "children": []
}
```
- 字段全集：`id/role/text/contentDesc/resourceId/clickable/focused/selected/enabled/visible/bounds/children`（null 字段与空 children 数组省略）
- 序列化行为：值为 null 的字段在 JSON 中省略（如上述 `text` 为 null 时无 `"text"` 键）
- 元素不存在报：`元素 <id> 不存在（请先 take_snapshot 获取最新树）`

### 通道语义
不依赖通道（无 `channel` 参数，不走 ChannelRouter）。从 `ElementRegistry` 最近发布的树中按 ID 查找。

### 操作矩阵
`operation=null`（纯 app 能力）——**恒注册**，不依赖功能矩阵勾选。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `registry.findNodeById(id)` → `ElementRegistry.findIn(root, id)`（递归子树查找）
- Android API：无（纯内存树查询）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsQuery.kt`、`core/a11y/ElementRegistry.kt`（findNodeById/findIn）
- 限制：ID 基于 (windowId, path) 哈希，跨快照稳定，但元素从树中消失后查找即失败；节点所属窗口变化（如弹窗关闭）会改变 windowId 导致 ID 失效

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call get_node_details '{"elementId":118478847}'
```
响应摘录：
```json
{"id":118478847,"role":"TextView","text":"设置","bounds":{"left":1181,"top":2750,"right":1257,"bottom":2802},"children":[]}
```
无效 ID 的错误响应：
```json
{"error":"元素 999999999 不存在（请先 take_snapshot 获取最新树）"}
```
