# list_tcp_connections

## 功能
列出设备当前所有 TCP 连接（瞬时快照，含 IPv4/IPv6、监听与活跃连接、归属 uid）。典型场景：agent 排查设备在连什么服务器、确认本地 MCP 服务的监听端口。

## API 细节

### 参数
| 参数 | 类型 | 必填 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| （无） | — | — | — | 本工具无参数，schema 为空对象 |

### 返回
```json
{
  "connections": [
    {
      "localAddr": "10.0.2.16",
      "localPort": 44000,
      "remoteAddr": "93.184.216.34",
      "remotePort": 443,
      "state": "ESTABLISHED",
      "uid": 10131
    },
    {
      "localAddr": "::",
      "localPort": 8080,
      "remoteAddr": "::",
      "remotePort": 0,
      "state": "LISTEN",
      "uid": 10196
    }
  ],
  "count": 2
}
```
- `state`：`/proc/net/tcp{,6}` 标准状态名——ESTABLISHED、SYN_SENT、SYN_RECV、FIN_WAIT1、FIN_WAIT2、TIME_WAIT、CLOSE、CLOSE_WAIT、LAST_ACK、LISTEN、CLOSING；未知值保留原始两位 hex
- `uid`：连接归属 uid（整数；本工具不做 uid→包名映射）
- LISTEN 套接字的 remoteAddr/remotePort 为全零（::/0）

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 读 `/proc` 瞬时快照。

### 操作矩阵
`Operation.NET_CONNECTIONS`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 NET_CONNECTIONS 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.tcpConnections()` → `ShizukuController.tcpConnections`
- shell 命令：`cat /proc/net/tcp /proc/net/tcp6 2>/dev/null`
- 解析：`ProcNetParser`——IPv4 地址 hex 小端逐字节解码为点分十进制，IPv6 地址 4 hex 一组拼冒号形式；端口 16 进制；状态码查表
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsNetwork.kt`、`core/router/ChannelRouter.kt`（tcpConnections）、`core/shizuku/ShizukuController.kt`（tcpConnections）、`core/shizuku/ProcNetParser.kt`、`core/model/NetModels.kt`
- 限制：瞬时快照（同一时刻的连接状态，TIME_WAIT 也会列出）；仅 TCP（无 UDP）；无包名字段

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call list_tcp_connections '{}'
```
响应摘录：
```json
{"connections":[{"localAddr":"10.0.2.16","localPort":44000,"remoteAddr":"93.184.216.34","remotePort":443,"state":"ESTABLISHED","uid":10131}],"count":1}
```
