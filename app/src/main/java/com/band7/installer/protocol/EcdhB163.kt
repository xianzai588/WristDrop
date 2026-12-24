package com.band7.installer.protocol

import java.math.BigInteger

/**
 * Pure Kotlin implementation of ECDH over NIST B-163 (sect163r2),
 * matching the wire format used by Xiaomi Smart Band 7 / Huami 2021 auth:
 * - Private key: 24 bytes little-endian (clamped to bits 0..161)
 * - Public key:  48 bytes = X (24 bytes LE) || Y (24 bytes LE)
 * - Shared key:  48 bytes = X (24 bytes LE) || Y (24 bytes LE)
 *
 * Curve equation over GF(2^163): y^2 + x*y = x^3 + x^2 + b
 * Irreducible polynomial: f(z) = z^163 + z^7 + z^6 + z^3 + 1
 */
object EcdhB163 {
    const val CURVE_DEGREE = 163
    const val PRIVATE_KEY_SIZE = 24
    const val PUBLIC_KEY_SIZE = 48

    private val POLY = BigInteger("0800000000000000000000000000000000000000c9", 16)
    private val COEFF_B = BigInteger("020a601907b8c953ca1481eb10512f78744a3205fd", 16)
    private val BASE_X = BigInteger("03f0eba16286a2d57ea0991168d4994637e8343e36", 16)
    private val BASE_Y = BigInteger("00d51fbc6c71a0094fa2cdd545b11c5c0c797324f1", 16)
    private val BASE_ORDER = BigInteger("040000000000000000000292fe77e70c12a4234c33", 16)

    private val SCALAR_MASK = BigInteger.ONE.shiftLeft(BASE_ORDER.bitLength() - 1) - BigInteger.ONE

    private data class Point(val x: BigInteger, val y: BigInteger) {
        val isInfinity: Boolean get() = x.signum() == 0 && y.signum() == 0
    }

    private val INFINITY = Point(BigInteger.ZERO, BigInteger.ZERO)
    private val BASE_POINT = Point(BASE_X, BASE_Y)

    fun generatePublicKey(privateKey: ByteArray): ByteArray {
        require(privateKey.size == PRIVATE_KEY_SIZE) {
            "Private key must be $PRIVATE_KEY_SIZE bytes, got ${privateKey.size}"
        }
        val rawScalar = bytesLeToBigInt(privateKey)
        require(rawScalar.bitLength() >= CURVE_DEGREE / 2) {
            "Private key entropy too low"
        }
        val scalar = rawScalar.and(SCALAR_MASK)
        val pub = pointMultiply(BASE_POINT, scalar)
        return encodePoint(pub)
    }

    fun generateSharedSecret(privateKey: ByteArray, remotePublicKey: ByteArray): ByteArray {
        require(privateKey.size == PRIVATE_KEY_SIZE) {
            "Private key must be $PRIVATE_KEY_SIZE bytes, got ${privateKey.size}"
        }
        require(remotePublicKey.size == PUBLIC_KEY_SIZE) {
            "Public key must be $PUBLIC_KEY_SIZE bytes, got ${remotePublicKey.size}"
        }
        val remotePoint = decodePoint(remotePublicKey)
        require(!remotePoint.isInfinity && isOnCurve(remotePoint)) {
            "Remote public key is not a valid point on NIST B-163"
        }
        val scalar = bytesLeToBigInt(privateKey).and(SCALAR_MASK)
        val shared = pointMultiply(remotePoint, scalar)
        return encodePoint(shared)
    }

    private fun isOnCurve(p: Point): Boolean {
        if (p.isInfinity) return true
        // y^2 + x*y == x^3 + x^2 + b
        val lhs = gfAdd(gfSquare(p.y), gfMul(p.x, p.y))
        val x2 = gfSquare(p.x)
        val x3 = gfMul(x2, p.x)
        val rhs = gfAdd(gfAdd(x3, x2), COEFF_B)
        return lhs == rhs
    }

    private fun gfAdd(a: BigInteger, b: BigInteger): BigInteger = a.xor(b)

    private fun gfReduce(value: BigInteger): BigInteger {
        var r = value
        var deg = r.bitLength() - 1
        while (deg >= CURVE_DEGREE) {
            r = r.xor(POLY.shiftLeft(deg - CURVE_DEGREE))
            deg = r.bitLength() - 1
        }
        return r
    }

    private fun gfMul(a: BigInteger, b: BigInteger): BigInteger {
        var res = BigInteger.ZERO
        var aa = a
        var bb = b
        while (bb.signum() != 0) {
            if (bb.testBit(0)) {
                res = res.xor(aa)
            }
            aa = aa.shiftLeft(1)
            if (aa.testBit(CURVE_DEGREE)) {
                aa = aa.xor(POLY)
            }
            bb = bb.shiftRight(1)
        }
        return res
    }

    private fun gfSquare(a: BigInteger): BigInteger {
        var res = BigInteger.ZERO
        for (i in 0 until a.bitLength()) {
            if (a.testBit(i)) {
                res = res.setBit(2 * i)
            }
        }
        return gfReduce(res)
    }

    /**
     * Multiplicative inverse in GF(2^163) via the extended Euclidean algorithm for polynomials.
     */
    private fun gfInv(a: BigInteger): BigInteger {
        require(a.signum() != 0) { "Division by zero in GF(2^163)" }
        var u = a
        var v = POLY
        var g1 = BigInteger.ONE
        var g2 = BigInteger.ZERO
        while (u != BigInteger.ONE) {
            var j = u.bitLength() - v.bitLength()
            if (j < 0) {
                val tu = u; u = v; v = tu
                val tg = g1; g1 = g2; g2 = tg
                j = -j
            }
            u = u.xor(v.shiftLeft(j))
            g1 = g1.xor(g2.shiftLeft(j))
        }
        return g1
    }

    private fun pointDouble(p: Point): Point {
        if (p.isInfinity || p.x.signum() == 0) return INFINITY
        // lambda = x + y / x
        val lambda = gfAdd(p.x, gfMul(p.y, gfInv(p.x)))
        // x3 = lambda^2 + lambda + a  (a = 1 for NIST B-163)
        val x3 = gfAdd(gfAdd(gfSquare(lambda), lambda), BigInteger.ONE)
        // y3 = x^2 + (lambda + 1) * x3
        val y3 = gfAdd(gfSquare(p.x), gfMul(gfAdd(lambda, BigInteger.ONE), x3))
        return Point(x3, y3)
    }

    private fun pointAdd(p: Point, q: Point): Point {
        if (p.isInfinity) return q
        if (q.isInfinity) return p
        if (p.x == q.x) {
            return if (p.y == q.y) pointDouble(p) else INFINITY
        }
        // lambda = (y1 + y2) / (x1 + x2)
        val dx = gfAdd(p.x, q.x)
        val lambda = gfMul(gfAdd(p.y, q.y), gfInv(dx))
        // x3 = lambda^2 + lambda + x1 + x2 + a (a = 1)
        val x3 = gfAdd(gfAdd(gfAdd(gfAdd(gfSquare(lambda), lambda), p.x), q.x), BigInteger.ONE)
        // y3 = lambda * (x1 + x3) + x3 + y1
        val y3 = gfAdd(gfAdd(gfMul(lambda, gfAdd(p.x, x3)), x3), p.y)
        return Point(x3, y3)
    }

    private fun pointMultiply(p: Point, scalar: BigInteger): Point {
        var result = INFINITY
        var addend = p
        for (i in 0 until scalar.bitLength()) {
            if (scalar.testBit(i)) {
                result = pointAdd(result, addend)
            }
            addend = pointDouble(addend)
        }
        return result
    }

    private fun encodePoint(p: Point): ByteArray {
        val out = ByteArray(PUBLIC_KEY_SIZE)
        bigIntToBytesLe(p.x, out, 0, PRIVATE_KEY_SIZE)
        bigIntToBytesLe(p.y, out, PRIVATE_KEY_SIZE, PRIVATE_KEY_SIZE)
        return out
    }

    private fun decodePoint(bytes: ByteArray): Point {
        val x = bytesLeToBigInt(bytes, 0, PRIVATE_KEY_SIZE)
        val y = bytesLeToBigInt(bytes, PRIVATE_KEY_SIZE, PRIVATE_KEY_SIZE)
        return Point(x, y)
    }

    private fun bytesLeToBigInt(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): BigInteger {
        val be = ByteArray(length)
        for (i in 0 until length) {
            be[length - 1 - i] = bytes[offset + i]
        }
        return BigInteger(1, be)
    }

    private fun bigIntToBytesLe(value: BigInteger, dest: ByteArray, offset: Int, length: Int) {
        val raw = value.toByteArray()
        var srcEnd = raw.size - 1
        var srcStart = 0
        while (srcStart < raw.size && raw[srcStart] == 0.toByte()) {
            srcStart++
        }
        var outIdx = 0
        while (srcEnd >= srcStart && outIdx < length) {
            dest[offset + outIdx] = raw[srcEnd]
            srcEnd--
            outIdx++
        }
    }
}
