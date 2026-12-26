"""插件声明模型。

这一层是“运行时无关”的纯数据描述：清单 AST、代码内插件、仓库条目
都可以归一化成 PluginSpec 交给解析器处理。
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import List, Optional

__all__ = [
    "CapabilitySpec",
    "CapabilityRequirement",
    "DependencySpec",
    "PluginSpec",
]


@dataclass
class CapabilitySpec:
    """插件对外提供的能力。"""

    id: str
    version: str = "1.0.0"

    def to_dict(self) -> dict:
        return {"id": self.id, "version": self.version}


@dataclass
class CapabilityRequirement:
    """插件对能力的需求。optional=True 时缺少提供者只告警不跳过。"""

    id: str
    version: str = "*"
    optional: bool = False

    def to_dict(self) -> dict:
        return {"id": self.id, "version": self.version, "optional": self.optional}


@dataclass
class DependencySpec:
    """对另一个插件的依赖声明。

    optional=True 时依赖缺失不会导致跳过，仅产生一条 issue。
    """

    name: str
    version: str = "*"
    optional: bool = False

    def to_dict(self) -> dict:
        return {
            "name": self.name,
            "version": self.version,
            "optional": self.optional,
        }


@dataclass
class PluginSpec:
    """解析器的输入单元。"""

    name: str
    version: str = "0.0.0"
    requires_api: int = 0
    priority: int = 0
    enabled: bool = True
    ast_version: int = 1
    dependencies: List[DependencySpec] = field(default_factory=list)
    provides: List[CapabilitySpec] = field(default_factory=list)
    requires: List[CapabilityRequirement] = field(default_factory=list)
    conflicts: List[DependencySpec] = field(default_factory=list)
    source: str = ""
    external: bool = False

    def to_dict(self) -> dict:
        return {
            "name": self.name,
            "version": self.version,
            "requiresApi": self.requires_api,
            "priority": self.priority,
            "enabled": self.enabled,
            "astVersion": self.ast_version,
            "dependencies": [d.to_dict() for d in self.dependencies],
            "provides": [c.to_dict() for c in self.provides],
            "requires": [c.to_dict() for c in self.requires],
            "conflicts": [c.to_dict() for c in self.conflicts],
            "source": self.source,
            "external": self.external,
        }
