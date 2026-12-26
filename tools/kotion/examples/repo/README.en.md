# Kotion Plugin Market

The plugin-market repository of the Kotion plugin system (v2). In the app, "Settings → Plugins → Plugin Market" pulls the plugin index and artifacts from here by default.

- Repository: https://gitee.com/luSJX/kotion-repo
- Raw base URL: https://gitee.com/luSJX/kotion-repo/raw/master/

## Layout

```
repository.json                          trust anchor: repository metadata + ed25519 public key
index.json                               plugin index (index-level and per-entry signatures)
packages/<name>/<version>/plugin.apk     plugin artifact
```

## Index and artifacts

- `index.json` lists every installable plugin and version; each version entry carries `size`, `sha256` and an ed25519 signature.
- Host verification order: download → compare size and sha256 → verify signature → install to disk. Any failure means the install is rejected.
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
python tools/kotion/tools/publish_gitee.py --repo luSJX/kotion-repo --dir tools/kotion/examples/repo
```

> The signing key is derived from a fixed test seed (`sha256("kotion-demo-seed")`). It demonstrates the download → verify → checksum → install pipeline only; do not use it for real publishing.
