#!/usr/bin/env python3
"""take_snapshot 紧凑视图：打印当前 UI 树的关键节点（文本/描述/可点击/坐标中心）。

供 agent 决策用（比完整 JSON 树省 token）。依赖同目录 mcp.py。

用法：
  python3 scripts/snap.py          # 默认前 110 行
  python3 scripts/snap.py 60       # 限制 60 行
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from mcp import call_tool  # noqa: E402


def walk(node, depth, out):
    t = node.get("text") or ""
    d = node.get("contentDesc") or ""
    rid = node.get("resourceId") or ""
    b = node.get("bounds", {})
    cx = (b.get("left", 0) + b.get("right", 0)) // 2
    cy = (b.get("top", 0) + b.get("bottom", 0)) // 2
    label = (t or d or rid.split("/")[-1] or node.get("role"))
    if len(label) > 26:
        label = label[:26]
    flags = ""
    if node.get("clickable"):
        flags += "C"
    if node.get("focused"):
        flags += "F"
    if rid:
        flags += f" id={node['id']}"
    out.append(f"{'  ' * depth}{label} [{node.get('role')}] {flags} @({cx},{cy})")
    for c in node.get("children", []):
        walk(c, depth + 1, out)


def main():
    limit = int(sys.argv[1]) if len(sys.argv) > 1 else 110
    raw = call_tool("take_snapshot", {})
    if not raw:
        return
    snap = json.loads(raw)
    root = snap.get("root")
    print(f"== {snap.get('packageName')} / {snap.get('activity')} screen={snap.get('screen')}")
    if not root:
        print("(空快照)")
        return
    out = []
    walk(root, 0, out)
    for line in out[:limit]:
        print(line)


if __name__ == "__main__":
    main()
