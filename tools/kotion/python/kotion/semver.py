"""SemVer 2.0.0 版本解析与版本范围（constraint）匹配。

支持的范围语法：
  =1.2.3      精确
  >1.2.3 >=1.2.3 <=1.2.3 <1.2.3
  ^1.2.3      兼容插入符：>=1.2.3 <2.0.0（0.x 走 0.(minor+1).0）
  ~1.2.3      近似：>=1.2.3 <1.3.0
  1.2.x / 1.x  通配
  *           任意
  >=1.0.0 <2.0.0   空格或逗号分隔表示 AND
  ^1.0.0 || ^2.0.0 管道符表示 OR

预发布版本遵循 SemVer 规则：只有当范围比较器中带有相同主版本号的预发布版本时，
预发布版本才可能满足该范围。
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from functools import total_ordering
from typing import List, Optional, Sequence, Tuple

__all__ = ["Version", "VersionRange", "VersionError"]


class VersionError(ValueError):
    """版本或版本范围无法解析。"""


_VERSION_RE = re.compile(
    r"^v?(\d+)(?:\.(\d+))?(?:\.(\d+))?"
    r"(?:-([0-9A-Za-z.-]+))?"
    r"(?:\+([0-9A-Za-z.-]+))?$"
)

_PRERELEASE_ID_RE = re.compile(r"^[0-9A-Za-z-]+$")


def _parse_prerelease(text: Optional[str]) -> Tuple[object, ...]:
    if not text:
        return ()
    parts = []
    for chunk in text.split("."):
        if chunk == "":
            raise VersionError("预发布标识符为空: " + text)
        if not _PRERELEASE_ID_RE.match(chunk):
            raise VersionError("非法的预发布标识符: " + chunk)
        if chunk.isdigit():
            parts.append(int(chunk))
        else:
            parts.append(chunk)
    return tuple(parts)


@total_ordering
@dataclass(frozen=True)
class Version:
    """语义化版本。build 元数据不参与优先级比较。"""

    major: int
    minor: int = 0
    patch: int = 0
    prerelease: Tuple[object, ...] = ()
    build: str = ""

    @classmethod
    def parse(cls, text: str) -> "Version":
        if not isinstance(text, str):
            raise VersionError("版本必须是字符串")
        raw = text.strip()
        if raw == "":
            raise VersionError("版本为空")
        match = _VERSION_RE.match(raw)
        if not match:
            raise VersionError("无法解析版本: " + text)
        major, minor, patch, pre, build = match.groups()
        return cls(
            major=int(major),
            minor=int(minor or 0),
            patch=int(patch or 0),
            prerelease=_parse_prerelease(pre),
            build=build or "",
        )

    @property
    def core(self) -> Tuple[int, int, int]:
        return (self.major, self.minor, self.patch)

    @property
    def is_prerelease(self) -> bool:
        return bool(self.prerelease)

    def __str__(self) -> str:
        out = "%d.%d.%d" % self.core
        if self.prerelease:
            out += "-" + ".".join(str(p) for p in self.prerelease)
        if self.build:
            out += "+" + self.build
        return out

    def _prerelease_key(self):
        # 预发布标识符：无预发布 > 有预发布；数字标识符小于字母标识符。
        return tuple(
            (0, p, "") if isinstance(p, int) else (1, 0, p) for p in self.prerelease
        )

    def __eq__(self, other) -> bool:
        if not isinstance(other, Version):
            return NotImplemented
        return self.core == other.core and self.prerelease == other.prerelease

    def __lt__(self, other) -> bool:
        if not isinstance(other, Version):
            return NotImplemented
        if self.core != other.core:
            return self.core < other.core
        if not self.prerelease and not other.prerelease:
            return False
        if not self.prerelease:
            return False
        if not other.prerelease:
            return True
        for left, right in zip(self.prerelease, other.prerelease):
            if left == right:
                continue
            if isinstance(left, int) and isinstance(right, int):
                return left < right
            if isinstance(left, int):
                return True
            if isinstance(right, int):
                return False
            return str(left) < str(right)
        return len(self.prerelease) < len(other.prerelease)


@dataclass(frozen=True)
class _Clause:
    op: str
    version: Version

    def matches(self, version: Version) -> bool:
        if self.op == ">=":
            return version >= self.version
        if self.op == ">":
            return version > self.version
        if self.op == "<=":
            return version <= self.version
        if self.op == "<":
            return version < self.version
        return version == self.version


@dataclass(frozen=True)
class VersionRange:
    """版本范围：OR 组的列表，每个 OR 组内是 AND 子句列表。"""

    groups: Tuple[Tuple[_Clause, ...], ...]
    text: str = ""

    @classmethod
    def parse(cls, text: Optional[str]) -> "VersionRange":
        if text is None:
            text = "*"
        raw = text.strip()
        if raw == "" or raw == "*" or raw.lower() == "x":
            return cls(groups=((),), text="*")
        groups = []
        for part in raw.split("||"):
            groups.append(tuple(cls._parse_group(part.strip())))
        return cls(groups=tuple(groups), text=raw)

    @staticmethod
    def _parse_group(text: str) -> List[_Clause]:
        if text == "":
            return []
        tokens = [t for t in re.split(r"[\s,]+", text) if t]
        clauses: List[_Clause] = []
        index = 0
        while index < len(tokens):
            token = tokens[index]
            if token == "-" and clauses and index + 1 < len(tokens):
                # 连字符范围：1.2.3 - 2.0.0，前一个子句视为下界
                upper = Version.parse(tokens[index + 1])
                last = clauses[-1]
                clauses[-1] = _Clause(">=", last.version)
                clauses.append(_Clause("<=", upper))
                index += 2
                continue
            clauses.extend(VersionRange._parse_token(token))
            index += 1
        return clauses

    @staticmethod
    def _parse_token(token: str) -> List[_Clause]:
        match = re.match(r"^(\^|~|>=|<=|>|<|=)?(.*)$", token)
        if not match:
            raise VersionError("无法解析版本约束: " + token)
        op, rest = match.group(1) or "", match.group(2).strip()
        if rest in ("*", "x", "X", ""):
            return []
        if op == "":
            wildcard = VersionRange._wildcard_clauses(rest)
            if wildcard is not None:
                return wildcard
        if op == "^":
            return VersionRange._caret(rest)
        if op == "~":
            return VersionRange._tilde(rest)
        if op == "":
            if "." in rest and _is_wildcard(rest):
                return []
            return [_Clause("=", Version.parse(rest))]
        return [_Clause(op, Version.parse(rest))]

    @staticmethod
    def _wildcard_clauses(rest: str):
        """展开 1.2.x / 1.x / x 这类通配范围；非通配返回 None。"""
        parts = rest.split(".")
        for index, part in enumerate(parts):
            if part not in ("x", "X", "*"):
                continue
            prefix = parts[:index]
            if not prefix:
                return []
            numbers = [int(p) for p in prefix]
            while len(numbers) < 3:
                numbers.append(0)
            lower = Version(numbers[0], numbers[1], numbers[2])
            if len(prefix) == 1:
                upper = Version(numbers[0] + 1, 0, 0)
            else:
                upper = Version(numbers[0], numbers[1] + 1, 0)
            return [_Clause(">=", lower), _Clause("<", upper)]
        return None

    @staticmethod
    def _caret(rest: str) -> List[_Clause]:
        base = Version.parse(rest)
        if base.major > 0:
            upper = Version(base.major + 1, 0, 0)
        elif base.minor > 0:
            upper = Version(0, base.minor + 1, 0)
        else:
            upper = Version(0, 0, base.patch + 1)
        return [_Clause(">=", base), _Clause("<", upper)]

    @staticmethod
    def _tilde(rest: str) -> List[_Clause]:
        base = Version.parse(rest)
        upper = Version(base.major, base.minor + 1, 0)
        return [_Clause(">=", base), _Clause("<", upper)]

    def satisfies(self, version: Version) -> bool:
        for group in self.groups:
            if not group:
                return True
            if all(clause.matches(version) for clause in group):
                if version.is_prerelease:
                    allowed = any(
                        clause.version.is_prerelease
                        and clause.version.core == version.core
                        for clause in group
                    )
                    if not allowed:
                        continue
                return True
        return False

    def matches(self, version) -> bool:
        if isinstance(version, str):
            version = Version.parse(version)
        return self.satisfies(version)

    def __str__(self) -> str:
        return self.text or "*"


def _is_wildcard(text: str) -> bool:
    for part in text.split("."):
        if part in ("x", "X", "*"):
            return True
    return False
