"""插件依赖解析器。

流程
  0. 重名检测          同名插件保留首个，其余跳过
  1. 前置过滤          禁用 / 宿主 API 版本过低 / 清单 AST 版本不受支持
  2. 依赖校验与级联    必需依赖缺失或被跳过 -> 依赖方同样跳过
  3. 冲突检测          互斥声明中优先级低者跳过
  4. 能力协商          provides/requires 按 id + 版本范围匹配提供者
  5. 循环检测          依赖成环 -> 环上插件全部跳过，并重新做依赖级联
  6. 拓扑排序          Kahn 算法 + priority 降序 / name 升序，结果确定

输出 Resolution 描述“激活顺序 + 被跳过的插件 + 问题清单”，
宿主启动、CLI 的 plan 子命令、安装预检共用同一套语义。
"""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Dict, List, Optional, Sequence

from .model import PluginSpec
from .semver import Version, VersionError, VersionRange

__all__ = ["SkipReason", "ResolutionIssue", "Resolution", "resolve"]


class SkipReason:
    DISABLED = "DISABLED"
    API_VERSION = "API_VERSION"
    AST_VERSION = "AST_VERSION"
    MISSING_DEPENDENCY = "MISSING_DEPENDENCY"
    DEPENDENCY_SKIPPED = "DEPENDENCY_SKIPPED"
    MISSING_CAPABILITY = "MISSING_CAPABILITY"
    CONFLICT = "CONFLICT"
    CYCLE = "CYCLE"
    DUPLICATE_NAME = "DUPLICATE_NAME"


@dataclass
class ResolutionIssue:
    """一条可读的问题记录。level: error | warning | info"""

    code: str
    message: str
    plugin: str = ""
    level: str = "error"
    detail: dict = field(default_factory=dict)

    def to_dict(self) -> dict:
        return {
            "code": self.code,
            "level": self.level,
            "plugin": self.plugin,
            "message": self.message,
            "detail": dict(self.detail),
        }


@dataclass
class Resolution:
    order: List[str] = field(default_factory=list)
    skipped: Dict[str, str] = field(default_factory=dict)
    skip_detail: Dict[str, str] = field(default_factory=dict)
    issues: List[ResolutionIssue] = field(default_factory=list)
    providers: Dict[str, str] = field(default_factory=dict)
    bindings: Dict[str, Dict[str, str]] = field(default_factory=dict)
    capability_edges: Dict[str, List[str]] = field(default_factory=dict)

    @property
    def ok(self) -> bool:
        return not any(issue.level == "error" for issue in self.issues)

    def to_dict(self) -> dict:
        return {
            "order": list(self.order),
            "skipped": dict(self.skipped),
            "skipDetail": dict(self.skip_detail),
            "issues": [i.to_dict() for i in self.issues],
            "providers": dict(self.providers),
            "bindings": {k: dict(v) for k, v in self.bindings.items()},
            "capabilityEdges": {
                k: list(v) for k, v in self.capability_edges.items()
            },
        }


def _version_matches(version_text: str, range_text: str) -> bool:
    try:
        return VersionRange.parse(range_text).matches(version_text)
    except VersionError:
        return False


def _sort_key(version_text: str):
    parsed = Version.parse(version_text)
    return (parsed.major, parsed.minor, parsed.patch, parsed.prerelease)


def resolve(
    specs: Sequence[PluginSpec],
    *,
    host_api_version: int = 1,
    supported_ast_versions: Sequence[int] = (1, 2),
) -> Resolution:
    res = Resolution()
    by_name: Dict[str, PluginSpec] = {}

    # 0. 重名检测
    for spec in specs:
        if spec.name in by_name:
            res.skipped[spec.name] = SkipReason.DUPLICATE_NAME
            res.skip_detail[spec.name] = "同名插件重复安装，保留首个定义"
            res.issues.append(
                ResolutionIssue(
                    code="DUPLICATE_NAME",
                    plugin=spec.name,
                    message="插件名重复，已跳过重复项",
                )
            )
            continue
        by_name[spec.name] = spec

    # 1. 前置过滤
    candidates: Dict[str, PluginSpec] = {}
    for name in sorted(by_name):
        spec = by_name[name]
        if not spec.enabled:
            res.skipped[name] = SkipReason.DISABLED
            res.skip_detail[name] = "已在配置中禁用"
            continue
        if spec.requires_api > host_api_version:
            res.skipped[name] = SkipReason.API_VERSION
            res.skip_detail[name] = "要求宿主 API >= %d，当前 %d" % (
                spec.requires_api,
                host_api_version,
            )
            res.issues.append(
                ResolutionIssue(
                    code="API_VERSION",
                    plugin=name,
                    message="要求宿主 API 版本 %d，高于当前 %d"
                    % (spec.requires_api, host_api_version),
                )
            )
            continue
        if spec.ast_version not in supported_ast_versions:
            res.skipped[name] = SkipReason.AST_VERSION
            res.skip_detail[name] = "清单 AST 版本 %d 不受支持" % spec.ast_version
            res.issues.append(
                ResolutionIssue(
                    code="AST_VERSION",
                    plugin=name,
                    message="清单 AST 版本 %d 不受支持，支持 %s"
                    % (spec.ast_version, list(supported_ast_versions)),
                )
            )
            continue
        candidates[name] = spec

    def resolve_dep(spec: PluginSpec, dep) -> Optional[str]:
        target = candidates.get(dep.name)
        if target is None:
            return None
        if not _version_matches(target.version, dep.version):
            return None
        return dep.name

    # 2. 依赖校验 + 级联
    _validate_dependencies(candidates, res, resolve_dep)

    # 3. 冲突检测
    _detect_conflicts(candidates, res)

    # 4. 能力协商
    _resolve_capabilities(candidates, res, resolve_dep)

    # 5. 循环检测（移除环后重新做依赖级联）
    cycle = _find_cycle(candidates, resolve_dep, res.capability_edges)
    if cycle:
        for node in cycle:
            if node in candidates:
                res.skipped[node] = SkipReason.CYCLE
                res.skip_detail[node] = "依赖成环"
                candidates.pop(node, None)
        res.issues.append(
            ResolutionIssue(
                code="CYCLE",
                message="检测到依赖环: " + " -> ".join(list(cycle) + [cycle[0]]),
                detail={"cycle": list(cycle)},
            )
        )
        _validate_dependencies(candidates, res, resolve_dep)

    # 6. 拓扑排序
    res.order = _topo_sort(candidates, resolve_dep, res.capability_edges)

    for name in list(candidates):
        if name not in res.order:
            res.skipped.setdefault(name, SkipReason.DISABLED)
            res.skip_detail.setdefault(name, "未进入激活顺序")
    return res


def _validate_dependencies(candidates, res, resolve_dep) -> None:
    """校验必需依赖并把受牵连的插件一并跳过（可重复调用）。"""
    missing: Dict[str, str] = {}
    for name in sorted(candidates):
        spec = candidates[name]
        for dep in spec.dependencies:
            if dep.optional:
                continue
            if resolve_dep(spec, dep) is None:
                missing[name] = dep.name
                res.issues.append(
                    ResolutionIssue(
                        code="MISSING_DEPENDENCY",
                        plugin=name,
                        message="缺少必需依赖 %s%s"
                        % (dep.name, "" if dep.version == "*" else " (" + dep.version + ")"),
                        detail={"dependency": dep.name, "range": dep.version},
                    )
                )
                break

    changed = True
    while changed:
        changed = False
        for name in sorted(candidates):
            if name in missing or name in res.skipped:
                continue
            spec = candidates[name]
            for dep in spec.dependencies:
                if dep.optional:
                    continue
                if dep.name in res.skipped or dep.name in missing:
                    missing[name] = dep.name
                    res.issues.append(
                        ResolutionIssue(
                            code="DEPENDENCY_SKIPPED",
                            plugin=name,
                            message="依赖 %s 不可用，插件被跳过" % dep.name,
                            detail={"dependency": dep.name},
                        )
                    )
                    changed = True
                    break

    for name, dep_name in missing.items():
        if name in res.skipped:
            continue
        res.skipped[name] = SkipReason.MISSING_DEPENDENCY
        res.skip_detail[name] = "缺少依赖 %s" % dep_name
        candidates.pop(name, None)


def _declares_conflict(who: PluginSpec, other: PluginSpec) -> bool:
    for conflict in who.conflicts:
        if conflict.name != other.name:
            continue
        if conflict.version in ("*", "", None):
            return True
        if _version_matches(other.version, conflict.version):
            return True
    return False


def _detect_conflicts(candidates, res) -> None:
    names = sorted(candidates)
    for index, left_name in enumerate(names):
        for right_name in names[index + 1:]:
            left = candidates.get(left_name)
            right = candidates.get(right_name)
            if left is None or right is None:
                continue
            if not _declares_conflict(left, right) and not _declares_conflict(right, left):
                continue
            # 优先级低者跳过；优先级相同则名字较大者跳过（保留字典序小者）
            if left.priority > right.priority:
                loser, winner = right, left
            elif right.priority > left.priority:
                loser, winner = left, right
            else:
                loser, winner = (right, left) if left_name < right_name else (left, right)
            if loser.name in res.skipped:
                continue
            res.skipped[loser.name] = SkipReason.CONFLICT
            res.skip_detail[loser.name] = "与 %s 冲突" % winner.name
            res.issues.append(
                ResolutionIssue(
                    code="CONFLICT",
                    plugin=loser.name,
                    message="与 %s 存在互斥声明，已跳过优先级较低者" % winner.name,
                    detail={"other": winner.name},
                )
            )
            candidates.pop(loser.name, None)


def _resolve_capabilities(candidates, res, resolve_dep) -> None:
    for name in sorted(candidates):
        spec = candidates[name]
        bindings: Dict[str, str] = {}
        for dep in spec.dependencies:
            target = resolve_dep(spec, dep)
            if target:
                bindings[dep.name] = target
        res.bindings[name] = bindings

    capability_index: Dict[str, List[Tuple[str, str]]] = {}
    for name in sorted(candidates):
        for cap in candidates[name].provides:
            capability_index.setdefault(cap.id, []).append((name, cap.version))

    for name in sorted(list(candidates)):
        spec = candidates.get(name)
        if spec is None:
            continue
        for requirement in spec.requires:
            providers = capability_index.get(requirement.id, [])
            matched = [
                (provider, cver)
                for provider, cver in providers
                if _version_matches(cver, requirement.version)
            ]
            if not matched:
                if requirement.optional:
                    res.issues.append(
                        ResolutionIssue(
                            code="OPTIONAL_CAPABILITY_MISSING",
                            level="warning",
                            plugin=name,
                            message="可选能力 %s 暂无提供者" % requirement.id,
                        )
                    )
                    continue
                res.skipped[name] = SkipReason.MISSING_CAPABILITY
                res.skip_detail[name] = "缺少能力 %s" % requirement.id
                res.issues.append(
                    ResolutionIssue(
                        code="MISSING_CAPABILITY",
                        plugin=name,
                        message="缺少能力 %s%s"
                        % (
                            requirement.id,
                            "" if requirement.version == "*" else " (" + requirement.version + ")",
                        ),
                        detail={"capability": requirement.id, "range": requirement.version},
                    )
                )
                candidates.pop(name, None)
                break
            matched.sort(key=lambda item: (_sort_key(item[1]), item[0]), reverse=False)
            matched.sort(key=lambda item: _sort_key(item[1]), reverse=True)
            provider = matched[0][0]
            if requirement.id not in res.providers:
                res.providers[requirement.id] = provider
            # 能力需求同样构成顺序约束：提供者必须先于消费者激活
            edges = res.capability_edges.setdefault(name, [])
            if provider not in edges:
                edges.append(provider)
            if len(matched) > 1:
                res.issues.append(
                    ResolutionIssue(
                        code="CAPABILITY_AMBIGUOUS",
                        level="info",
                        plugin=name,
                        message="能力 %s 有多个提供者，已选 %s"
                        % (requirement.id, provider),
                        detail={
                            "capability": requirement.id,
                            "candidates": [m[0] for m in matched],
                        },
                    )
                )


def _prerequisites(node: str, spec, candidates, resolve_dep, capability_edges):
    """返回 node 的前置依赖名（插件依赖 + 能力提供者）。"""
    out = []
    for dep in spec.dependencies:
        if dep.optional:
            continue
        target = resolve_dep(spec, dep)
        if target and target in candidates and target != node:
            out.append(target)
    for provider in capability_edges.get(node, []):
        if provider in candidates and provider != node:
            out.append(provider)
    return out


def _find_cycle(candidates, resolve_dep, capability_edges) -> List[str]:
    state: Dict[str, int] = {}
    stack: List[str] = []

    def visit(node: str) -> List[str]:
        state[node] = 1
        stack.append(node)
        spec = candidates[node]
        for target in _prerequisites(node, spec, candidates, resolve_dep, capability_edges):
            if state.get(target, 0) == 1:
                return stack[stack.index(target):]
            if state.get(target, 0) == 0:
                found = visit(target)
                if found:
                    return found
        stack.pop()
        state[node] = 2
        return []

    for name in sorted(candidates):
        if state.get(name, 0) == 0:
            found = visit(name)
            if found:
                return found
    return []


def _topo_sort(candidates, resolve_dep, capability_edges) -> List[str]:
    import heapq

    indegree = {name: 0 for name in candidates}
    dependents: Dict[str, List[str]] = {name: [] for name in candidates}
    for name in sorted(candidates):
        spec = candidates[name]
        for target in _prerequisites(name, spec, candidates, resolve_dep, capability_edges):
            dependents[target].append(name)
            indegree[name] += 1

    def key(name: str):
        return (-candidates[name].priority, name)

    heap = [(key(n), n) for n in candidates if indegree[n] == 0]
    heapq.heapify(heap)
    order: List[str] = []
    while heap:
        _, name = heapq.heappop(heap)
        order.append(name)
        for child in dependents[name]:
            indegree[child] -= 1
            if indegree[child] == 0:
                heapq.heappush(heap, (key(child), child))
    return order
