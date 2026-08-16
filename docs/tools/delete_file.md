# delete_file

## 功能
删除设备上的文件或目录（目录递归删除）。典型场景：agent 清理自己创建的临时文件/目录、删除已处理的中间产物。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| path | string | 是 | — | 文件或目录绝对路径（白名单内，三前缀） |

### 返回
```json
{ "ok": true, "path": "/sdcard/Download/example.txt" }
```
- `path`：PathGuard 归一化后的实际删除路径

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行；目标是目录时递归删除（`rm -rf`），是文件时删除文件（`rm -f`）。

### 操作矩阵
`Operation.FILE`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 FILE 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.deleteFile(path)` → `ShizukuController.deleteFile`
- shell 命令：`[ -d '<path>' ] && rm -rf '<path>' || rm -f '<path>'`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`、`core/router/ChannelRouter.kt`（deleteFile）、`core/shizuku/ShizukuController.kt`（deleteFile）、`core/shizuku/PathGuard.kt`
- 限制：路径限定白名单三前缀（/sdcard/、/storage/emulated/0/、/data/local/tmp/），PathGuard 归一化 + shell 元字符校验；删除不可恢复，且不额外校验目标存在性（rm 对不存在路径静默成功）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call delete_file '{"path":"/sdcard/Download/example.txt"}'
```
响应摘录（随后 list_files 确认条目消失）：
```json
{"ok":true,"path":"/sdcard/Download/example.txt"}
```
