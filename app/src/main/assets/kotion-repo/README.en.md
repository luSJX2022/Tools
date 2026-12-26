# Kotion Plugin Market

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
| 倒数日 | 1.0.0 | 纪念日、生日、出行的天数倒数，支持每年重复。 |
| 密钥守护 | 1.0.0 | TOTP 动态口令与 WireGuard 密钥校验，敏感信息只留在本地。 |
| 四级词库 | 1.0.0 | 本地四级词库练习与 AI 解析，出网走框架出口。 |
| 易校园 | 1.0.0 | 校园服务与电费查询，签名接口出网。 |
| 图书 | 1.0.0 | 本地书架、在线书源与阅读器。 |
| 快递信息 | 1.0.0 | 取件码、身份码与包裹进度，拼多多取快递。 |
| 教务 | 1.0.0 | 教务系统接入：课表、成绩、考试安排与选课。 |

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
