# list_files

## 功能
列出设备上指定目录的内容（文件/子目录、大小、目录标志），可选递归列出整个子树。典型场景：agent 检查 /sdcard/Download 下刚下载的文件、确认某路径是否还存在。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| path | string | 是 | — | 目录绝对路径（白名单内，三前缀） |
| recursive | boolean | 否 | false | 是否递归列出子目录 |

### 返回
```json
{
  "entries": [
    { "name": "example.txt", "path": "example.txt", "isDirectory": false, "size": 15 },
    { "name": "sub", "path": "sub", "isDirectory": true, "size": 4096 }
  ],
  "count": 2
}
```
- 非递归（`recursive=false`）：`path` 字段为条目名（相对名）；`size` 为 ls 报告字节数（目录为该目录块大小）
- 递归（`recursive=true`）：`path` 字段为完整路径；`size` 恒为 0（AOSP 14 toybox find 无 `-printf`，大小未知置 0）

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行。

### 操作矩阵
`Operation.FILE`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 FILE 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.listFiles(path, recursive)` → `ShizukuController.listFiles`
- shell 命令：非递归 `ls -la '<path>'`（解析 toybox ls ISO 双列日期行，name 自索引 7 起，兼容月日三列格式）；递归 `find '<path>'` + `find '<path>' -type d`（第二趟取目录集判定 isDirectory）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`、`core/router/ChannelRouter.kt`（listFiles）、`core/shizuku/ShizukuController.kt`（parseLs/parseFindOutput）
- 限制：路径限定白名单三前缀（/sdcard/、/storage/emulated/0/、/data/local/tmp/），PathGuard 归一化折叠 `..`/`.` 后仍须落在白名单，shell 元字符拒绝；含空格文件名 best effort 支持

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call list_files '{"path":"/sdcard/Download"}'
```
响应摘录：
```json
{"entries":[{"name":"example.txt","path":"example.txt","isDirectory":false,"size":15}],"count":1}
```
