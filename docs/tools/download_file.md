# download_file

## 功能
从 http(s) URL 下载文件到设备（进程内下载，无需设备侧 wget/curl）。典型场景：agent 把宿主机可达的安装包/脚本/资源拉取到 /sdcard/Download 再继续处理。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| url | string | 是 | — | http/https 下载地址 |
| destPath | string | 否 | /sdcard/Download/&lt;URL 文件名&gt; | 目标路径（白名单内，三前缀）；父目录自动创建 |

默认文件名规则：取 URL 尾部（`?`/`#` 之前、最后一个 `/` 之后），字符过滤 `[^a-zA-Z0-9._-]` 替换为 `_`；过滤后为空（如 URL 以 `/` 结尾）则用 `download.bin`。

### 返回
```json
{ "ok": true, "path": "/sdcard/Download/download.bin" }
```
- `path`：PathGuard 归一化后的实际落盘路径

### 通道语义
Shizuku 专属（无 `channel` 参数）。下载本身在 App 进程内完成（HttpURLConnection），落盘经持久 shell base64 管道。

### 操作矩阵
`Operation.FILE`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 FILE 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.downloadFile(url, destPath)` → `ShizukuController.downloadFile`（fetchUrl + 落盘）
- Android API：HttpURLConnection（connect/read 各 30s 超时、手动跟随 ≤5 次重定向、逐跳禁止 https→http 降级、20MB 上限）
- shell 命令：`mkdir -p '<父目录>' && echo '<base64>' | base64 -d > '<path>'`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsFile.kt`、`core/router/ChannelRouter.kt`（downloadFile）、`core/shizuku/ShizukuController.kt`（downloadFile/fetchUrl）、`core/shizuku/PathGuard.kt`
- 限制：URL 仅 http/https；20MB 上限、30s 超时；目标路径限定白名单三前缀（/sdcard/、/storage/emulated/0/、/data/local/tmp/）；非 2xx 报「下载失败: HTTP <code>」；设备网络连通性由设备自身决定

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call download_file '{"url":"https://example.com/"}'
```
响应摘录（URL 尾部为空 → 默认名 download.bin）：
```json
{"ok":true,"path":"/sdcard/Download/download.bin"}
```
404 报错示例：
```json
{"error":"下载失败: HTTP 404"}
```
