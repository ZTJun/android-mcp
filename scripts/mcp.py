#!/usr/bin/env python3
"""Android MCP 客户端最小实现（零依赖，仅 curl + python3）。

用途：把 Android MCP server 当作普通 MCP 客户端来驱动（开发/调试/演示）。

环境变量（均可选）：
  MCP_URL      服务地址，默认 http://127.0.0.1:18081/mcp；可为 https://，
               也可在 URL 内嵌 token：https://<ip>:<port>/mcp?token=X
  MCP_TOKEN    Bearer token（优先；未设置时可取 URL 内嵌 token，或写入
               ~/.config/android-mcp/token；App Server Tab 显示）
  MCP_FP       自签 HTTPS 证书的 SHA-256 指纹（冒号分隔，大小写与空格不敏感，
               App Server Tab 显示；https 时需提供，或设 MCP_INSECURE=1）
  MCP_INSECURE 设为 1 跳过证书校验（仅调试，不推荐）
  MCP_SESSION  会话文件路径，默认 $TMPDIR/mcp-session
  MCP_RAW      设为 1 原始输出模式：rpc 成功时仅打印完整 text（不截断、不带
               "[method] OK:" 前缀，note 不显示），供管道/脚本直接消费 JSON；
               错误信息改走 stderr（完整不截断）。默认仍截断 1500 保持人读友好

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
  MCP_RAW=1 python3 scripts/mcp.py snap | jq   # 原始模式：完整 JSON，可管道消费

HTTPS（自签证书）用法示例：
  MCP_URL=https://<ip>:<port>/mcp MCP_FP=AA:BB:CC:... python3 scripts/mcp.py
  MCP_URL=https://<ip>:<port>/mcp MCP_INSECURE=1 python3 scripts/mcp.py
  MCP_URL=https://<ip>:<port>/mcp?token=X python3 scripts/mcp.py
  其中 MCP_FP 来自 App Server Tab 显示的证书 SHA-256 指纹。脚本先用探针
  TLS 连接取对端证书 DER 重算 SHA-256 比对，一致才放行（此后 curl 加 -k，
  因指纹已人工核验）；不一致则非零退出并打印实际/期望指纹。
  MCP_INSECURE=1 完全跳过校验（会打印警告），两者都不给则非零退出。
"""
import hashlib
import json
import os
import socket
import ssl
import subprocess
import sys
import tempfile
import time
from urllib.parse import parse_qs, urlparse


def _token_from_url(url):
    """从 URL 查询参数取内嵌 token（parse_qs 已做 URL 解码），无则返回空串。"""
    toks = parse_qs(urlparse(url).query).get("token") or []
    return toks[0].strip() if toks else ""


def _load_token(url):
    tok = os.environ.get("MCP_TOKEN")
    if tok:
        return tok
    tok = _token_from_url(url)
    if tok:
        return tok
    p = os.path.join(os.path.expanduser("~"), ".config", "android-mcp", "token")
    if os.path.exists(p):
        return open(p).read().strip()
    sys.exit("缺少 token：设置 MCP_TOKEN 环境变量，或在 MCP_URL 内嵌 ?token=，或写入 ~/.config/android-mcp/token（App Server Tab 显示）")


def _fingerprint(der):
    """证书 DER → 冒号大写 SHA-256 指纹。"""
    return ":".join(f"{b:02X}" for b in hashlib.sha256(der).digest())


def _fp_equal(a, b):
    """指纹比较：忽略大小写、空格与冒号分隔差异。"""
    norm = lambda s: s.upper().replace(" ", "").replace(":", "")
    return norm(a) == norm(b)


def _probe_fingerprint(url):
    """探针 TLS 连接取对端证书 DER（不校验证书链，仅供指纹比对）。"""
    parsed = urlparse(url)
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    ctx.check_hostname = False
    ctx.verify_mode = ssl.CERT_NONE
    with socket.create_connection((parsed.hostname, parsed.port or 443), timeout=10) as sock:
        with ctx.wrap_socket(sock, server_hostname=parsed.hostname) as ssock:
            return ssock.getpeercert(binary_form=True)


def _https_curl_args(url):
    """HTTPS 信任策略 → curl 额外参数；http URL 忽略 MCP_FP/MCP_INSECURE。"""
    if not url.startswith("https://"):
        return []
    expected = os.environ.get("MCP_FP", "").strip()
    if expected:
        try:
            actual = _fingerprint(_probe_fingerprint(url))
        except Exception as e:
            sys.exit(f"证书指纹探针连接失败：{e}")
        if not _fp_equal(actual, expected):
            sys.exit(
                f"证书指纹不匹配：\n"
                f"  实际指纹: {actual}\n"
                f"  期望指纹: {expected}\n"
                f"  （请核对 App Server Tab 显示的证书指纹）"
            )
        return ["-k"]
    if os.environ.get("MCP_INSECURE") == "1":
        sys.stderr.write("警告：未校验证书指纹\n")
        return ["-k"]
    sys.exit("请设置 MCP_FP（App Server Tab 显示的证书指纹）或 MCP_INSECURE=1")


BASE = os.environ.get("MCP_URL", "http://127.0.0.1:18081/mcp")
CURL_EXTRA = _https_curl_args(BASE)
TOKEN = _load_token(BASE)
RAW = os.environ.get("MCP_RAW") == "1"
TMP = tempfile.gettempdir()
SESS = os.environ.get("MCP_SESSION", os.path.join(TMP, "mcp-session"))
HDRS = os.path.join(TMP, "mcp-hdrs")


def _post(payload):
    sess = None
    if os.path.exists(SESS):
        sess = open(SESS).read().strip()
    cmd = [
        "curl", "-s", "-m", "60", "-D", HDRS, "-X", "POST", BASE, *CURL_EXTRA,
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
    # SSE 事件流：收集首个事件的全部 data: 行并以换行拼接（SSE 规范允许多行
    # data，多行时只取首行会截断 JSON）；事件以空行分隔
    data = None
    buf = []
    for line in out.splitlines():
        if line.startswith("data:"):
            p = line[5:]
            if p.startswith(" "):
                p = p[1:]
            buf.append(p)
        elif buf and not line.strip():
            break
    if buf:
        data = "\n".join(buf).strip()
    if not data and out.strip():
        data = out.strip()  # 非 SSE 的纯 JSON 响应
    return json.loads(data) if data else None


def rpc(method, params=None, note=None, quiet=False, _retried=False):
    payload = {"jsonrpc": "2.0", "id": int(time.time() * 1000) % 100000, "method": method}
    if method == "notifications/initialized":
        payload.pop("id")
    else:
        payload["params"] = params or {}
    r = _post(payload)
    if r and "result" in r:
        res = r["result"]
        c = res.get("content", []) if isinstance(res, dict) else []
        texts = [x.get("text", "") for x in c if x.get("type") == "text"]
        is_err = isinstance(res, dict) and bool(res.get("isError"))
        text = "\n".join(texts)
        if not texts:
            text = json.dumps(res, ensure_ascii=False)  # 无 content 的结果（如 tools/list）
        if not quiet:
            if is_err:
                if RAW:
                    sys.stderr.write(f"[{method}] ERR: {text}\n")  # 错误不污染 raw stdout
                else:
                    print(f"[{method}] ERR: {text[:500]}")
            elif RAW:
                print(text)  # 完整不截断、无前缀，供机器消费
            else:
                print(f"[{method}]{' ' + note if note else ''} OK: {text[:1500]}")
        return text
    if r is None:
        return None  # 通知类无响应体
    err = r.get("error", {})
    err = err.get("message", "") if isinstance(err, dict) else str(err or "")
    if not _retried and ("Session not found" in err or "No valid session ID" in err):
        init_session(_retried=True)
        return rpc(method, params, note, quiet, _retried=True)
    if RAW:
        sys.stderr.write(f"[{method}] ERR: {json.dumps(r, ensure_ascii=False)}\n")
    else:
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
    if RAW:
        sys.stderr.write("session ready\n")  # 原始模式 stdout 只留给工具输出
    else:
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
