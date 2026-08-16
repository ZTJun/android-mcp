# find_nodes

## 功能
在当前 UI 树中精确查找节点（text/contentDesc/resourceId 三条件 AND 精确匹配）。典型场景：agent 从 `take_snapshot` 得到整树后，用文本/描述/资源 ID 直接定位目标元素并取得稳定 ID 供 `tap`/`get_node_details` 使用。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| text | string | 否 | — | 节点 text 精确匹配；三条件至少提供一个，否则报 `text/contentDesc/resourceId 至少提供一个` |
| contentDesc | string | 否 | — | 节点 contentDesc 精确匹配 |
| resourceId | string | 否 | — | 节点 resourceId 精确匹配 |
| limit | integer | 否 | 50 | 最多返回条数，实际取值被钳制到 1–500 |

### 返回
```json
{
  "found": 2,
  "nodes": [
    {
      "id": 118478847,
      "text": "设置",
      "contentDesc": null,
      "resourceId": null,
      "bounds": { "left": 1181, "top": 2750, "right": 1257, "bottom": 2802 },
      "clickable": false
    }
  ]
}
```
- `nodes`：按树先序（DFS）命中顺序，最多 `limit` 条；每条含裁剪后的 `id/text/contentDesc/resourceId/bounds/clickable`
- `id`：稳定 ID（windowId 高 32 位 | path 哈希低 32 位，恒 <2^53，JS 安全），可直接用于 `tap` 的 `elementId`

### 通道语义
不依赖通道（无 `channel` 参数，不走 ChannelRouter）。搜索源是 `ElementRegistry.latest` —— 最近一次 a11y 事件发布的 UI 树，非实时拉取。

### 操作矩阵
`operation=null`（纯 app 能力）——**恒注册**，不依赖功能矩阵勾选。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `AndroidMcpApp.instance.container.registry.latest.value.root` → `NodeFinder.find`（DFS 先序 + 三条件 AND + limit 截断）
- Android API：无（纯内存树遍历）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsQuery.kt`、`core/mcp/NodeFinder.kt`、`core/a11y/ElementRegistry.kt`
- 限制：搜索的是最近事件发布的树，若界面刚变化需先 `take_snapshot` 触发/等待树更新；三个条件均缺省时抛 IllegalArgumentException

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call find_nodes '{"text":"设置"}'
```
响应摘录：
```json
{"found":2,"nodes":[{"id":2308142936,"text":"设置","contentDesc":null,"resourceId":null,"bounds":{"left":606,"top":199,"right":738,"bottom":295},"clickable":false}]}
```
三条件均缺省的错误响应：
```json
{"error":"text/contentDesc/resourceId 至少提供一个"}
```
