# write_file

## 功能
在设备上写入文本文件（覆盖写入，父目录自动创建）。典型场景：agent 生成配置文件、保存脚本或中间结果到 /sdcard 或 /data/local/tmp。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| path | string | 是 | — | 文件绝对路径（白名单内，三前缀）；父目录不存在时自动创建 |
| content | string | 是 | — | 写入内容（UTF-8，≤64KB 字节） |

### 返回
```json
{ "ok": true, "path": "/sdcard/Download/example.txt", "bytes": 15 }
```
- `path`：PathGuard 归一化后的实际写入路径
- `bytes`：写入内容的 UTF-8 字节数

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行；**覆盖写入**（已存在文件内容被替换）。

### 操作矩阵
`Operation.FILE`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 FILE 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.writeFile(path, content, append=false)` → `ShizukuController.writeFile`
- shell 命令：`mkdir -p '<父目录>' && echo '<base64>' | base64 -d > '<path>'`——内容经 base64 编码管道落盘，兼容换行/引号/任意字节，且命令恒为单行（持久 shell 仅支持单行命令）
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`、`core/router/ChannelRouter.kt`（writeFile）、`core/shizuku/ShizukuController.kt`（writeFile）、`core/shizuku/PathGuard.kt`
- 限制：路径限定白名单三前缀（/sdcard/、/storage/emulated/0/、/data/local/tmp/），PathGuard 归一化 + shell 元字符校验；content 字节数上限 65536（超出报「内容超过 64KB 上限」）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call write_file '{"path":"/sdcard/Download/example.txt","content":"你好，MCP"}'
```
响应摘录：
```json
{"ok":true,"path":"/sdcard/Download/example.txt","bytes":13}
```
超限报错示例：
```json
{"error":"内容超过 64KB 上限"}
```
