#!/usr/bin/env python3
"""图像识别辅助脚本（验收/测试用，零依赖）。

主后端：本地 LM Studio（native /api/v1/chat，不依赖外网额度）。
不可达时回退 Gemini 免费 API（额度少，仅兜底）。

用法：
  python3 scripts/see.py <图片路径> [提问]

配置（均可选，默认值见下）：
  SEE_BASE   LM Studio 地址，默认 http://localhost:11451
  SEE_MODEL  模型，默认 google/gemma-4-26b-a4b-qat
  SEE_API_KEY LM Studio 鉴权（若实例要求）；Gemini key 读 GEMINI_API_KEY → .agents/gemini-key
"""
import base64
import json
import os
import sys
import urllib.error
import urllib.request

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
LM_BASE = os.environ.get("SEE_BASE", "http://localhost:11451")
LM_MODEL = os.environ.get("SEE_MODEL", "google/gemma-4-26b-a4b-qat")
LM_KEY = os.environ.get("SEE_API_KEY", "")
GEMINI_KEY_FILE = os.path.join(SCRIPT_DIR, "..", ".agents", "gemini-key")
GEMINI_MODEL = "gemini-flash-latest"
GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/models/%s:generateContent" % GEMINI_MODEL


def _mime(path):
    ext = path.rsplit(".", 1)[-1].lower()
    return {
        "png": "image/png",
        "jpg": "image/jpeg",
        "jpeg": "image/jpeg",
        "webp": "image/webp",
        "gif": "image/gif",
    }.get(ext, "image/png")


def _gemini_key():
    k = os.environ.get("GEMINI_API_KEY")
    if k:
        return k
    if os.path.exists(GEMINI_KEY_FILE):
        return open(GEMINI_KEY_FILE).read().strip()
    return None


def _curl(url, headers, payload, timeout):
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode("utf-8"),
        headers={h.split(":", 1)[0].strip(): h.split(":", 1)[1].strip() for h in headers},
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return resp.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        return e.read().decode("utf-8", errors="replace")


def lmstudio(b64, mime, prompt):
    headers = ["Content-Type: application/json"]
    if LM_KEY:
        headers.append("Authorization: Bearer %s" % LM_KEY)
    payload = {
        "model": LM_MODEL,
        "input": [
            {"type": "text", "content": prompt},
            {"type": "image", "data_url": "data:%s;base64,%s" % (mime, b64)},
        ],
    }
    out = _curl(LM_BASE + "/api/v1/chat", headers, payload, 180)
    if not out.strip():
        return None
    r = json.loads(out)
    if "error" in r:
        sys.exit("LM Studio 返回错误：%s" % json.dumps(r["error"], ensure_ascii=False))
    return r["output"][0]["content"]


def gemini(b64, mime, prompt):
    key = _gemini_key()
    if not key:
        sys.exit("LM Studio 不可达且无 Gemini key（.agents/gemini-key）")
    payload = {
        "contents": [{
            "parts": [
                {"text": prompt},
                {"inlineData": {"mimeType": mime, "data": b64}},
            ]
        }]
    }
    out = _curl(GEMINI_URL, ["Content-Type: application/json", "X-goog-api-key: %s" % key], payload, 60)
    try:
        r = json.loads(out)
        if "error" in r:
            sys.exit("Gemini 返回错误：%s" % json.dumps(r["error"], ensure_ascii=False))
        return r["candidates"][0]["content"]["parts"][0]["text"]
    except Exception:
        sys.exit("Gemini 响应解析失败：%s" % out[:600])


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    path = sys.argv[1]
    prompt = (
        sys.argv[2]
        if len(sys.argv) > 2
        else "详细描述这张图片：整体布局、可见文字、颜色风格、以及任何看起来异常或破损的地方。"
    )
    b64 = base64.b64encode(open(path, "rb").read()).decode()
    mime = _mime(path)
    try:
        text = lmstudio(b64, mime, prompt)
        if text is None:
            print("（LM Studio 不可达，回退 Gemini）", file=sys.stderr)
            text = gemini(b64, mime, prompt)
        print(text)
    except Exception as e:
        if isinstance(e, SystemExit):
            raise
        print("（LM Studio 失败，回退 Gemini：%s）" % e, file=sys.stderr)
        print(gemini(b64, mime, prompt))


if __name__ == "__main__":
    main()
