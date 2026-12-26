"""插件仓库 / 市场规范：索引结构、选版、校验与签名载荷。

仓库布局（可托管在 Git 仓库、对象存储或 HTTP 目录）
  repository.json        仓库元信息与信任锚（发布者公钥）
  index.json             插件索引（所有可安装版本）
  packages/<name>/<version>/plugin.apk   制品

签名
  条目级签名：对版本条目（去掉 signature 字段）做规范化 JSON 后 ed25519 签名。
  索引级签名：对整个索引（去掉 signature 字段）做规范化 JSON 后 ed25519 签名，
  签名密钥必须出现在 repository.json 的 keys 中。
  sha256 覆盖制品字节，任何情况下都强制校验。
"""

from __future__ import annotations

import base64
import hashlib
import json
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Sequence, Tuple

from .ed25519 import verify as ed25519_verify
from .semver import Version, VersionError, VersionRange

__all__ = [
    "REPO_INDEX_VERSION",
    "RepoError",
    "ReleaseVersion",
    "PluginEntry",
    "RepositoryIndex",
    "RepositoryMeta",
    "canonical_json",
    "signature_payload",
    "sha256_file",
    "verify_release_signature",
    "validate_index",
    "validate_meta",
    "select_release",
]

REPO_INDEX_VERSION = 1


class RepoError(Exception):
    """仓库结构非法。"""

    def __init__(self, code: str, message: str, path: str = ""):
        super().__init__(message)
        self.code = code
        self.message = message
        self.path = path

    def to_dict(self) -> dict:
        return {"code": self.code, "message": self.message, "path": self.path}


def canonical_json(obj) -> bytes:
    """规范化 JSON：键排序、无多余空白、UTF-8。签名载荷必须走这里。"""
    return json.dumps(
        obj, sort_keys=True, separators=(",", ":"), ensure_ascii=False
    ).encode("utf-8")


def sha256_file(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def signature_payload(entry: dict) -> bytes:
    """版本条目的签名载荷：剔除 signature 字段后规范化。"""
    payload = {k: v for k, v in entry.items() if k != "signature"}
    return canonical_json(payload)


@dataclass
class ReleaseVersion:
    version: str
    url: str
    sha256: str
    size: int = 0
    api_min: int = 0
    api_max: Optional[int] = None
    ast_version: int = 2
    signature: str = ""
    sig_alg: str = "ed25519"
    published_at: str = ""
    changelog: str = ""
    dependencies: List[dict] = field(default_factory=list)
    provides: List[dict] = field(default_factory=list)
    requires: List[dict] = field(default_factory=list)
    # 外置插件入口类（Kotion 扩展字段）：留空时宿主从制品包内的 manifest.json 读
    entries: List[str] = field(default_factory=list)

    def to_dict(self) -> dict:
        return {
            "version": self.version,
            "url": self.url,
            "sha256": self.sha256,
            "size": self.size,
            "api": {"minVersion": self.api_min, "maxVersion": self.api_max},
            "astVersion": self.ast_version,
            "signature": self.signature,
            "sigAlg": self.sig_alg,
            "publishedAt": self.published_at,
            "changelog": self.changelog,
            "dependencies": list(self.dependencies),
            "provides": list(self.provides),
            "requires": list(self.requires),
            "entries": list(self.entries),
        }

    @property
    def api_range(self) -> str:
        if self.api_max is None:
            return ">=%d" % self.api_min
        return ">=%d <=%d" % (self.api_min, self.api_max)


@dataclass
class PluginEntry:
    name: str
    display_name: str = ""
    description: str = ""
    icon: str = ""
    homepage: str = ""
    license: str = ""
    tags: List[str] = field(default_factory=list)
    versions: List[ReleaseVersion] = field(default_factory=list)

    def to_dict(self) -> dict:
        return {
            "name": self.name,
            "displayName": self.display_name,
            "description": self.description,
            "icon": self.icon,
            "homepage": self.homepage,
            "license": self.license,
            "tags": list(self.tags),
            "versions": [v.to_dict() for v in self.versions],
        }


@dataclass
class RepositoryIndex:
    repo_version: int = REPO_INDEX_VERSION
    name: str = ""
    owner: str = ""
    base_url: str = ""
    updated_at: str = ""
    signature: str = ""
    sig_alg: str = "ed25519"
    plugins: List[PluginEntry] = field(default_factory=list)
    raw: dict = field(default_factory=dict)

    def to_dict(self) -> dict:
        return {
            "repoVersion": self.repo_version,
            "name": self.name,
            "owner": self.owner,
            "baseUrl": self.base_url,
            "updatedAt": self.updated_at,
            "signature": self.signature,
            "sigAlg": self.sig_alg,
            "plugins": [p.to_dict() for p in self.plugins],
        }

    def find(self, name: str) -> Optional[PluginEntry]:
        for entry in self.plugins:
            if entry.name == name:
                return entry
        return None


@dataclass
class RepositoryMeta:
    repo_version: int = REPO_INDEX_VERSION
    name: str = ""
    owner: str = ""
    homepage: str = ""
    description: str = ""
    updated_at: str = ""
    keys: List[dict] = field(default_factory=list)
    raw: dict = field(default_factory=dict)

    def trusted_key_ids(self) -> List[str]:
        return [str(k.get("id")) for k in self.keys]

    def key_by_id(self, key_id: str) -> Optional[dict]:
        for key in self.keys:
            if str(key.get("id")) == key_id:
                return key
        return None


def _require(doc: dict, key: str, path: str = "$"):
    if key not in doc:
        raise RepoError("MISSING_FIELD", "缺少必填字段 %s" % key, path + "." + key)
    return doc[key]


def validate_meta(doc: dict) -> RepositoryMeta:
    if not isinstance(doc, dict):
        raise RepoError("INVALID_META", "仓库元信息必须是对象", "$")
    repo_version = int(doc.get("repoVersion", REPO_INDEX_VERSION))
    if repo_version > REPO_INDEX_VERSION:
        raise RepoError(
            "UNSUPPORTED_REPO_VERSION",
            "仓库版本 %d 高于支持的 %d" % (repo_version, REPO_INDEX_VERSION),
            "$.repoVersion",
        )
    keys = doc.get("keys") or []
    if not isinstance(keys, list):
        raise RepoError("INVALID_TYPE", "keys 必须是数组", "$.keys")
    for index, key in enumerate(keys):
        item_path = "$.keys[%d]" % index
        if not isinstance(key, dict):
            raise RepoError("INVALID_TYPE", "公钥条目必须是对象", item_path)
        if not key.get("id"):
            raise RepoError("MISSING_FIELD", "公钥缺少 id", item_path + ".id")
        if key.get("alg", "ed25519") != "ed25519":
            raise RepoError("UNSUPPORTED_ALG", "仅支持 ed25519 签名", item_path + ".alg")
        raw_key = str(key.get("publicKey", ""))
        try:
            decoded = base64.b64decode(raw_key, validate=True)
        except Exception:
            raise RepoError("INVALID_KEY", "publicKey 必须是 base64", item_path + ".publicKey")
        if len(decoded) != 32:
            raise RepoError("INVALID_KEY", "ed25519 公钥必须是 32 字节", item_path + ".publicKey")
    return RepositoryMeta(
        repo_version=repo_version,
        name=str(doc.get("name", "")),
        owner=str(doc.get("owner", "")),
        homepage=str(doc.get("homepage", "")),
        description=str(doc.get("description", "")),
        updated_at=str(doc.get("updatedAt", "")),
        keys=list(keys),
        raw=doc,
    )


def validate_index(doc: dict) -> RepositoryIndex:
    if not isinstance(doc, dict):
        raise RepoError("INVALID_INDEX", "索引必须是对象", "$")
    repo_version = int(doc.get("repoVersion", REPO_INDEX_VERSION))
    if repo_version > REPO_INDEX_VERSION:
        raise RepoError(
            "UNSUPPORTED_REPO_VERSION",
            "索引版本 %d 高于支持的 %d" % (repo_version, REPO_INDEX_VERSION),
            "$.repoVersion",
        )
    plugins = doc.get("plugins")
    if not isinstance(plugins, list):
        raise RepoError("INVALID_TYPE", "plugins 必须是数组", "$.plugins")
    entries: List[PluginEntry] = []
    seen = set()
    for p_index, plugin in enumerate(plugins):
        p_path = "$.plugins[%d]" % p_index
        if not isinstance(plugin, dict):
            raise RepoError("INVALID_TYPE", "插件条目必须是对象", p_path)
        name = str(_require(plugin, "name", p_path))
        if name in seen:
            raise RepoError("DUPLICATE_PLUGIN", "索引中插件名重复: " + name, p_path + ".name")
        seen.add(name)
        versions = plugin.get("versions")
        if not isinstance(versions, list) or not versions:
            raise RepoError(
                "MISSING_VERSIONS", "插件 %s 缺少 versions" % name, p_path + ".versions"
            )
        parsed_versions: List[ReleaseVersion] = []
        for v_index, item in enumerate(versions):
            v_path = "%s.versions[%d]" % (p_path, v_index)
            if not isinstance(item, dict):
                raise RepoError("INVALID_TYPE", "版本条目必须是对象", v_path)
            version = str(_require(item, "version", v_path))
            try:
                Version.parse(version)
            except VersionError as exc:
                raise RepoError("INVALID_VERSION", str(exc), v_path + ".version")
            url = str(_require(item, "url", v_path))
            sha = str(_require(item, "sha256", v_path))
            if len(sha) != 64 or any(c not in "0123456789abcdef" for c in sha.lower()):
                raise RepoError(
                    "INVALID_SHA256", "sha256 必须是 64 位十六进制", v_path + ".sha256"
                )
            api = item.get("api") or {}
            api_min = int(api.get("minVersion", 0) or 0)
            api_max = api.get("maxVersion")
            api_max = None if api_max is None else int(api_max)
            ast_version = int(item.get("astVersion", 2) or 2)
            if ast_version < 1:
                raise RepoError("INVALID_AST_VERSION", "astVersion 必须 >= 1", v_path + ".astVersion")
            parsed_versions.append(
                ReleaseVersion(
                    version=version,
                    url=url,
                    sha256=sha.lower(),
                    size=int(item.get("size", 0) or 0),
                    api_min=api_min,
                    api_max=api_max,
                    ast_version=ast_version,
                    signature=str(item.get("signature", "")),
                    sig_alg=str(item.get("sigAlg", "ed25519")),
                    published_at=str(item.get("publishedAt", "")),
                    changelog=str(item.get("changelog", "")),
                    dependencies=list(item.get("dependencies") or []),
                    provides=list(item.get("provides") or []),
                    requires=list(item.get("requires") or []),
                    entries=[str(x) for x in (item.get("entries") or [])],
                )
            )
        parsed_versions.sort(key=lambda v: Version.parse(v.version))
        entries.append(
            PluginEntry(
                name=name,
                display_name=str(plugin.get("displayName", "")),
                description=str(plugin.get("description", "")),
                icon=str(plugin.get("icon", "")),
                homepage=str(plugin.get("homepage", "")),
                license=str(plugin.get("license", "")),
                tags=list(plugin.get("tags") or []),
                versions=parsed_versions,
            )
        )
    return RepositoryIndex(
        repo_version=repo_version,
        name=str(doc.get("name", "")),
        owner=str(doc.get("owner", "")),
        base_url=str(doc.get("baseUrl", "")),
        updated_at=str(doc.get("updatedAt", "")),
        signature=str(doc.get("signature", "")),
        sig_alg=str(doc.get("sigAlg", "ed25519")),
        plugins=entries,
        raw=doc,
    )


def verify_release_signature(entry: dict, public_key_b64: str) -> bool:
    """用 base64 公钥校验版本条目的 ed25519 签名。"""
    if not public_key_b64:
        return False
    try:
        key = base64.b64decode(public_key_b64, validate=True)
    except Exception:
        return False
    signature_b64 = str(entry.get("signature", ""))
    if not signature_b64:
        return False
    try:
        signature = base64.b64decode(signature_b64, validate=True)
    except Exception:
        return False
    return ed25519_verify(key, signature, signature_payload(entry))


def verify_index_signature(index: dict, public_key_b64: str) -> bool:
    payload = {k: v for k, v in index.items() if k != "signature"}
    signature_b64 = str(index.get("signature", ""))
    if not signature_b64:
        return False
    try:
        key = base64.b64decode(public_key_b64, validate=True)
        signature = base64.b64decode(signature_b64, validate=True)
    except Exception:
        return False
    return ed25519_verify(key, signature, canonical_json(payload))


def select_release(
    index: RepositoryIndex,
    name: str,
    *,
    host_api_version: int = 1,
    supported_ast_versions: Sequence[int] = (1, 2),
    version_range: str = "*",
    allow_prerelease: bool = False,
) -> Optional[ReleaseVersion]:
    """在索引中为插件挑一个可用版本。

    过滤条件：名称匹配、版本范围匹配、宿主 API 版本在条目声明范围内、
    清单 AST 版本受支持；多个候选时取版本号最高的。
    """
    entry = index.find(name)
    if entry is None:
        return None
    try:
        wanted = VersionRange.parse(version_range)
    except VersionError:
        return None
    candidates: List[ReleaseVersion] = []
    for release in entry.versions:
        parsed = Version.parse(release.version)
        if parsed.is_prerelease and not allow_prerelease:
            continue
        if not wanted.matches(parsed):
            continue
        if release.api_min > host_api_version:
            continue
        if release.api_max is not None and host_api_version > release.api_max:
            continue
        if release.ast_version not in supported_ast_versions:
            continue
        candidates.append(release)
    if not candidates:
        return None
    candidates.sort(key=lambda v: Version.parse(v.version))
    return candidates[-1]
