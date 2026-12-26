"""Kotion 插件体系 v2 —— 可移植核心实现（纯标准库，无第三方依赖）。

模块划分：
  semver    SemVer 2.0.0 解析与版本范围匹配
  model     插件声明模型（PluginSpec / 依赖 / 能力）
  resolver  依赖解析器（版本约束 + 能力协商 + 冲突 + 循环 + 拓扑序）
  manifest  插件清单 AST（版本化语法 + 迁移链 + 校验）
  repo      插件仓库索引规范（校验 / 选版 / 签名载荷）
  ed25519   纯 Python Ed25519 验签（RFC 8032）
  store     插件仓库落盘布局与原子安装
  cli       命令行入口（validate / plan / install / repo / search ...）
"""

__version__ = "2.0.0"

from .semver import Version, VersionRange, VersionError
from .model import (
    CapabilitySpec,
    CapabilityRequirement,
    DependencySpec,
    PluginSpec,
)
from .resolver import (
    Resolution,
    ResolutionIssue,
    SkipReason,
    resolve,
)

__all__ = [
    "Version",
    "VersionRange",
    "VersionError",
    "CapabilitySpec",
    "CapabilityRequirement",
    "DependencySpec",
    "PluginSpec",
    "Resolution",
    "ResolutionIssue",
    "SkipReason",
    "resolve",
]
