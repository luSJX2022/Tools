"""kotion 命令行：插件清单校验、依赖预检、安装/卸载、仓库管理。

子命令
  validate <file>        校验清单或插件包（zip/apk），打印 AST 摘要
  plan                   对已安装插件做依赖解析，输出激活顺序与跳过原因
  list                   列出已安装插件
  info <name>            显示单个插件详情
  install <archive>      安装插件包（可带 --sha256）
  uninstall <name>       卸载插件
  enable/disable <name>  切换启用状态（写宿主配置）
  repo add|list|verify   仓库管理
  search <keyword>       在仓库索引中检索
  sign                   用发布者私钥给仓库索引签名（发布侧）
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import sys
import zipfile
from typing import List, Optional

from . import __version__
from .ed25519 import public_key_from_seed, sign as ed25519_sign
from .manifest import (
    AST_VERSION_CURRENT,
    SUPPORTED_AST_VERSIONS,
    ManifestError,
    parse_bundle,
    parse_manifest,
)
from .model import PluginSpec
from .repo import (
    RepoError,
    canonical_json,
    select_release,
    validate_index,
    validate_meta,
    verify_index_signature,
    verify_release_signature,
)
from .resolver import resolve
from .store import MANIFEST_NAMES, PluginStore, StoreError

EXIT_OK = 0
EXIT_FAIL = 1
EXIT_USAGE = 2


def _load_manifest_document(path: str):
    """从 json 文件或 zip/apk 中读取清单文档。"""
    if not os.path.exists(path):
        raise ManifestError("NOT_FOUND", "文件不存在: " + path, path)
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as archive:
            names = archive.namelist()
            for candidate in MANIFEST_NAMES:
                if candidate in names:
                    with archive.open(candidate) as handle:
                        return json.loads(handle.read().decode("utf-8"))
        raise ManifestError("MISSING_MANIFEST", "安装包内缺少清单文件", path)
    with open(path, "r", encoding="utf-8") as handle:
        return json.load(handle)


def _print_json(payload) -> None:
    print(json.dumps(payload, ensure_ascii=False, indent=2, sort_keys=True))


def _cmd_validate(args) -> int:
    try:
        document = _load_manifest_document(args.path)
    except ManifestError as exc:
        _print_json({"ok": False, "error": exc.to_dict()})
        return EXIT_FAIL
    except (OSError, ValueError) as exc:
        _print_json({"ok": False, "error": {"code": "IO_ERROR", "message": str(exc)}})
        return EXIT_FAIL

    try:
        if isinstance(document, dict) and "entries" in document:
            asts = parse_bundle(document)
        else:
            asts = [parse_manifest(document)]
    except ManifestError as exc:
        _print_json({"ok": False, "error": exc.to_dict()})
        return EXIT_FAIL

    _print_json(
        {
            "ok": True,
            "astVersion": AST_VERSION_CURRENT,
            "plugins": [ast.to_dict() for ast in asts],
        }
    )
    return EXIT_OK


def _collect_specs(store: PluginStore) -> List[PluginSpec]:
    disabled = set(store.disabled_plugins())
    specs: List[PluginSpec] = []
    for path in store.plugin_dirs():
        name = os.path.basename(path)
        try:
            document = store.read_manifest_doc(name)
            ast = parse_manifest(document)
        except (StoreError, ManifestError, OSError, ValueError):
            continue
        specs.append(ast.to_spec(enabled=name not in disabled, source=path))
    return specs


def _cmd_plan(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    specs = _collect_specs(store)
    resolution = resolve(
        specs,
        host_api_version=args.api_version,
        supported_ast_versions=tuple(SUPPORTED_AST_VERSIONS),
    )
    payload = resolution.to_dict()
    payload["apiVersion"] = args.api_version
    if args.json:
        _print_json(payload)
        return EXIT_OK if resolution.ok else EXIT_FAIL
    print("激活顺序: " + (" -> ".join(resolution.order) or "(空)"))
    for name in sorted(resolution.skipped):
        print("  跳过 %s: %s" % (name, resolution.skip_detail.get(name, "")))
    for issue in resolution.issues:
        print("  [%s] %s %s" % (issue.level, issue.plugin or "-", issue.message))
    return EXIT_OK if resolution.ok else EXIT_FAIL


def _cmd_list(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    disabled = set(store.disabled_plugins())
    rows = []
    for path in store.plugin_dirs():
        name = os.path.basename(path)
        try:
            document = store.read_manifest_doc(name)
            ast = parse_manifest(document)
            version = ast.version
            display = ast.display_name or name
        except Exception:
            version = "?"
            display = name
        rows.append(
            {
                "name": name,
                "displayName": display,
                "version": version,
                "enabled": name not in disabled,
                "path": path,
            }
        )
    if args.json:
        _print_json(rows)
    else:
        for row in rows:
            print(
                "%-24s %-10s %s"
                % (row["name"], row["version"], "启用" if row["enabled"] else "禁用")
            )
    return EXIT_OK


def _cmd_info(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    try:
        document = store.read_manifest_doc(args.name)
        ast = parse_manifest(document)
    except (StoreError, ManifestError) as exc:
        _print_json({"ok": False, "error": str(exc)})
        return EXIT_FAIL
    _print_json({"ok": True, "plugin": ast.to_dict()})
    return EXIT_OK


def _cmd_install(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    try:
        installed = store.install_archive(
            args.archive, name=args.name, expected_sha256=args.sha256
        )
    except (StoreError, ManifestError) as exc:
        _print_json({"ok": False, "error": str(exc)})
        return EXIT_FAIL
    state = store.read_state()
    state.setdefault("installed", {})[installed.name] = {
        "version": installed.version,
        "sha256": installed.sha256,
        "source": installed.source,
    }
    store.write_state(state)
    _print_json(
        {
            "ok": True,
            "installed": {
                "name": installed.name,
                "version": installed.version,
                "path": installed.path,
                "sha256": installed.sha256,
            },
        }
    )
    return EXIT_OK


def _cmd_uninstall(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    removed = store.uninstall(args.name)
    _print_json({"ok": removed, "name": args.name})
    return EXIT_OK if removed else EXIT_FAIL


def _cmd_toggle(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    disabled = bool(getattr(args, "disabled", False))
    store.set_disabled(args.name, disabled)
    _print_json({"ok": True, "name": args.name, "disabled": disabled})
    return EXIT_OK


def _repo_dir(path: str) -> str:
    return os.path.abspath(path)


def _cmd_repo_add(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    directory = _repo_dir(args.path)
    meta = validate_meta(_read_json(os.path.join(directory, "repository.json")))
    index = validate_index(_read_json(os.path.join(directory, "index.json")))
    state = store.read_state()
    repos = [r for r in state.get("repos", []) if r.get("path") != directory]
    repos.append({"path": directory, "name": meta.name or index.name, "owner": meta.owner})
    state["repos"] = repos
    store.write_state(state)
    _print_json({"ok": True, "path": directory, "name": meta.name, "plugins": len(index.plugins)})
    return EXIT_OK


def _cmd_repo_list(args) -> int:
    store = PluginStore(args.root)
    store.ensure()
    repos = store.read_state().get("repos", [])
    if args.json:
        _print_json(repos)
    else:
        for repo in repos:
            print("%s  %s" % (repo.get("path", ""), repo.get("name", "")))
    return EXIT_OK


def _cmd_repo_verify(args) -> int:
    directory = _repo_dir(args.path)
    meta = validate_meta(_read_json(os.path.join(directory, "repository.json")))
    index_doc = _read_json(os.path.join(directory, "index.json"))
    index = validate_index(index_doc)
    results = {"meta": meta.name, "index": index.name, "plugins": len(index.plugins), "keys": []}
    trusted = store_keys = PluginStore(args.root).read_trusted_keys()
    key_ids = {str(k.get("id")): str(k.get("publicKey", "")) for k in (meta.keys + trusted)}
    index_ok = False
    for key_id, public_key in key_ids.items():
        ok = verify_index_signature(index_doc, public_key)
        results["keys"].append({"id": key_id, "indexSignature": ok})
        if ok:
            index_ok = True
    results["indexSignatureValid"] = index_ok
    per_release = []
    for plugin in index.plugins:
        for release in plugin.versions:
            entry = release.to_dict()
            verified = any(
                verify_release_signature(entry, public_key)
                for public_key in key_ids.values()
            )
            per_release.append(
                {"plugin": plugin.name, "version": release.version, "signatureValid": verified}
            )
    results["releases"] = per_release
    results["ok"] = index_ok and all(r["signatureValid"] for r in per_release)
    _print_json(results)
    return EXIT_OK if results["ok"] else EXIT_FAIL


def _cmd_search(args) -> int:
    directory = _repo_dir(args.repo)
    index = validate_index(_read_json(os.path.join(directory, "index.json")))
    keyword = args.keyword.lower()
    hits = []
    for plugin in index.plugins:
        haystack = " ".join(
            [plugin.name, plugin.display_name, plugin.description, " ".join(plugin.tags)]
        ).lower()
        if keyword in haystack:
            hits.append(
                {
                    "name": plugin.name,
                    "displayName": plugin.display_name,
                    "description": plugin.description,
                    "versions": [v.version for v in plugin.versions],
                }
            )
    _print_json({"query": args.keyword, "results": hits})
    return EXIT_OK


def _cmd_sign(args) -> int:
    directory = _repo_dir(args.path)
    meta = validate_meta(_read_json(os.path.join(directory, "repository.json")))
    key = meta.key_by_id(args.key_id)
    if key is None:
        _print_json({"ok": False, "error": "找不到 key id: " + args.key_id})
        return EXIT_FAIL
    seed = base64.b64decode(args.seed)
    public_key = public_key_from_seed(seed)
    expected = str(key.get("publicKey", ""))
    if expected and expected != base64.b64encode(public_key).decode():
        _print_json({"ok": False, "error": "私钥与公钥不匹配"})
        return EXIT_FAIL
    index_path = os.path.join(directory, "index.json")
    index_doc = _read_json(index_path)
    payload = {k: v for k, v in index_doc.items() if k != "signature"}
    signature = ed25519_sign(canonical_json(payload), seed, public_key)
    index_doc["signature"] = base64.b64encode(signature).decode()
    index_doc["sigAlg"] = "ed25519"
    with open(index_path, "w", encoding="utf-8") as handle:
        json.dump(index_doc, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write("\n")
    _print_json({"ok": True, "signed": index_path})
    return EXIT_OK


def _read_json(path: str):
    with open(path, "r", encoding="utf-8") as handle:
        return json.load(handle)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="kotion", description="Kotion 插件工具链")
    parser.add_argument("--version", action="version", version="kotion " + __version__)
    parser.add_argument(
        "--root",
        default=os.environ.get("KOTION_HOME", os.path.expanduser("~/.kotion")),
        help="插件仓库根目录（默认 ~/.kotion，可用 KOTION_HOME 覆盖）",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("validate", help="校验清单或插件包")
    p.add_argument("path")
    p.set_defaults(func=_cmd_validate)

    p = sub.add_parser("plan", help="依赖解析与激活顺序预检")
    p.add_argument("--api-version", type=int, default=1)
    p.add_argument("--json", action="store_true")
    p.set_defaults(func=_cmd_plan)

    p = sub.add_parser("list", help="列出已安装插件")
    p.add_argument("--json", action="store_true")
    p.set_defaults(func=_cmd_list)

    p = sub.add_parser("info", help="查看插件详情")
    p.add_argument("name")
    p.set_defaults(func=_cmd_info)

    p = sub.add_parser("install", help="安装插件包")
    p.add_argument("archive")
    p.add_argument("--name", default=None)
    p.add_argument("--sha256", default=None)
    p.set_defaults(func=_cmd_install)

    p = sub.add_parser("uninstall", help="卸载插件")
    p.add_argument("name")
    p.set_defaults(func=_cmd_uninstall)

    p = sub.add_parser("enable", help="启用插件")
    p.add_argument("name")
    p.set_defaults(func=_cmd_toggle, disabled=False)

    p = sub.add_parser("disable", help="禁用插件")
    p.add_argument("name")
    p.set_defaults(func=_cmd_toggle, disabled=True)

    p = sub.add_parser("repo", help="仓库管理")
    repo_sub = p.add_subparsers(dest="repo_command", required=True)

    q = repo_sub.add_parser("add", help="登记本地仓库目录")
    q.add_argument("path")
    q.set_defaults(func=_cmd_repo_add)

    q = repo_sub.add_parser("list", help="列出已登记仓库")
    q.add_argument("--json", action="store_true")
    q.set_defaults(func=_cmd_repo_list)

    q = repo_sub.add_parser("verify", help="校验仓库索引与制品签名")
    q.add_argument("path")
    q.set_defaults(func=_cmd_repo_verify)

    p = sub.add_parser("search", help="检索仓库索引")
    p.add_argument("keyword")
    p.add_argument("--repo", required=True)
    p.set_defaults(func=_cmd_search)

    p = sub.add_parser("sign", help="给仓库索引签名（发布侧）")
    p.add_argument("path")
    p.add_argument("--key-id", required=True)
    p.add_argument("--seed", required=True, help="base64 编码的 32 字节私钥种子")
    p.set_defaults(func=_cmd_sign)

    return parser


def main(argv: Optional[List[str]] = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    try:
        return args.func(args)
    except (ManifestError, RepoError, StoreError) as exc:
        _print_json({"ok": False, "error": getattr(exc, "to_dict", lambda: str(exc))()})
        return EXIT_FAIL
    except FileNotFoundError as exc:
        _print_json({"ok": False, "error": {"code": "NOT_FOUND", "message": str(exc)}})
        return EXIT_FAIL


if __name__ == "__main__":
    sys.exit(main())
