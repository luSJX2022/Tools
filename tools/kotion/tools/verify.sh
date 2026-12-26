#!/usr/bin/env bash
# 一键校验：Python 单元测试 + CLI 端到端 + 示例仓库验签
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT/python"

echo "== 1/3 Python 单元测试 =="
python3 -m unittest discover -s tests -t . -q

echo
echo "== 2/3 CLI 端到端（仓库 -> 安装 -> 依赖预检） =="
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
python3 -m kotion.cli --root "$WORK" repo add "$ROOT/examples/repo" >/dev/null
python3 -m kotion.cli --root "$WORK" install \
  "$ROOT/examples/repo/packages/base-utils/1.0.0/plugin.apk" >/dev/null
python3 -m kotion.cli --root "$WORK" install \
  "$ROOT/examples/repo/packages/hello-kotion/1.0.0/plugin.apk" >/dev/null
python3 -m kotion.cli --root "$WORK" plan --json > "$WORK/plan.json"
python3 - "$WORK/plan.json" <<'PY'
import json
import sys

with open(sys.argv[1], "r", encoding="utf-8") as handle:
    plan = json.load(handle)
expected = ["base-utils", "hello-kotion"]
if plan["order"] != expected:
    print("依赖顺序不符合预期: %s != %s" % (plan["order"], expected))
    sys.exit(1)
if plan["skipped"]:
    print("出现意外跳过: %s" % plan["skipped"])
    sys.exit(1)
print("依赖顺序 OK: " + " -> ".join(plan["order"]))
PY

echo
echo "== 3/3 示例仓库验签 =="
python3 -m kotion.cli --root "$WORK" repo verify "$ROOT/examples/repo" >/dev/null
echo "索引与制品签名 OK"

echo
echo "全部校验通过"
