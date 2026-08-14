#!/usr/bin/env python3
"""Android MCP 客户端最小实现（零依赖，仅 curl + python3）。

用途：把 Android MCP server 当作普通 MCP 客户端来驱动（开发/调试/演示）。

环境变量（均可选）：
  MCP_URL    服务地址，默认 http://127.0.0.1:18081/mcp
  MCP_TOKEN  Bearer token（必填：App Server Tab 显示值；或写入 ~/.config/android-mcp/token）
  MCP_SESSION 会话文件路径，默认 $TMPDIR/mcp-session

会话语义：
  - initialize → 从响应头 Mcp-Session-Id 保存会话
  - 后续请求带 Mcp-Session-Id；会话在服务重启前持续有效，收到
    Session not found 会自动重建会话并重试一次（不无限重试）
  - notifications/initialized 无响应体（属正常）

使用示例：
  python3 scripts/mcp.py                 # 建立会话
  python3 scripts/mcp.py tools/list      # 通用 rpc
  python3 scripts/mcp.py tap 672 439     # 快捷：tap x y
  python3 scripts/mcp.py press home      # 快捷：press_key key
  python3 scripts/mcp.py swipe 300 2000 300 500 300
  python3 scripts/mcp.py call take_snapshot '{}'
"""
import json
import os
import subprocess
import sys
import tempfile
import time

def _load_token():
    tok = os.environ.get("MCP_TOKEN")
    if tok:
        return tok
    p = os.path.join(os.path.expanduser("~"), ".config", "android-mcp", "token")
    if os.path.exists(p):
        return open(p).read().strip()
    sys.exit("缺少 token：设置 MCP_TOKEN 环境变量，或写入 ~/.config/android-mcp/token（App Server Tab 显示）")


BASE = os.environ.get("MCP_URL", "http://127.0.0.1:18081/mcp")
TOKEN = _load_token()
TMP = tempfile.gettempdir()
SESS = os.environ.get("MCP_SESSION", os.path.join(TMP, "mcp-session"))
HDRS = os.path.join(TMP, "mcp-hdrs")


def _post(payload):
    sess = None
    if os.path.exists(SESS):
        sess = open(SESS).read().strip()
    cmd = [
        "curl", "-s", "-m", "60", "-D", HDRS, "-X", "POST", BASE,
        "-H", "Content-Type: application/json",
        "-H", "Accept: application/json, text/event-stream",
        "-H", f"Authorization: Bearer {TOKEN}",
    ]
    if sess:
        cmd += ["-H", f"Mcp-Session-Id: {sess}"]
    cmd += ["-d", json.dumps(payload)]
    out = subprocess.run(cmd, capture_output=True, text=True).stdout
    for line in open(HDRS):
        if line.lower().startswith("mcp-session-id:"):
            open(SESS, "w").write(line.split(":", 1)[1].strip())
    data = None
    for line in out.splitlines():
        if line.startswith("data:"):
            data = line[5:].strip()
            break
    if data is None and out.strip():
        data = out.strip()
    return json.loads(data) if data else None


def rpc(method, params=None, note=None, quiet=False, _retried=False):
    payload = {"jsonrpc": "2.0", "id": int(time.time() * 1000) % 100000, "method": method}
    if method == "notifications/initialized":
        payload.pop("id")
    else:
        payload["params"] = params or {}
    r = _post(payload)
    if r and "result" in r:
        c = r["result"].get("content", [])
        text = "\n".join(x.get("text", "") for x in c if x.get("type") == "text")
        if not quiet:
            print(f"[{method}]{' ' + note if note else ''} OK: {text[:1500]}")
        return text
    if r is None:
        return None  # 通知类无响应体
    err = str(r.get("error", {}).get("message", ""))
    if not _retried and ("Session not found" in err or "No valid session ID" in err):
        init_session(_retried=True)
        return rpc(method, params, note, quiet, _retried=True)
    print(f"[{method}] ERR: {json.dumps(r, ensure_ascii=False)[:500]}")
    return None


def call_tool(name, args, note=None):
    return rpc("tools/call", {"name": name, "arguments": args}, note)


def snap(note=""):
    return call_tool("take_snapshot", {}, note)


def tap(x, y, note=""):
    return call_tool("tap", {"x": x, "y": y}, note)


def press(key, note=""):
    return call_tool("press_key", {"key": key}, note)


def swipe(x1, y1, x2, y2, d=300, note=""):
    return call_tool("swipe", {"x1": x1, "y1": y1, "x2": x2, "y2": y2, "durationMs": d}, note)


def init_session(_retried=False):
    if os.path.exists(SESS):
        os.remove(SESS)  # 必须先清除旧会话，否则 initialize 会带过期 header
    rpc("initialize", {"protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "android-mcp-cli", "version": "1.0"}}, quiet=True, _retried=_retried)
    rpc("notifications/initialized", quiet=True, _retried=_retried)
    print("session ready")


if __name__ == "__main__":
    args = sys.argv[1:]
    if not args:
        init_session()
    elif args[0] in ("init", "initialize"):
        init_session()
    elif args[0] == "tap":
        tap(int(args[1]), int(args[2]), " ".join(args[3:]))
    elif args[0] == "press":
        press(args[1], " ".join(args[2:]))
    elif args[0] == "swipe":
        swipe(int(args[1]), int(args[2]), int(args[3]), int(args[4]), int(args[5]) if len(args) > 5 else 300, " ".join(args[6:]))
    elif args[0] == "snap":
        snap(" ".join(args[1:]))
    elif args[0] == "call":
        call_tool(args[1], json.loads(args[2]) if len(args) > 2 else {}, " ".join(args[3:]))
    elif args[0] in ("list", "tools/list"):
        rpc("tools/list", {})
    else:
        params = json.loads(args[1]) if len(args) > 1 else {}
        rpc(args[0], params)
