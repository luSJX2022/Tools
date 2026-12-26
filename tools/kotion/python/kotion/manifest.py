"""插件清单 AST：版本化语法、迁移链与语义校验。

AST 版本
  v1  声明式之前的形态，等价于代码内 KotionPlugin 的声明面：
      name / version / dependsOn / requiresApi / priority
      没有 astVersion 字段的清单一律按 v1 处理。
  v2  声明式清单：新增能力（provides/requires）、事件订阅、工具与命令声明、
      权限、配置 schema、宿主 API 上下界、入口类等。

迁移链
  宿主加载时先把任意受支持版本的清单迁移到 CURRENT 版本，
  迁移过程记录 migrated_from 与迁移步骤，便于诊断。

兼容策略
  - 新增可选字段属于向前兼容，不升 AST 版本，只在解析时忽略未知字段；
  - 字段语义变化、字段删除、必填项新增，必须升 AST 版本并提供迁移函数；
  - 宿主不支持更高 AST 版本时，插件以 SKIPPED_AST_VERSION 跳过并给出诊断。
"""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from .model import (
    CapabilityRequirement,
    CapabilitySpec,
    DependencySpec,
    PluginSpec,
)
from .semver import VersionError, VersionRange

__all__ = [
    "AST_VERSION_CURRENT",
    "SUPPORTED_AST_VERSIONS",
    "ManifestError",
    "PluginAst",
    "parse_manifest",
    "parse_bundle",
    "migrate",
    "MIGRATIONS",
]

AST_VERSION_CURRENT = 2
SUPPORTED_AST_VERSIONS = (1, 2)

_NAME_RE = re.compile(r"^[a-z0-9][a-z0-9._-]{0,63}$")
_CAPABILITY_RE = re.compile(r"^[a-z][a-z0-9-]*(\.[a-z0-9-]+)+$")
_EVENT_RE = re.compile(r"^[a-z][a-z0-9-]*(\.[a-z0-9*-]+)*$")
_KNOWN_PERMISSIONS = {
    "events:subscribe",
    "events:publish",
    "config:read",
    "config:write",
    "network",
    "storage",
    "tool:register",
    "command:register",
}


class ManifestError(Exception):
    """清单非法。code 用于机器判定，path 指向出错字段。"""

    def __init__(self, code: str, message: str, path: str = ""):
        super().__init__(message)
        self.code = code
        self.message = message
        self.path = path

    def to_dict(self) -> dict:
        return {"code": self.code, "message": self.message, "path": self.path}


@dataclass
class PluginAst:
    ast_version: int
    name: str
    version: str
    display_name: str = ""
    description: str = ""
    author: Dict[str, str] = field(default_factory=dict)
    icon: str = ""
    category: str = ""
    api_min: int = 0
    api_max: Optional[int] = None
    entry_class: str = ""
    permissions: List[str] = field(default_factory=list)
    dependencies: List[DependencySpec] = field(default_factory=list)
    provides: List[CapabilitySpec] = field(default_factory=list)
    requires: List[CapabilityRequirement] = field(default_factory=list)
    conflicts: List[DependencySpec] = field(default_factory=list)
    priority: int = 0
    subscribe_events: List[str] = field(default_factory=list)
    emit_events: List[str] = field(default_factory=list)
    tools: List[dict] = field(default_factory=list)
    commands: List[dict] = field(default_factory=list)
    config_sections: List[dict] = field(default_factory=list)
    auto_activate: bool = True
    migrated_from: Optional[int] = None
    migration_steps: List[str] = field(default_factory=list)
    warnings: List[str] = field(default_factory=list)
    raw: dict = field(default_factory=dict)

    def to_spec(self, *, enabled: bool = True, source: str = "") -> PluginSpec:
        """归一化成解析器输入。"""
        return PluginSpec(
            name=self.name,
            version=self.version,
            requires_api=self.api_min,
            priority=self.priority,
            enabled=enabled,
            ast_version=self.ast_version,
            dependencies=list(self.dependencies),
            provides=list(self.provides),
            requires=list(self.requires),
            conflicts=list(self.conflicts),
            source=source,
        )

    def to_dict(self) -> dict:
        return {
            "astVersion": self.ast_version,
            "name": self.name,
            "version": self.version,
            "displayName": self.display_name,
            "description": self.description,
            "author": dict(self.author),
            "icon": self.icon,
            "category": self.category,
            "api": {"minVersion": self.api_min, "maxVersion": self.api_max},
            "entry": {"class": self.entry_class},
            "permissions": list(self.permissions),
            "dependencies": [d.to_dict() for d in self.dependencies],
            "provides": [c.to_dict() for c in self.provides],
            "requires": [c.to_dict() for c in self.requires],
            "conflicts": [c.to_dict() for c in self.conflicts],
            "priority": self.priority,
            "events": {
                "subscribes": list(self.subscribe_events),
                "emits": list(self.emit_events),
            },
            "tools": list(self.tools),
            "commands": list(self.commands),
            "configSchema": {"sections": list(self.config_sections)},
            "lifecycle": {"autoActivate": self.auto_activate},
            "migratedFrom": self.migrated_from,
            "migrationSteps": list(self.migration_steps),
            "warnings": list(self.warnings),
        }


# --- 迁移链 ---------------------------------------------------------------

def _migrate_v1_to_v2(doc: dict) -> dict:
    """v1（代码内声明面） -> v2（声明式清单）。"""
    out = dict(doc)
    out["astVersion"] = 2
    dependencies = []
    for item in doc.get("dependsOn") or []:
        if isinstance(item, str):
            dependencies.append({"name": item, "version": "*"})
        elif isinstance(item, dict):
            dependencies.append(
                {
                    "name": item.get("name", ""),
                    "version": item.get("version", "*"),
                    "optional": bool(item.get("optional", False)),
                }
            )
    out["dependencies"] = dependencies
    api_min = int(doc.get("requiresApi") or 0)
    out["api"] = {"minVersion": api_min, "maxVersion": doc.get("maxApiVersion")}
    out.setdefault("name", doc.get("name", ""))
    out.setdefault("version", doc.get("version", "0.0.0"))
    out.setdefault("displayName", doc.get("displayName", ""))
    out.setdefault("description", doc.get("description", ""))
    out.setdefault("priority", int(doc.get("priority") or 0))
    out.setdefault("permissions", [])
    out.setdefault("provides", [])
    out.setdefault("requires", [])
    out.setdefault("conflicts", [])
    out.setdefault("events", {})
    out.setdefault("tools", [])
    out.setdefault("commands", [])
    out.setdefault("configSchema", {})
    out.setdefault("lifecycle", {})
    out.setdefault("entry", {})
    return out


MIGRATIONS = {1: _migrate_v1_to_v2}


def migrate(doc: dict) -> Tuple[dict, List[str]]:
    """把清单迁移到 AST_VERSION_CURRENT，返回 (新清单, 迁移步骤)。"""
    if not isinstance(doc, dict):
        raise ManifestError("INVALID_MANIFEST", "清单必须是 JSON 对象", "$")
    raw_version = doc.get("astVersion")
    if raw_version is None:
        version = 1
    else:
        try:
            version = int(raw_version)
        except (TypeError, ValueError):
            raise ManifestError(
                "INVALID_AST_VERSION", "astVersion 必须是整数", "astVersion"
            )
    if version > AST_VERSION_CURRENT:
        raise ManifestError(
            "UNSUPPORTED_AST_VERSION",
            "清单 AST 版本 %d 高于宿主支持的 %d" % (version, AST_VERSION_CURRENT),
            "astVersion",
        )
    if version < 1:
        raise ManifestError("INVALID_AST_VERSION", "astVersion 必须 >= 1", "astVersion")

    steps: List[str] = []
    original = version
    working = dict(doc)
    while version < AST_VERSION_CURRENT:
        migrator = MIGRATIONS.get(version)
        if migrator is None:
            raise ManifestError(
                "NO_MIGRATION_PATH",
                "缺少从 AST v%d 到 v%d 的迁移实现" % (version, version + 1),
                "astVersion",
            )
        working = migrator(working)
        steps.append("v%d->v%d" % (version, version + 1))
        version += 1
    working["astVersion"] = version
    if steps:
        working.setdefault("migratedFrom", original)
    return working, steps


# --- 解析与校验 -----------------------------------------------------------

def _require(doc: dict, key: str, path: str = "$") -> object:
    if key not in doc:
        raise ManifestError("MISSING_FIELD", "缺少必填字段 %s" % key, path + "." + key)
    return doc[key]


def _as_int(value, path: str, default: Optional[int] = None) -> int:
    if value is None:
        if default is None:
            raise ManifestError("INVALID_TYPE", "缺少整数字段", path)
        return default
    try:
        return int(value)
    except (TypeError, ValueError):
        raise ManifestError("INVALID_TYPE", "期望整数，得到 %r" % (value,), path)


def _as_str(value, path: str, default: str = "") -> str:
    if value is None:
        return default
    if not isinstance(value, str):
        raise ManifestError("INVALID_TYPE", "期望字符串，得到 %r" % (value,), path)
    return value


def _as_list(value, path: str) -> List:
    if value is None:
        return []
    if not isinstance(value, list):
        raise ManifestError("INVALID_TYPE", "期望数组，得到 %r" % (value,), path)
    return value


def _parse_dependencies(raw, path: str) -> List[DependencySpec]:
    out: List[DependencySpec] = []
    for index, item in enumerate(_as_list(raw, path)):
        item_path = "%s[%d]" % (path, index)
        if isinstance(item, str):
            out.append(DependencySpec(name=item))
            continue
        if not isinstance(item, dict):
            raise ManifestError("INVALID_TYPE", "依赖必须是对象或字符串", item_path)
        name = _as_str(item.get("name"), item_path + ".name")
        if not name:
            raise ManifestError("MISSING_FIELD", "依赖缺少 name", item_path + ".name")
        version = _as_str(item.get("version"), item_path + ".version", "*")
        _check_range(version, item_path + ".version")
        out.append(
            DependencySpec(
                name=name,
                version=version,
                optional=bool(item.get("optional", False)),
            )
        )
    return out


def _parse_capabilities(raw, path: str) -> List[CapabilitySpec]:
    out: List[CapabilitySpec] = []
    for index, item in enumerate(_as_list(raw, path)):
        item_path = "%s[%d]" % (path, index)
        if isinstance(item, str):
            out.append(CapabilitySpec(id=item))
            continue
        if not isinstance(item, dict):
            raise ManifestError("INVALID_TYPE", "能力声明必须是对象或字符串", item_path)
        cap_id = _as_str(item.get("id"), item_path + ".id")
        if not cap_id:
            raise ManifestError("MISSING_FIELD", "能力缺少 id", item_path + ".id")
        if not _CAPABILITY_RE.match(cap_id):
            raise ManifestError(
                "INVALID_CAPABILITY_ID",
                "能力 id 必须形如 a.b 的小写点分形式: " + cap_id,
                item_path + ".id",
            )
        out.append(
            CapabilitySpec(
                id=cap_id,
                version=_as_str(item.get("version"), item_path + ".version", "1.0.0"),
            )
        )
    return out


def _parse_requirements(raw, path: str) -> List[CapabilityRequirement]:
    out: List[CapabilityRequirement] = []
    for index, item in enumerate(_as_list(raw, path)):
        item_path = "%s[%d]" % (path, index)
        if isinstance(item, str):
            out.append(CapabilityRequirement(id=item))
            continue
        if not isinstance(item, dict):
            raise ManifestError("INVALID_TYPE", "能力需求必须是对象或字符串", item_path)
        cap_id = _as_str(item.get("id"), item_path + ".id")
        if not cap_id:
            raise ManifestError("MISSING_FIELD", "能力需求缺少 id", item_path + ".id")
        version = _as_str(item.get("version"), item_path + ".version", "*")
        _check_range(version, item_path + ".version")
        out.append(
            CapabilityRequirement(
                id=cap_id,
                version=version,
                optional=bool(item.get("optional", False)),
            )
        )
    return out


def _check_range(text: str, path: str) -> None:
    try:
        VersionRange.parse(text)
    except VersionError as exc:
        raise ManifestError("INVALID_VERSION_RANGE", str(exc), path)


def parse_manifest(doc: dict) -> PluginAst:
    """解析并校验清单，返回归一化 AST。"""
    migrated, steps = migrate(doc)
    warnings: List[str] = []

    name = _as_str(_require(migrated, "name"), "$.name").strip()
    if not _NAME_RE.match(name):
        raise ManifestError(
            "INVALID_NAME",
            "插件名必须是小写字母数字与 . _ - 组合: " + name,
            "$.name",
        )

    version = _as_str(_require(migrated, "version"), "$.version").strip()
    try:
        from .semver import Version

        Version.parse(version)
    except VersionError as exc:
        raise ManifestError("INVALID_VERSION", str(exc), "$.version")

    api = migrated.get("api") or {}
    api_min = _as_int(api.get("minVersion"), "$.api.minVersion", 0)
    api_max = api.get("maxVersion")
    api_max = None if api_max is None else _as_int(api_max, "$.api.maxVersion")
    if api_max is not None and api_max < api_min:
        raise ManifestError(
            "INVALID_API_RANGE", "api.maxVersion 不能小于 api.minVersion", "$.api"
        )

    entry = migrated.get("entry") or {}
    entry_class = _as_str(entry.get("class"), "$.entry.class")

    permissions = []
    for index, item in enumerate(_as_list(migrated.get("permissions"), "$.permissions")):
        text = _as_str(item, "$.permissions[%d]" % index)
        if text not in _KNOWN_PERMISSIONS:
            warnings.append("未知权限声明: " + text)
        permissions.append(text)

    events = migrated.get("events") or {}
    subscribe_events = [
        _as_str(x, "$.events.subscribes") for x in _as_list(events.get("subscribes"), "$.events.subscribes")
    ]
    emit_events = [
        _as_str(x, "$.events.emits") for x in _as_list(events.get("emits"), "$.events.emits")
    ]
    for event in subscribe_events + emit_events:
        if not _EVENT_RE.match(event):
            raise ManifestError(
                "INVALID_EVENT_NAME", "事件名非法: " + event, "$.events"
            )

    tools = []
    seen_tools = set()
    for index, item in enumerate(_as_list(migrated.get("tools"), "$.tools")):
        item_path = "$.tools[%d]" % index
        if not isinstance(item, dict):
            raise ManifestError("INVALID_TYPE", "工具声明必须是对象", item_path)
        tool_id = _as_str(item.get("id"), item_path + ".id")
        if not tool_id:
            raise ManifestError("MISSING_FIELD", "工具缺少 id", item_path + ".id")
        if tool_id in seen_tools:
            raise ManifestError("DUPLICATE_TOOL", "工具 id 重复: " + tool_id, item_path + ".id")
        seen_tools.add(tool_id)
        tools.append(item)

    commands = []
    for index, item in enumerate(_as_list(migrated.get("commands"), "$.commands")):
        item_path = "$.commands[%d]" % index
        if not isinstance(item, dict):
            raise ManifestError("INVALID_TYPE", "命令声明必须是对象", item_path)
        cmd_id = _as_str(item.get("id"), item_path + ".id")
        if not cmd_id:
            raise ManifestError("MISSING_FIELD", "命令缺少 id", item_path + ".id")
        commands.append(item)

    config_schema = migrated.get("configSchema") or {}
    config_sections = _as_list(config_schema.get("sections"), "$.configSchema.sections")

    lifecycle = migrated.get("lifecycle") or {}
    auto_activate = bool(lifecycle.get("autoActivate", True))

    author = migrated.get("author") or {}
    if isinstance(author, str):
        author = {"name": author}
    if not isinstance(author, dict):
        raise ManifestError("INVALID_TYPE", "author 必须是对象或字符串", "$.author")

    ast = PluginAst(
        ast_version=int(migrated.get("astVersion", AST_VERSION_CURRENT)),
        name=name,
        version=version,
        display_name=_as_str(migrated.get("displayName"), "$.displayName"),
        description=_as_str(migrated.get("description"), "$.description"),
        author={str(k): str(v) for k, v in author.items()},
        icon=_as_str(migrated.get("icon"), "$.icon"),
        category=_as_str(migrated.get("category"), "$.category"),
        api_min=api_min,
        api_max=api_max,
        entry_class=entry_class,
        permissions=permissions,
        dependencies=_parse_dependencies(migrated.get("dependencies"), "$.dependencies"),
        provides=_parse_capabilities(migrated.get("provides"), "$.provides"),
        requires=_parse_requirements(migrated.get("requires"), "$.requires"),
        conflicts=_parse_dependencies(migrated.get("conflicts"), "$.conflicts"),
        priority=_as_int(migrated.get("priority"), "$.priority", 0),
        subscribe_events=subscribe_events,
        emit_events=emit_events,
        tools=tools,
        commands=commands,
        config_sections=config_sections,
        auto_activate=auto_activate,
        migrated_from=migrated.get("migratedFrom"),
        migration_steps=steps,
        warnings=warnings,
        raw=migrated,
    )
    return ast


def parse_bundle(doc: dict) -> List[PluginAst]:
    """解析宿主侧的插件清单包：{"entries": [manifest, ...]}。

    兼容 APK 内置的 ExternalPlugins.Manifest(entries=...) 结构。
    """
    if not isinstance(doc, dict) or "entries" not in doc:
        raise ManifestError("INVALID_MANIFEST", "缺少 entries 数组", "$.entries")
    entries = _as_list(doc.get("entries"), "$.entries")
    out = []
    for index, entry in enumerate(entries):
        if not isinstance(entry, dict):
            raise ManifestError("INVALID_TYPE", "条目必须是对象", "$.entries[%d]" % index)
        try:
            out.append(parse_manifest(entry))
        except ManifestError as exc:
            raise ManifestError(exc.code, "entries[%d]: %s" % (index, exc.message), exc.path)
    return out
