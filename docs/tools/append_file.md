# append_file

## 功能
向设备上文本文件追加内容（文件不存在则创建，父目录自动创建）。典型场景：agent 向日志/清单文件逐行追加记录，不覆盖已有内容。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| path | string | 是 | — | 文件绝对路径（白名单内，三前缀）；不存在时创建，父目录不存在时自动创建 |
| content | string | 是 | — | 追加内容（UTF-8，≤64KB 字节；可含换行） |

### 返回
```json
{ "ok": true, "path": "/sdcard/Download/example.txt", "bytes": 10 }
```
- `path`：PathGuard 归一化后的实际路径
- `bytes`：本次追加内容的 UTF-8 字节数

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行；**追加写入**（`>>`，保留已有内容，文件不存在则创建）。

### 操作矩阵
`Operation.FILE`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 FILE 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.writeFile(path, content, append=true)` → `ShizukuController.writeFile`
- shell 命令：`mkdir -p '<父目录>' && echo '<base64>' | base64 -d >> '<path>'`——内容经 base64 编码管道落盘，兼容换行/引号/任意字节，且命令恒为单行（持久 shell 仅支持单行命令）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`、`core/router/ChannelRouter.kt`（writeFile）、`core/shizuku/ShizukuController.kt`（writeFile）、`core/shizuku/PathGuard.kt`
- 限制：路径限定白名单三前缀（/sdcard/、/storage/emulated/0/、/data/local/tmp/），PathGuard 归一化 + shell 元字符校验；content 字节数上限 65536（超出报「内容超过 64KB 上限」）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call append_file '{"path":"/sdcard/Download/example.txt","content":"\n第二行"}'
```
写入后 `read_file` 验证拼接：
```json
{"content":"你好，MCP\n第二行","truncated":false,"totalBytes":22}
```
