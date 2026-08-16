# dismiss_keyboard

## 功能
收起当前软键盘（IME）。典型场景：输入/搜索完成后关闭键盘以露出被遮挡的界面内容，再截图或继续操作。

## API 细节

### 参数
无参数。

### 返回
```json
{"ok":true}
```

### 通道语义
Shizuku 专属（无 `channel` 参数），经持久 shell 执行：`input keyevent 111`（KEYCODE_ESCAPE，键盘收起键）。

### 操作矩阵
`Operation.DISMISS_KEYBOARD`，`supportedChannels={SHIZUKU}`。功能矩阵未勾选 DISMISS_KEYBOARD 的 shizuku 通道时，工具不注册。

## 实现依赖
- 调用链：tools/call → McpToolController.handle → ToolDefinition.execute → `router.dismissKeyboard()`（shizukuOnly）→ `ShizukuController.dismissKeyboard`
- shell 命令：`input keyevent 111`
- 相关文件：`app/src/main/java/io/androidmcp/core/mcp/tools/ToolsSystem.kt`、`core/router/ChannelRouter.kt`（dismissKeyboard）、`core/shizuku/ShizukuController.kt`（dismissKeyboard）

## 用例
```bash
export MCP_URL=… MCP_TOKEN=…      # 见 scripts/mcp.py 用法
python3 scripts/mcp.py call dismiss_keyboard '{}'
```
响应摘录：
```json
{"ok":true}
```
实测：设置搜索框聚焦时键盘 `mInputShown=true`，调用后 `mInputShown=false`。
