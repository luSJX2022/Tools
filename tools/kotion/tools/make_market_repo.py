"""生成「插件市场」仓库：真实内置插件的索引 + 信任锚 + README。

与 make_example_repo.py 的区别：
- 示例仓库是给宿主做离线兜底的演示仓库，插件包是占位制品；
- 这个仓库是真正对外的市场：索引里的插件是 App 内置插件打的真实 dex 制品，
  装上后能被 DexClassLoader 装载。

用法：
    python3 tools/make_market_repo.py [--out <仓库目录>]
"""

import argparse
import base64
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "tools", "kotion", "python"))
sys.path.insert(0, HERE)

from kotion.ed25519 import public_key_from_seed, sign  # noqa: E402
from kotion.repo import canonical_json  # noqa: E402

import build_plugin_artifacts  # noqa: E402

# 与示例仓库同一个测试用发布密钥（sha256("kotion-demo-seed") 派生）。
# 换成正式发布时这里必须换成真随机种子，并且私钥只留在发布机上。
SEED = build_plugin_artifacts.hashlib.sha256(b"kotion-demo-seed").digest()

REPO_NAME = "kotion-repo"
OWNER = "luSJX"
HOMEPAGE = "https://gitee.com/luSJX/kotion-repo"
UPDATED_AT = "2026-12-18T00:00:00Z"

README_HEADER = """# Kotion 插件市场

Kotion 插件体系 v2 的插件市场仓库。App 内「设置 → 插件 → 插件市场」默认从这里拉取插件索引与制品。

- 仓库地址：https://gitee.com/luSJX/kotion-repo
- raw 基址：https://gitee.com/luSJX/kotion-repo/raw/master/

## 目录结构

```
repository.json                          信任锚：仓库元信息 + ed25519 公钥
index.json                               插件索引（索引级 + 条目级签名）
packages/<name>/<version>/plugin.apk     插件制品（zip：classes.dex + manifest.json）
```

## 本仓库提供的插件

| 插件 | 版本 | 说明 |
| --- | --- | --- |
"""

README_EN_HEADER = """# Kotion Plugin Market

The plugin-market repository of the Kotion plugin system (v2). In the app, "Settings → Plugins → Plugin Market" pulls the plugin index and artifacts from here by default.

- Repository: https://gitee.com/luSJX/kotion-repo
- Raw base URL: https://gitee.com/luSJX/kotion-repo/raw/master/

## Layout

```
repository.json                          trust anchor: repository metadata + ed25519 public key
index.json                               plugin index (index-level and per-entry signatures)
packages/<name>/<version>/plugin.apk     plugin artifact (zip: classes.dex + manifest.json)
```

## Plugins in this repository

| Plugin | Version | Description |
| --- | --- | --- |
"""

README_EN_FOOTER = """
## Index and artifacts

- `index.json` lists every installable plugin and version; each version entry carries `size`, `sha256` and an ed25519 signature.
- Host verification order: download → compare size and sha256 → verify signature → install to disk. Any failure means the install is rejected.
- An artifact is a zip with `classes.dex` (plugin bytecode) and `manifest.json` (the manifest; `entry.class` points at the class implementing `com.qzkt.kotion.KotionPlugin`) in its root.
- Optional extension field `versions[].entries`: fully qualified plugin entry classes. When empty, the host reads `entry.class` from `manifest.json` inside the artifact.

## Trust model

| Mode | Behaviour |
| --- | --- |
| pinned | only user-pinned public keys are trusted |
| TOFU (default) | the repository key is remembered on first use; a changed key rejects the whole repository |
| open | only sha256 is checked, signatures are skipped (intranet mirror / offline) |

When the remote repository is unreachable, the app first shows the index cached from the last successful fetch (so cloud plugins and versions are still listed offline), and falls back to the bundled sample repository only when there is no cache; the market screen says so. A changed key or an invalid signature is a trust failure: the app reports the error and does not fall back or use the cache.

## Publishing

The publish script lives in the app repository at `tools/kotion/tools/publish_gitee.py`. The token is read from the `GITEE_TOKEN` environment variable only — never from the command line, never written to disk.

```bash
export GITEE_TOKEN=<gitee personal access token>
python tools/kotion/tools/publish_gitee.py --owner luSJX --repo kotion-repo --source tools/kotion/examples/market-repo
```

Artifacts are produced from the plugin modules' AARs by `tools/kotion/tools/build_plugin_artifacts.py`; the index and its signatures by `tools/kotion/tools/make_market_repo.py`.

## Verifying

```bash
cd tools/kotion
python -c "import sys; sys.path.insert(0,'python'); from kotion.cli import main; sys.argv=['kotion','repo','verify','examples/market-repo']; main()"
```

> The signing key is derived from a fixed test seed (`sha256("kotion-demo-seed")`). It demonstrates and self-tests the pipeline only; do not use it for real publishing.
> The academic feature ships as a plugin (`jw`): the host no longer has a built-in academic tab, and the tool page shows the entry only after the user installs the "教务" plugin from the market. Anime is still a first-class app feature with no separate plugin entry.
"""

README_FOOTER = """
## 索引与制品

- `index.json` 列出全部可安装插件与版本，每个版本条目带 `size`、`sha256` 与 ed25519 签名。
- 宿主校验顺序：下载 → 比对 size 与 sha256 → 验签 → 落盘安装；任一步失败即拒绝安装。
- 制品是 zip，根目录放 `classes.dex`（插件字节码）与 `manifest.json`（清单，
  `entry.class` 指向实现 `com.qzkt.kotion.KotionPlugin` 的类）。
- 可选扩展字段 `versions[].entries`：外置插件入口类全限定名；留空时宿主从制品包内的
  `manifest.json` 读 `entry.class`。

## 信任模型

| 模式 | 行为 |
| --- | --- |
| pinned | 只信任用户手动 pin 的公钥，仓库自述的密钥一律不认 |
| TOFU（默认） | 首次访问记住仓库公钥，之后公钥变化即拒绝整个仓库 |
| 开放 | 只校验 sha256，不验签（内网镜像 / 离线场景） |

远程仓库不可达时会先显示上次拉取成功的本地索引缓存（断网也能列出云端插件与版本，装插件仍需联网），没有缓存才回落到随 App 内置的示例仓库，两种情况市场页都会提示；公钥变化、签名无效属于信任失败，直接报错，不回落也不用缓存。

## 发布新插件

发布脚本位于 App 仓库的 `tools/kotion/tools/publish_gitee.py`，令牌只从环境变量 `GITEE_TOKEN` 读取，不进命令行、不落盘。

```bash
export GITEE_TOKEN=<Gitee 私人令牌>
python tools/kotion/tools/publish_gitee.py --owner luSJX --repo kotion-repo --source tools/kotion/examples/market-repo
```

制品本身由 `tools/kotion/tools/build_plugin_artifacts.py` 从插件模块的 AAR 打出来，
索引与签名由 `tools/kotion/tools/make_market_repo.py` 生成。

## 校验仓库

```bash
cd tools/kotion
python -c "import sys; sys.path.insert(0,'python'); from kotion.cli import main; sys.argv=['kotion','repo','verify','examples/market-repo']; main()"
```

> 签名密钥为测试用固定种子派生（`sha256("kotion-demo-seed")`），仅用于演示与自测，**不要用于真实发布**。
> 教务以插件（`jw`）形式发布：宿主不再内置教务页签，用户从市场装上「教务」插件后，
> 工具页才会出现对应入口。影视仍是 App 自身的一级功能，没有单独的插件条目。
"""


def write_json(path, payload):
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(payload, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write(chr(10))


def main(argv):
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--out",
        default=os.path.join(ROOT, "tools", "kotion", "examples", "market-repo"),
        help="市场仓库目录",
    )
    parser.add_argument("--skip-build", action="store_true", help="不重新打制品，直接用现成的")
    args = parser.parse_args(argv[1:])

    out_dir = os.path.abspath(args.out)
    if not args.skip_build:
        build_plugin_artifacts.main(["build_plugin_artifacts.py", "--out", out_dir])

    artifacts_path = os.path.join(os.path.dirname(out_dir), "market-artifacts.json")
    with open(artifacts_path, "r", encoding="utf-8") as handle:
        artifacts = json.load(handle)["plugins"]

    public_key = public_key_from_seed(SEED)
    key_b64 = base64.b64encode(public_key).decode("ascii")

    plugins = []
    for item in artifacts:
        entry = {
            "version": item["version"],
            "url": item["url"],
            "sha256": item["sha256"],
            "size": item["size"],
            "api": {"minVersion": build_plugin_artifacts.API_MIN, "maxVersion": build_plugin_artifacts.API_MAX},
            "astVersion": build_plugin_artifacts.AST_VERSION,
            "sigAlg": "ed25519",
            "publishedAt": UPDATED_AT,
            "changelog": "首个市场版本",
            "dependencies": [],
            "provides": [],
            "requires": [],
            "entries": [item["entry"]],
        }
        payload = {k: v for k, v in entry.items() if k != "signature"}
        entry["signature"] = base64.b64encode(sign(canonical_json(payload), SEED, public_key)).decode("ascii")
        plugins.append(
            {
                "name": item["id"],
                "displayName": item["display"],
                "description": item["description"],
                "license": "MIT",
                "tags": item["tags"],
                "versions": [entry],
            }
        )

    index = {
        "repoVersion": 1,
        "name": REPO_NAME,
        "owner": OWNER,
        "homepage": HOMEPAGE,
        "baseUrl": "",
        "updatedAt": UPDATED_AT,
        "sigAlg": "ed25519",
        "plugins": plugins,
    }
    payload = {k: v for k, v in index.items() if k != "signature"}
    index["signature"] = base64.b64encode(sign(canonical_json(payload), SEED, public_key)).decode("ascii")

    meta = {
        "repoVersion": 1,
        "name": REPO_NAME,
        "owner": OWNER,
        "homepage": HOMEPAGE,
        "description": "Kotion 插件市场仓库：插件索引 index.json、信任锚 repository.json 与已签名制品",
        "updatedAt": UPDATED_AT,
        "keys": [
            {
                "id": "k1",
                "alg": "ed25519",
                "publicKey": key_b64,
                "comment": "示例发布密钥，仅用于测试",
            }
        ],
    }

    write_json(os.path.join(out_dir, "index.json"), index)
    write_json(os.path.join(out_dir, "repository.json"), meta)

    rows = "".join(
        "| %s | %s | %s |\n" % (p["displayName"], p["versions"][0]["version"], p["description"])
        for p in plugins
    )
    with open(os.path.join(out_dir, "README.md"), "w", encoding="utf-8") as handle:
        handle.write(README_HEADER + rows + README_FOOTER)
    with open(os.path.join(out_dir, "README.en.md"), "w", encoding="utf-8") as handle:
        handle.write(README_EN_HEADER + rows + README_EN_FOOTER)

    print("已生成市场仓库: " + out_dir)
    print("插件数: %d" % len(plugins))
    print("发布公钥(base64): " + key_b64)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
