# read_file

## 功能
读取设备上文本文件（UTF-8），默认最多读 64KB、超出截断并置 `truncated` 标志。典型场景：agent 回读刚写入的配置/脚本确认内容、读取 /data/local/tmp 下的中间产物。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| path | string | 是 | — | 文件绝对路径（白名单内，三前缀） |
| maxBytes | integer | 否 | 65536 | 读取字节上限（必须为正数） |

### 返回
```json
{ "content": "第一行\n第二行", "truncated": false, "totalBytes": 25 }
```
- `content`：读出的文本（UTF-8 解码；截断时按 `maxBytes` 字节切，切点落在多字节字符中间时该字符为替换符）
- `truncated`：true 表示原文件比 `maxBytes` 长、内容被截断
- `totalBytes`：本次实际读出的原始字节数（实现用 `head -c <maxBytes+1>` 探测，故 ≤ maxBytes+1；不是文件真实总大小）

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行。

### 操作矩阵
`Operation.FILE`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 FILE 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.readFile(path, maxBytes)` → `ShizukuController.readFile`
- shell 命令：`head -c '<maxBytes+1>' '<path>'`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`、`core/router/ChannelRouter.kt`（readFile）、`core/shizuku/ShizukuController.kt`（readFile）、`core/shizuku/PathGuard.kt`
- 限制：路径限定白名单三前缀（/sdcard/、/storage/emulated/0/、/data/local/tmp/），PathGuard 归一化 + shell 元字符校验；默认截断 64KB；文本文件工具（非二进制）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call read_file '{"path":"/sdcard/Download/example.txt"}'
```
响应摘录（含中文内容回读）：
```json
{"content":"你好，MCP","truncated":false,"totalBytes":13}
```
白名单外路径报错示例：
```json
{"error":"路径不在允许范围（/sdcard/、/storage/emulated/0/、/data/local/tmp/）"}
```
