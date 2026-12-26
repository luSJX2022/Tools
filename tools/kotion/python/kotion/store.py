"""插件仓库落盘布局与原子安装。

目录布局与 APK 内置实现保持一致：
  <root>/kotion/plugins/<name>/...     已安装插件
  <root>/kotion/plugins.json           宿主配置（disabled / sections），由 App 维护
  <root>/kotion/state.json             CLI 侧状态（已安装制品、仓库、信任密钥）
  <root>/kotion/trusted-keys.json      信任锚（公钥）
  <root>/kotion/cache/                 下载缓存

安装采用“临时目录 + 原子 rename”，中途失败不会留下半个插件。
"""

from __future__ import annotations

import json
import os
import shutil
import tempfile
import zipfile
from dataclasses import dataclass
from typing import Dict, List, Optional

__all__ = ["PluginStore", "StoreError", "MANIFEST_NAMES"]

MANIFEST_NAMES = ("manifest.json", "plugin.json", "kotion.json")


class StoreError(Exception):
    """仓库存储操作失败。"""


@dataclass
class InstalledPlugin:
    name: str
    version: str
    path: str
    sha256: str = ""
    source: str = ""


class PluginStore:
    def __init__(self, root: str):
        self.root = os.path.abspath(root)
        self.kotion_dir = os.path.join(self.root, "kotion")
        self.plugins_dir = os.path.join(self.kotion_dir, "plugins")
        self.host_config_path = os.path.join(self.kotion_dir, "plugins.json")
        self.state_path = os.path.join(self.kotion_dir, "state.json")
        self.trusted_keys_path = os.path.join(self.kotion_dir, "trusted-keys.json")
        self.cache_dir = os.path.join(self.kotion_dir, "cache")

    # --- 初始化 ---------------------------------------------------------
    def ensure(self) -> None:
        for path in (self.kotion_dir, self.plugins_dir, self.cache_dir):
            os.makedirs(path, exist_ok=True)
        if not os.path.exists(self.host_config_path):
            self.write_host_config({"disabled": [], "sections": {}})
        if not os.path.exists(self.state_path):
            self.write_state({"installed": {}, "repos": []})

    # --- 宿主配置（与 App 共用，写入时保留未知字段）--------------------
    def read_host_config(self) -> dict:
        if not os.path.exists(self.host_config_path):
            return {"disabled": [], "sections": {}}
        try:
            with open(self.host_config_path, "r", encoding="utf-8") as handle:
                data = json.load(handle)
        except (OSError, ValueError) as exc:
            raise StoreError("无法读取宿主配置: %s" % exc)
        if not isinstance(data, dict):
            raise StoreError("宿主配置格式非法")
        data.setdefault("disabled", [])
        data.setdefault("sections", {})
        return data

    def write_host_config(self, config: dict) -> None:
        os.makedirs(self.kotion_dir, exist_ok=True)
        _atomic_write_json(self.host_config_path, config)

    def disabled_plugins(self) -> List[str]:
        return list(self.read_host_config().get("disabled", []))

    def set_disabled(self, name: str, disabled: bool) -> None:
        config = self.read_host_config()
        names = [x for x in config.get("disabled", []) if x != name]
        if disabled:
            names.append(name)
        config["disabled"] = sorted(set(names))
        self.write_host_config(config)

    # --- CLI 状态 --------------------------------------------------------
    def read_state(self) -> dict:
        if not os.path.exists(self.state_path):
            return {"installed": {}, "repos": []}
        try:
            with open(self.state_path, "r", encoding="utf-8") as handle:
                data = json.load(handle)
        except (OSError, ValueError) as exc:
            raise StoreError("无法读取状态文件: %s" % exc)
        data.setdefault("installed", {})
        data.setdefault("repos", [])
        return data

    def write_state(self, state: dict) -> None:
        os.makedirs(self.kotion_dir, exist_ok=True)
        _atomic_write_json(self.state_path, state)

    # --- 信任密钥 --------------------------------------------------------
    def read_trusted_keys(self) -> List[dict]:
        if not os.path.exists(self.trusted_keys_path):
            return []
        try:
            with open(self.trusted_keys_path, "r", encoding="utf-8") as handle:
                data = json.load(handle)
        except (OSError, ValueError):
            return []
        if isinstance(data, dict):
            return list(data.get("keys", []))
        return list(data)

    def write_trusted_keys(self, keys: List[dict]) -> None:
        os.makedirs(self.kotion_dir, exist_ok=True)
        _atomic_write_json(self.trusted_keys_path, {"keys": list(keys)})

    # --- 插件目录 --------------------------------------------------------
    def plugin_dirs(self) -> List[str]:
        if not os.path.isdir(self.plugins_dir):
            return []
        return sorted(
            os.path.join(self.plugins_dir, name)
            for name in os.listdir(self.plugins_dir)
            if os.path.isdir(os.path.join(self.plugins_dir, name))
            and not name.startswith(".")
        )

    def plugin_dir(self, name: str) -> str:
        return os.path.join(self.plugins_dir, name)

    def find_manifest(self, name: str) -> Optional[str]:
        base = self.plugin_dir(name)
        for candidate in MANIFEST_NAMES:
            path = os.path.join(base, candidate)
            if os.path.exists(path):
                return path
        return None

    def read_manifest_doc(self, name: str) -> dict:
        path = self.find_manifest(name)
        if not path:
            raise StoreError("插件 %s 没有清单文件" % name)
        with open(path, "r", encoding="utf-8") as handle:
            return json.load(handle)

    # --- 安装 / 卸载 -----------------------------------------------------
    def install_archive(self, archive_path: str, *, name: Optional[str] = None,
                        expected_sha256: Optional[str] = None) -> InstalledPlugin:
        """从 zip/apk 安装插件；先解到临时目录，再原子改名。"""
        if not os.path.exists(archive_path):
            raise StoreError("安装包不存在: " + archive_path)
        if expected_sha256:
            from .repo import sha256_file

            actual = sha256_file(archive_path)
            if actual.lower() != expected_sha256.lower():
                raise StoreError(
                    "sha256 校验失败: 期望 %s 实际 %s" % (expected_sha256, actual)
                )
        self.ensure()
        with zipfile.ZipFile(archive_path) as archive:
            manifest_entry = None
            names = archive.namelist()
            for candidate in MANIFEST_NAMES:
                if candidate in names:
                    manifest_entry = candidate
                    break
            if manifest_entry is None:
                raise StoreError("安装包内缺少清单文件（%s）" % "/".join(MANIFEST_NAMES))
            with archive.open(manifest_entry) as handle:
                manifest_doc = json.loads(handle.read().decode("utf-8"))
            plugin_name = name or manifest_doc.get("name")
            if not plugin_name:
                raise StoreError("清单缺少 name，无法确定插件名")
            staging = tempfile.mkdtemp(prefix=".staging-", dir=self.plugins_dir)
            try:
                archive.extractall(staging)
                target = self.plugin_dir(plugin_name)
                backup = None
                if os.path.exists(target):
                    backup = target + ".old"
                    if os.path.exists(backup):
                        shutil.rmtree(backup)
                    os.rename(target, backup)
                os.rename(staging, target)
                if backup and os.path.exists(backup):
                    shutil.rmtree(backup)
            except Exception:
                shutil.rmtree(staging, ignore_errors=True)
                raise
        from .repo import sha256_file

        return InstalledPlugin(
            name=plugin_name,
            version=str(manifest_doc.get("version", "")),
            path=self.plugin_dir(plugin_name),
            sha256=sha256_file(archive_path),
            source=os.path.abspath(archive_path),
        )

    def uninstall(self, name: str) -> bool:
        target = self.plugin_dir(name)
        if not os.path.isdir(target):
            return False
        shutil.rmtree(target)
        state = self.read_state()
        state.get("installed", {}).pop(name, None)
        self.write_state(state)
        return True


def _atomic_write_json(path: str, payload: dict) -> None:
    directory = os.path.dirname(path)
    os.makedirs(directory, exist_ok=True)
    handle = tempfile.NamedTemporaryFile(
        "w", encoding="utf-8", dir=directory, delete=False, suffix=".tmp"
    )
    try:
        json.dump(payload, handle, ensure_ascii=False, indent=2, sort_keys=True)
        handle.write("\n")
        handle.flush()
        os.fsync(handle.fileno())
    finally:
        handle.close()
    os.replace(handle.name, path)
