package com.qzkt.kotion.v2

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Ed25519 签名与验签（RFC 8032），纯 Kotlin 实现。
 *
 * 为什么不直接用 BouncyCastle：插件市场要在 :core（纯 Kotlin 模块，不依赖 Android）
 * 里验证仓库签名，纯实现没有依赖版本与 R8 规则上的坑，
 * 也让「Python 发布侧 ↔ Kotlin 宿主侧」能用同一套 RFC 测试向量互相对照。
 *
 * 曲线参数与 Python 侧 kotion.ed25519 完全一致（同样是 RFC 8032 的 edwards25519）。
 */
object Ed25519 {

    private val P: BigInteger = BigInteger.TWO.pow(255).subtract(BigInteger.valueOf(19))
    private val Q: BigInteger = BigInteger.TWO.pow(252)
        .add(BigInteger("27742317777372353535851937790883648493"))

    private val ZERO = BigInteger.ZERO
    private val ONE = BigInteger.ONE
    private val TWO = BigInteger.TWO
    private val THREE = BigInteger.valueOf(3)
    private val EIGHT = BigInteger.valueOf(8)

    /** 曲线常数 d = -121665 / 121666。 */
    private val D: BigInteger = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P))
        .mod(P)

    /** sqrt(-1)。 */
    private val I: BigInteger = TWO.modPow(P.subtract(ONE).divide(BigInteger.valueOf(4)), P)

    /** 基点 B：y = 4/5，x 取 [xRecover] 出来的那个偶数解。 */
    private val B: Point = run {
        val by = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
        val bx = xRecover(by)
        Point(bx, by, ONE, bx.multiply(by).mod(P))
    }

    /** 扩展坐标 (X, Y, Z, T)：x = X/Z，y = Y/Z。 */
    private class Point(
        val x: BigInteger,
        val y: BigInteger,
        val z: BigInteger,
        val t: BigInteger,
    )

    /**
     * 验签。参数格式不对或签名不匹配一律返回 false，不抛异常。
     *
     * @param publicKey 32 字节公钥
     * @param signature 64 字节签名（R || S）
     * @param message 被签名的消息字节
     */
    fun verify(publicKey: ByteArray, signature: ByteArray, message: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        return try {
            val pointA = pointDecompress(publicKey)
            val pointR = pointDecompress(signature.copyOfRange(0, 32))
            val s = fromLittleEndian(signature.copyOfRange(32, 64))
            if (s >= Q) return false
            val k = fromLittleEndian(
                sha512(signature.copyOfRange(0, 32) + publicKey + message),
            ).mod(Q)
            val lhs = pointMul(s, B)
            val rhs = pointAdd(pointR, pointMul(k, pointA))
            pointCompress(lhs).contentEquals(pointCompress(rhs))
        } catch (e: Throwable) {
            false
        }
    }

    /**
     * 用 32 字节种子签名（发布侧用；宿主侧一般不需要，测试里用来造向量）。
     *
     * @param seed 32 字节私钥种子
     * @param message 被签名的消息字节
     * @return 64 字节签名
     */
    fun sign(seed: ByteArray, message: ByteArray): ByteArray {
        require(seed.size == 32) { "种子必须是 32 字节" }
        val hash = sha512(seed)
        val a = clamp(fromLittleEndian(hash.copyOfRange(0, 32)))
        val publicKey = pointCompress(pointMul(a, B))
        val r = fromLittleEndian(sha512(hash.copyOfRange(32, 64) + message)).mod(Q)
        val bigR = pointCompress(pointMul(r, B))
        val k = fromLittleEndian(sha512(bigR + publicKey + message)).mod(Q)
        val s = r.add(k.multiply(a)).mod(Q)
        return bigR + toLittleEndian(s)
    }

    /** 由 32 字节种子派生公钥（发布侧用）。 */
    fun publicKeyFromSeed(seed: ByteArray): ByteArray {
        require(seed.size == 32) { "种子必须是 32 字节" }
        val hash = sha512(seed)
        val a = clamp(fromLittleEndian(hash.copyOfRange(0, 32)))
        return pointCompress(pointMul(a, B))
    }

    // ── 曲线运算 ────────────────────────────────────────────

    private fun pointAdd(p: Point, q: Point): Point {
        val a = p.y.subtract(p.x).multiply(q.y.subtract(q.x)).mod(P)
        val b = p.y.add(p.x).multiply(q.y.add(q.x)).mod(P)
        val c = p.t.multiply(q.t).multiply(D).multiply(TWO).mod(P)
        val d = p.z.multiply(q.z).multiply(TWO).mod(P)
        val e = b.subtract(a)
        val f = d.subtract(c)
        val g = d.add(c)
        val h = b.add(a)
        return Point(
            e.multiply(f).mod(P),
            g.multiply(h).mod(P),
            f.multiply(g).mod(P),
            e.multiply(h).mod(P),
        )
    }

    private fun pointMul(scalar: BigInteger, point: Point): Point {
        // 单位元是 (0, 1, 1, 0)：x=0、y=1、z=1、t=0
        var result = Point(ZERO, ONE, ONE, ZERO)
        var addend = point
        var remaining = scalar
        while (remaining.signum() > 0) {
            if (remaining.testBit(0)) result = pointAdd(result, addend)
            addend = pointAdd(addend, addend)
            remaining = remaining.shiftRight(1)
        }
        return result
    }

    /**
     * 由 y 求 x。
     *
     * 返回的那个解一定是偶数（与 Python 侧 _x_recover 一致），
     * 解压时再按签名最高位决定要不要取相反数。
     */
    private fun xRecover(y: BigInteger): BigInteger {
        val y2 = y.multiply(y).mod(P)
        val denominator = D.multiply(y2).add(ONE).mod(P)
        val xx = y2.subtract(ONE).multiply(denominator.modInverse(P)).mod(P)
        var x = xx.modPow(P.add(THREE).divide(EIGHT), P)
        if (x.multiply(x).mod(P).subtract(xx).mod(P) != ZERO) {
            x = x.multiply(I).mod(P)
        }
        if (x.testBit(0)) x = P.subtract(x)
        return x
    }

    private fun pointCompress(point: Point): ByteArray {
        val zInv = point.z.modInverse(P)
        val x = point.x.multiply(zInv).mod(P)
        val y = point.y.multiply(zInv).mod(P)
        val out = toLittleEndian(y)
        if (x.testBit(0)) {
            out[31] = (out[31].toInt() or 0x80).toByte()
        }
        return out
    }

    private fun pointDecompress(data: ByteArray): Point {
        if (data.size != 32) throw IllegalArgumentException("编码点长度必须是 32 字节")
        val value = fromLittleEndian(data)
        val sign = value.testBit(255)
        val y = value.and(ONE.shiftLeft(255).subtract(ONE))
        if (y >= P) throw IllegalArgumentException("编码点非法")
        var x = xRecover(y)
        if (x.testBit(0) != sign) x = P.subtract(x)
        val point = Point(x, y, ONE, x.multiply(y).mod(P))
        if (!isOnCurve(point)) throw IllegalArgumentException("编码点不在曲线上")
        return point
    }

    private fun isOnCurve(point: Point): Boolean {
        val x = point.x
        val y = point.y
        val z = point.z
        val t = point.t
        val lhs = x.multiply(x).negate()
            .add(y.multiply(y))
            .subtract(z.multiply(z))
            .subtract(D.multiply(t).multiply(t))
        val rhs = x.multiply(y).subtract(z.multiply(t))
        return lhs.mod(P) == ZERO && rhs.mod(P) == ZERO
    }

    private fun clamp(value: BigInteger): BigInteger =
        value.and(ONE.shiftLeft(254).subtract(BigInteger.valueOf(8)))
            .or(ONE.shiftLeft(254))

    // ── 字节工具 ────────────────────────────────────────────

    private fun sha512(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data)

    private fun toLittleEndian(value: BigInteger): ByteArray {
        val out = ByteArray(32)
        var v = value
        for (i in 0 until 32) {
            out[i] = v.and(BigInteger.valueOf(0xFF)).toByte()
            v = v.shiftRight(8)
        }
        return out
    }

    private fun fromLittleEndian(data: ByteArray): BigInteger {
        var result = ZERO
        for (i in data.indices.reversed()) {
            result = result.shiftLeft(8).or(BigInteger.valueOf((data[i].toInt() and 0xFF).toLong()))
        }
        return result
    }
}
