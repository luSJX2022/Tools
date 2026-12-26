"""纯 Python Ed25519 签名与验签（RFC 8032），无第三方依赖。

用于插件仓库的发布者签名与宿主侧信任链验证。
私钥只应存在于发布侧，宿主只保存公钥。
"""

from __future__ import annotations

import hashlib
from typing import Tuple

__all__ = ["verify", "sign", "public_key_from_seed", "SigningError"]

P = 2 ** 255 - 19
Q = 2 ** 252 + 27742317777372353535851937790883648493


class SigningError(Exception):
    """签名或密钥相关错误。"""


def _sha512(data: bytes) -> bytes:
    return hashlib.sha512(data).digest()


def _inv(x: int) -> int:
    return pow(x, P - 2, P)


D = (-121665 * _inv(121666)) % P
I = pow(2, (P - 1) // 4, P)


def _x_recover(y: int) -> int:
    xx = (y * y - 1) * _inv(D * y * y + 1)
    x = pow(xx, (P + 3) // 8, P)
    if (x * x - xx) % P != 0:
        x = (x * I) % P
    if x % 2 != 0:
        x = P - x
    return x


_BY = 4 * _inv(5) % P
_BX = _x_recover(_BY)
# 扩展坐标 (X, Y, Z, T)，x = X/Z, y = Y/Z, xy = T/Z
_B = (_BX % P, _BY % P, 1, (_BX * _BY) % P)


def _point_add(p, q):
    a = (p[1] - p[0]) * (q[1] - q[0]) % P
    b = (p[1] + p[0]) * (q[1] + q[0]) % P
    c = 2 * p[3] * q[3] * D % P
    d = 2 * p[2] * q[2] % P
    e, f, g, h = b - a, d - c, d + c, b + a
    return (e * f % P, g * h % P, f * g % P, e * h % P)


def _point_mul(scalar: int, point):
    result = (0, 1, 1, 0)
    while scalar > 0:
        if scalar & 1:
            result = _point_add(result, point)
        point = _point_add(point, point)
        scalar >>= 1
    return result


def _point_compress(point) -> bytes:
    z_inv = _inv(point[2])
    x = point[0] * z_inv % P
    y = point[1] * z_inv % P
    return int.to_bytes(y | ((x & 1) << 255), 32, "little")


def _point_decompress(data: bytes):
    if len(data) != 32:
        raise SigningError("公钥或签名点长度必须是 32 字节")
    value = int.from_bytes(data, "little")
    sign = value >> 255
    y = value & ((1 << 255) - 1)
    if y >= P:
        raise SigningError("编码点非法")
    x = _x_recover(y)
    if x & 1 != sign:
        x = P - x
    point = (x, y, 1, x * y % P)
    if not _is_on_curve(point):
        raise SigningError("编码点不在曲线上")
    return point


def _is_on_curve(point) -> bool:
    x, y, z, t = point
    return (
        (-x * x + y * y - z * z - D * t * t) % P == 0
        and (x * y - z * t) % P == 0
    )


def public_key_from_seed(seed: bytes) -> bytes:
    """从 32 字节种子派生公钥（发布侧使用）。"""
    if len(seed) != 32:
        raise SigningError("种子必须是 32 字节")
    h = _sha512(seed)
    a = int.from_bytes(h[:32], "little")
    a &= (1 << 254) - 8
    a |= 1 << 254
    return _point_compress(_point_mul(a, _B))


def sign(message: bytes, seed: bytes, public_key: bytes = None) -> bytes:
    """对消息签名（发布侧使用）。"""
    if len(seed) != 32:
        raise SigningError("种子必须是 32 字节")
    h = _sha512(seed)
    a = int.from_bytes(h[:32], "little")
    a &= (1 << 254) - 8
    a |= 1 << 254
    if public_key is None:
        public_key = _point_compress(_point_mul(a, _B))
    r = int.from_bytes(_sha512(h[32:] + message), "little") % Q
    big_r = _point_compress(_point_mul(r, _B))
    k = int.from_bytes(_sha512(big_r + public_key + message), "little") % Q
    s = (r + k * a) % Q
    return big_r + int.to_bytes(s, 32, "little")


def verify(public_key: bytes, signature: bytes, message: bytes) -> bool:
    """验签。任何格式错误都返回 False，不抛异常。"""
    try:
        if len(public_key) != 32 or len(signature) != 64:
            return False
        point_a = _point_decompress(public_key)
        point_r = _point_decompress(signature[:32])
    except Exception:
        return False
    s_value = int.from_bytes(signature[32:], "little")
    if s_value >= Q:
        return False
    try:
        k = int.from_bytes(
            _sha512(signature[:32] + public_key + message), "little"
        ) % Q
        lhs = _point_mul(s_value, _B)
        rhs = _point_add(point_r, _point_mul(k, point_a))
        return _point_compress(lhs) == _point_compress(rhs)
    except Exception:
        return False
