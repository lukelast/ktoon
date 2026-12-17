package com.lukelast.ktoon.encoding

/**
 * Shortest-decimal IEEE-754 binary64/binary32 conversion using Raffaello Giulietti's Schubfach
 * algorithm (the same mathematical foundation used in OpenJDK 19+'s `DoubleToDecimal` /
 * `FloatToDecimal`).
 *
 * Computes the shortest decimal `(digits, exponent)` that rounds back to `significand * 2^power`
 * under IEEE-754 round-half-to-even without any per-call heap allocations.
 */
@Suppress("MagicNumber", "TooManyFunctions")
internal object ShortestDecimal {

    // Range of e = -k across all finite binary64 (and binary32) values:
    // Double.MAX_VALUE has q = 971 -> k = 292 -> e = -292.
    // Double.MIN_VALUE has q = -1074 -> k = -324 -> e = +324.
    private const val E_MIN = -292
    private const val E_MAX = 324
    private const val TABLE_SIZE = E_MAX - E_MIN + 1

    // Fixed-point log approximations. Int products limit the inputs to about [-1700, 1700] and
    // [-1233, 1233], which covers every finite binary64 exponent.
    private const val LOG10_2_NUM = 1_262_611
    private const val LOG10_2_SHIFT = 22
    private const val LOG10_THREE_QUARTERS_OFFSET = 524_031
    private const val LOG2_10_NUM = 1_741_647
    private const val LOG2_10_SHIFT = 19

    private const val LIMB_BITS = 32
    private const val LIMB_MASK = 0xFFFF_FFFFL
    private const val MAX_FIVE_LIMBS = 26 // 5^324 needs 753 bits (< 24 * 32)
    private const val BIT_126 = 126
    private const val TOP_BITS = 63
    private const val LOW_BITS = 64

    // 127-bit upper-bound multipliers g = floor(10^e * 2^(126 - floor(e * log2(10)))) + 1.
    // G1 holds bits [126..64] (always in [2^62, 2^63 - 1], positive signed Long).
    // G0 holds bits [63..0] (unsigned 64-bit).
    private val G1: LongArray
    private val G0: LongArray

    init {
        val g1 = LongArray(TABLE_SIZE)
        val g0 = LongArray(TABLE_SIZE)
        populateTable(g1, g0)
        G1 = g1
        G0 = g0
    }

    /**
     * Computes the shortest decimal for `c * 2^q` and passes `(digits, exponent)` directly to
     * [emit] with zero allocations.
     */
    inline fun convert(
        c: Long,
        q: Int,
        isRegular: Boolean,
        emit: (digits: Long, exponent: Int) -> Unit,
    ) {
        val out = (c and 1L).toInt()
        val cb = c shl 2
        val cbr = cb + 2L
        val cbl: Long
        val k: Int
        if (isRegular) {
            cbl = cb - 2L
            k = floorLog10Pow2(q)
        } else {
            cbl = cb - 1L
            k = floorLog10ThreeQuartersPow2(q)
        }
        val e = -k
        val h = q + floorLog2Pow10(e) + 2
        val idx = e - E_MIN
        val g1 = G1[idx]
        val g0 = G0[idx]

        val vb = rop(g1, g0, cb shl h)
        val vbl = rop(g1, g0, cbl shl h)
        val vbr = rop(g1, g0, cbr shl h)
        val lower = vbl + out
        val upper = vbr - out

        val s = vb ushr 2
        if (s >= 10L) {
            val sp10 = s / 10L
            val s10 = sp10 * 10L
            val upin = lower <= (s10 shl 2)
            val wpin = ((s10 + 10L) shl 2) <= upper
            if (upin != wpin) {
                emitStripped(if (upin) sp10 else sp10 + 1L, k + 1, emit)
                return
            }
        }
        val t = s + 1L
        val uin = lower <= (s shl 2)
        val win = (t shl 2) <= upper
        val chosen =
            if (uin != win) {
                if (uin) s else t
            } else {
                val cmp = vb - ((s + t) shl 1)
                if (cmp < 0L || (cmp == 0L && (s and 1L) == 0L)) s else t
            }
        emitStripped(chosen, k, emit)
    }

    private inline fun emitStripped(
        initialDigits: Long,
        initialExp: Int,
        emit: (digits: Long, exponent: Int) -> Unit,
    ) {
        var digits = initialDigits
        var exp = initialExp
        while (digits >= 10L && digits % 10L == 0L) {
            digits /= 10L
            exp++
        }
        emit(digits, exp)
    }

    private fun floorLog10Pow2(e: Int): Int = (e * LOG10_2_NUM) shr LOG10_2_SHIFT

    private fun floorLog10ThreeQuartersPow2(e: Int): Int =
        (e * LOG10_2_NUM - LOG10_THREE_QUARTERS_OFFSET) shr LOG10_2_SHIFT

    private fun floorLog2Pow10(e: Int): Int = (e * LOG2_10_NUM) shr LOG2_10_SHIFT

    /** Computes `roundToOdd(cp * g / 2^128)` where `cp >= 0` and `g = g1 * 2^64 + g0`. */
    private fun rop(g1: Long, g0: Long, cp: Long): Long {
        val loHigh = multiplyHighUnsignedLeft(g0, cp)
        val midLow = g1 * cp
        val midHigh = multiplyHighNonNegative(g1, cp)
        val sumLow = midLow + loHigh
        val carry = if (sumLow.toULong() < loHigh.toULong()) 1L else 0L
        val quotient = midHigh + carry
        return quotient or if (sumLow == 0L) 0L else 1L
    }

    private fun populateTable(g1: LongArray, g0: LongArray) {
        // e = 0: 10^0 * 2^126 + 1 = 2^126 + 1
        val zeroIdx = -E_MIN
        g1[zeroIdx] = 1L shl 62
        g0[zeroIdx] = 1L

        val pow5 = IntArray(MAX_FIVE_LIMBS)
        pow5[0] = 1
        var limbCount = 1
        val rem = IntArray(MAX_FIVE_LIMBS + 1)

        for (n in 1..E_MAX) {
            limbCount = multiplyBy5(pow5, limbCount)
            val dBits = bitLength(pow5, limbCount)

            // Positive e = n: g = floor(5^n * 2^(127 - dBits)) + 1
            val posHi = extractTopBits(pow5, limbCount, dBits - 1, TOP_BITS)
            val posLo = extractTopBits(pow5, limbCount, dBits - 1 - TOP_BITS, LOW_BITS)
            val posLoInc = posLo + 1L
            val posHiInc = if (posLoInc == 0L) posHi + 1L else posHi
            g1[zeroIdx + n] = posHiInc
            g0[zeroIdx + n] = posLoInc

            // Negative e = -n (for n <= -E_MIN): g = floor(2^(dBits + 126) / 5^n) + 1
            if (n <= -E_MIN) {
                computeReciprocal(pow5, limbCount, dBits, rem, g1, g0, zeroIdx - n)
            }
        }
    }

    private fun multiplyBy5(limbs: IntArray, count: Int): Int {
        var carry = 0L
        for (i in 0 until count) {
            val prod = (limbs[i].toLong() and LIMB_MASK) * 5L + carry
            limbs[i] = prod.toInt()
            carry = prod ushr LIMB_BITS
        }
        return if (carry != 0L) {
            limbs[count] = carry.toInt()
            count + 1
        } else {
            count
        }
    }

    private fun bitLength(limbs: IntArray, count: Int): Int {
        val top = limbs[count - 1]
        return (count - 1) * LIMB_BITS + (LIMB_BITS - top.countLeadingZeroBits())
    }

    /** Extracts [width] bits starting at [highBit] downward (zero-padded below bit 0). */
    private fun extractTopBits(limbs: IntArray, count: Int, highBit: Int, width: Int): Long {
        var result = 0L
        for (offset in 0 until width) {
            val bitPos = highBit - offset
            result = result shl 1
            if (bitPos >= 0) {
                val limbIdx = bitPos ushr 5
                if (limbIdx < count && ((limbs[limbIdx] ushr (bitPos and 31)) and 1) != 0) {
                    result = result or 1L
                }
            }
        }
        return result
    }

    /** Computes `floor(2^(dBits + 126) / D) + 1` via exact 127-bit binary long division. */
    @Suppress("LongParameterList")
    private fun computeReciprocal(
        divisor: IntArray,
        divCount: Int,
        dBits: Int,
        rem: IntArray,
        g1: LongArray,
        g0: LongArray,
        destIdx: Int,
    ) {
        // Initialize rem = 2^dBits - divisor (corresponds to quotient bit 126 = 1).
        val remCount = (dBits / LIMB_BITS) + 1
        for (i in 0..remCount) rem[i] = 0
        rem[dBits ushr 5] = 1 shl (dBits and 31)
        subtractInPlace(rem, remCount + 1, divisor, divCount)

        var q1 = 1L shl 62
        var q0 = 0L
        for (bit in (BIT_126 - 1) downTo 0) {
            shiftLeft1(rem, remCount + 1)
            if (compareUnsigned(rem, remCount + 1, divisor, divCount) >= 0) {
                subtractInPlace(rem, remCount + 1, divisor, divCount)
                if (bit >= LOW_BITS) {
                    q1 = q1 or (1L shl (bit - LOW_BITS))
                } else {
                    q0 = q0 or (1L shl bit)
                }
            }
        }
        val q0Inc = q0 + 1L
        val q1Inc = if (q0Inc == 0L) q1 + 1L else q1
        g1[destIdx] = q1Inc
        g0[destIdx] = q0Inc
    }

    private fun shiftLeft1(limbs: IntArray, count: Int) {
        var carry = 0
        for (i in 0 until count) {
            val v = limbs[i]
            limbs[i] = (v shl 1) or carry
            carry = v ushr (LIMB_BITS - 1)
        }
    }

    private fun compareUnsigned(a: IntArray, aCount: Int, b: IntArray, bCount: Int): Int {
        var result = 0
        val max = maxOf(aCount, bCount)
        var i = max - 1
        while (i >= 0 && result == 0) {
            val av = if (i < aCount) a[i].toLong() and LIMB_MASK else 0L
            val bv = if (i < bCount) b[i].toLong() and LIMB_MASK else 0L
            result = av.compareTo(bv)
            i--
        }
        return result
    }

    private fun subtractInPlace(a: IntArray, aCount: Int, b: IntArray, bCount: Int) {
        var borrow = 0L
        for (i in 0 until aCount) {
            val av = a[i].toLong() and LIMB_MASK
            val bv = (if (i < bCount) b[i].toLong() and LIMB_MASK else 0L) + borrow
            val diff = av - bv
            a[i] = diff.toInt()
            borrow = if (av < bv) 1L else 0L
        }
    }
}
