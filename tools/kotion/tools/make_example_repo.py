"""生成示例插件仓库：真实 ed25519 签名 + 可安装的插件包。

用法:
    python3 tools/make_example_repo.py [输出目录]

默认输出到 examples/repo/。
生成后可用下面的命令验证：
    python3 -m kotion.cli --root /tmp/kotion-home repo verify examples/repo
    python3 -m kotion.cli --root /tmp/kotion-home install examples/repo/packages/hello-kotion/1.0.0/plugin.apk
"""

import base64
import hashlib
import json
import os
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, ".."))
sys.path.insert(0, os.path.join(ROOT, "python"))

from kotion.ed25519 import public_key_from_seed, sign  # noqa: E402
from kotion.repo import canonical_json  # noqa: E402

SEED = hashlib.sha256(b"kotion-demo-seed").digest()

PLUGINS = [
    {
        "name": "base-utils",
        "displayName": "基础工具",
        "description": "提供通用工具能力的示例插件。",
        "license": "MIT",
        "tags": ["base", "utility"],
        "manifest": {
            "astVersion": 2,
            "name": "base-utils",
            "displayName": "基础工具",
            "version": "1.0.0",
            "description": "提供通用工具能力的示例插件。",
            "author": {"name": "MiniMax"},
            "api": {"minVersion": 1, "maxVersion": 3},
            "entry": {"class": "com.example.baseutils.BaseUtilsPlugin"},
            "provides": [{"id": "base.util.text", "version": "1.0.0"}],
            "requires": [],
            "dependencies": [],
            "events": {"subscribes": [], "emits": []},
            "tools": [],
            "commands": [],
            "configSchema": {"sections": []},
            "lifecycle": {"autoActivate": True},
        },
    },
    {
        "name": "hello-kotion",
        "displayName": "Hello Kotion",
        "description": "演示插件生命周期、事件订阅与能力依赖的示例插件。",
        "license": "MIT",
        "tags": ["demo", "sample"],
        "manifest": {
            "astVersion": 2,
            "name": "hello-kotion",
            "displayName": "Hello Kotion",
            "version": "1.0.0",
            "description": "演示插件生命周期、事件订阅与能力依赖的示例插件。",
            "author": {"name": "MiniMax"},
            "api": {"minVersion": 1, "maxVersion": 3},
            "entry": {"class": "com.example.hello.HelloPlugin"},
            "permissions": ["events:subscribe"],
            "dependencies": [{"name": "base-utils", "version": "^1.0.0"}],
            "provides": [{"id": "hello.greet", "version": "1.0.0"}],
            "requires": [{"id": "base.util.text", "version": ">=1.0.0"}],
            "events": {"subscribes": ["tool.opened"], "emits": ["hello.greeted"]},
            "tools": [
                {
                    "id": "hello.tool",
                    "title": "Hello",
                    "subtitle": "打个招呼",
                    "route": "hello",
                }
            ],
            "commands": [{"id": "hello.cmd", "title": "Say hi"}],
            "configSchema": {
                "sections": [
                    {
                        "key": "general",
                        "fields": [
                            {"key": "greeting", "type": "string", "default": "你好"}
                        ],
                    }
                ]
            },
            "lifecycle": {"autoActivate": True},
        },
    },
]


def manifest_bytes(manifest):
    """包内 manifest.json 的字节形式（宿主解包后按同一规则读取）。"""
    return json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True).encode(
        "utf-8"
    )


def build_package(out_path, manifest):
    """生成插件包；已有同 manifest 的包直接复用。

    为什么不每次重打包：zip 内条目会写入打包时刻的时间戳，重新打包后
    sha256 会变，而 sha256 是索引与线上制品（Gitee raw）的对账依据——
    索引改了、线上制品没改，两边就对不上，宿主会拒绝安装。
    """
    wanted = manifest_bytes(manifest)
    if os.path.exists(out_path):
        try:
            with zipfile.ZipFile(out_path) as archive:
                current = archive.read("manifest.json")
        except (zipfile.BadZipFile, KeyError):
            current = None
        if current == wanted:
            with open(out_path, "rb") as handle:
                data = handle.read()
            return {"sha256": hashlib.sha256(data).hexdigest(), "size": len(data)}
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with zipfile.ZipFile(out_path, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("manifest.json", wanted)
        archive.writestr("classes.dex", "demo-dex-placeholder")
    with open(out_path, "rb") as handle:
        data = handle.read()
    return {"sha256": hashlib.sha256(data).hexdigest(), "size": len(data)}


def main(argv):
    out_dir = (
        os.path.abspath(argv[1])
        if len(argv) > 1
        else os.path.join(ROOT, "examples", "repo")
    )
    public_key = public_key_from_seed(SEED)
    key_b64 = base64.b64encode(public_key).decode("ascii")

    meta = {
        "repoVersion": 1,
        "name": "kotion-repo",
        "owner": "luSJX",
        "homepage": "https://gitee.com/luSJX/kotion-repo",
        "description": "Kotion 插件市场仓库：插件索引 index.json、信任锚 repository.json 与已签名制品",
        "updatedAt": "2026-12-08T00:00:00Z",
        "keys": [
            {
                "id": "k1",
                "alg": "ed25519",
                "publicKey": key_b64,
                "comment": "示例发布密钥，仅用于测试",
            }
        ],
    }
    os.makedirs(out_dir, exist_ok=True)
    with open(os.path.join(out_dir, "repository.json"), "w", encoding="utf-8") as handle:
        json.dump(meta, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write(chr(10))

    plugins = []
    for plugin in PLUGINS:
        version = plugin["manifest"]["version"]
        package_path = os.path.join(
            out_dir, "packages", plugin["name"], version, "plugin.apk"
        )
        digest = build_package(package_path, plugin["manifest"])
        entry = {
            "version": version,
            "url": "packages/%s/%s/plugin.apk" % (plugin["name"], version),
            "sha256": digest["sha256"],
            "size": digest["size"],
            "api": {"minVersion": 1, "maxVersion": 3},
            "astVersion": 2,
            "sigAlg": "ed25519",
            "publishedAt": "2026-01-01T00:00:00Z",
            "changelog": "首个版本",
            "dependencies": plugin["manifest"].get("dependencies", []),
            "provides": plugin["manifest"].get("provides", []),
            "requires": plugin["manifest"].get("requires", []),
            "entries": [plugin["manifest"]["entry"]["class"]],
        }
        payload = {k: v for k, v in entry.items() if k != "signature"}
        entry["signature"] = base64.b64encode(
            sign(canonical_json(payload), SEED, public_key)
        ).decode("ascii")
        plugins.append(
            {
                "name": plugin["name"],
                "displayName": plugin["displayName"],
                "description": plugin["description"],
                "license": plugin["license"],
                "tags": plugin["tags"],
                "versions": [entry],
            }
        )

    index = {
        "repoVersion": 1,
        "name": "kotion-repo",
        "owner": "luSJX",
        "homepage": "https://gitee.com/luSJX/kotion-repo",
        "baseUrl": "",
        "updatedAt": "2026-12-08T00:00:00Z",
        "sigAlg": "ed25519",
        "plugins": plugins,
    }
    payload = {k: v for k, v in index.items() if k != "signature"}
    index["signature"] = base64.b64encode(
        sign(canonical_json(payload), SEED, public_key)
    ).decode("ascii")
    with open(os.path.join(out_dir, "index.json"), "w", encoding="utf-8") as handle:
        json.dump(index, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write(chr(10))

    print("已生成示例仓库: " + out_dir)
    print("发布公钥(base64): " + key_b64)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
