package com.lukelast.ktoon.encoding

/** §2: plain decimal form is required down to 1e-6, i.e. a decimal point at position -5. */
internal const val PLAIN_MIN_POINT = -5

/** §2: plain decimal form is required up to but excluding 1e21. */
internal const val PLAIN_MAX_POINT = 21

/** Maximum characters produced by formatting any finite Double or Float under §2 (25 chars max). */
internal const val MAX_FLOAT_CHARS = 32

/** Maximum characters produced by formatting any Long (`-9223372036854775808` = 20 chars). */
internal const val MAX_LONG_CHARS = 20

/** Maximum characters produced by formatting any Int (`-2147483648` = 11 chars). */
internal const val MAX_INT_CHARS = 11

private const val DOUBLE_FRACTION_BITS = 52
private const val DOUBLE_BIAS = 1023
private const val DOUBLE_EXPONENT_MASK = 0x7FF
private const val DOUBLE_HIDDEN_BIT = 1L shl DOUBLE_FRACTION_BITS
private const val DOUBLE_FRACTION_MASK = DOUBLE_HIDDEN_BIT - 1L
private const val DOUBLE_SUBNORMAL_Q = 1 - DOUBLE_BIAS - DOUBLE_FRACTION_BITS

private const val FLOAT_FRACTION_BITS = 23
private const val FLOAT_BIAS = 127
private const val FLOAT_EXPONENT_MASK = 0xFF
private const val FLOAT_HIDDEN_BIT = 1 shl FLOAT_FRACTION_BITS
private const val FLOAT_FRACTION_MASK = FLOAT_HIDDEN_BIT - 1
private const val FLOAT_SUBNORMAL_Q = 1 - FLOAT_BIAS - FLOAT_FRACTION_BITS

private const val DIGIT_TABLE_SIZE = 100
private const val HUNDRED = 100
private const val TEN = 10

/**
 * Normalizes numbers to TOON canonical format per SPEC §2:
 * - Plain decimal for magnitudes in [1e-6, 1e21), signed exponents outside that range
 * - No trailing zeros in fractional part (e.g., 1.5000 → 1.5)
 * - If fractional part is zero, emit as integer (e.g., 1.0 → 1)
 * - -0 normalized to 0
 * - NaN/Infinity become null
 */
@Suppress("TooManyFunctions", "MagicNumber")
internal object NumberNormalizer {

    private val DIGIT_TENS = CharArray(DIGIT_TABLE_SIZE) { ('0'.code + it / TEN).toChar() }
    private val DIGIT_ONES = CharArray(DIGIT_TABLE_SIZE) { ('0'.code + it % TEN).toChar() }

    private const val INT_MIN_STRING = "-2147483648"
    private const val LONG_MIN_STRING = "-9223372036854775808"

    fun normalize(value: Double): String {
        val buf = CharArray(MAX_FLOAT_CHARS)
        val len = writeDoubleInto(buf, 0, value)
        return buf.concatToString(0, len)
    }

    fun normalize(value: Float): String {
        val buf = CharArray(MAX_FLOAT_CHARS)
        val len = writeFloatInto(buf, 0, value)
        return buf.concatToString(0, len)
    }

    /** Formats [value] directly into [buf] at [startPos], returning the updated cursor position. */
    @Suppress("ReturnCount")
    fun writeDoubleInto(buf: CharArray, startPos: Int, value: Double): Int {
        val bits = value.toRawBits()
        val biasedExp = ((bits ushr DOUBLE_FRACTION_BITS).toInt()) and DOUBLE_EXPONENT_MASK
        val fraction = bits and DOUBLE_FRACTION_MASK
        if (biasedExp == DOUBLE_EXPONENT_MASK) return writeNullInto(buf, startPos)
        if (biasedExp == 0 && fraction == 0L) {
            buf[startPos] = '0'
            return startPos + 1
        }
        val negative = bits < 0L
        val c: Long
        val q: Int
        if (biasedExp != 0) {
            c = DOUBLE_HIDDEN_BIT or fraction
            q = biasedExp - (DOUBLE_BIAS + DOUBLE_FRACTION_BITS)
            // Exact integer fast path: for |value| < 2^53 (q <= 0), ulp <= 1 so the exact integer
            // is uniquely shortest and strictly inside [1, 1e21).
            if (q <= 0 && q >= -DOUBLE_FRACTION_BITS) {
                val shift = -q
                if ((c and ((1L shl shift) - 1L)) == 0L) {
                    val intVal = c ushr shift
                    return writeLongInto(buf, startPos, if (negative) -intVal else intVal)
                }
            }
        } else {
            c = fraction
            q = DOUBLE_SUBNORMAL_Q
        }
        val isRegular = fraction != 0L || biasedExp <= 1
        var endPos = startPos
        ShortestDecimal.convert(c, q, isRegular) { digits, exp ->
            endPos = writeDecimalInto(buf, startPos, negative, digits, exp)
        }
        return endPos
    }

    /** Formats [value] directly into [buf] at [startPos], returning the updated cursor position. */
    @Suppress("ReturnCount")
    fun writeFloatInto(buf: CharArray, startPos: Int, value: Float): Int {
        val bits = value.toRawBits()
        val biasedExp = (bits ushr FLOAT_FRACTION_BITS) and FLOAT_EXPONENT_MASK
        val fraction = bits and FLOAT_FRACTION_MASK
        if (biasedExp == FLOAT_EXPONENT_MASK) return writeNullInto(buf, startPos)
        if (biasedExp == 0 && fraction == 0) {
            buf[startPos] = '0'
            return startPos + 1
        }
        val negative = bits < 0
        val c: Long
        val q: Int
        if (biasedExp != 0) {
            val cInt = FLOAT_HIDDEN_BIT or fraction
            q = biasedExp - (FLOAT_BIAS + FLOAT_FRACTION_BITS)
            if (q <= 0 && q >= -FLOAT_FRACTION_BITS) {
                val shift = -q
                if ((cInt and ((1 shl shift) - 1)) == 0) {
                    val intVal = cInt ushr shift
                    return writeIntInto(buf, startPos, if (negative) -intVal else intVal)
                }
            }
            c = cInt.toLong()
        } else {
            c = fraction.toLong()
            q = FLOAT_SUBNORMAL_Q
        }
        val isRegular = fraction != 0 || biasedExp <= 1
        var endPos = startPos
        ShortestDecimal.convert(c, q, isRegular) { digits, exp ->
            endPos = writeDecimalInto(buf, startPos, negative, digits, exp)
        }
        return endPos
    }

    /** Formats [value] as ASCII decimal into [buf] at [startPos], returning the new cursor. */
    @Suppress("ReturnCount")
    fun writeIntInto(buf: CharArray, startPos: Int, value: Int): Int {
        if (value in 0..9) {
            buf[startPos] = ('0'.code + value).toChar()
            return startPos + 1
        }
        if (value == Int.MIN_VALUE) {
            INT_MIN_STRING.toCharArray(buf, startPos, 0, INT_MIN_STRING.length)
            return startPos + INT_MIN_STRING.length
        }
        var p = startPos
        val absVal: Int
        if (value < 0) {
            buf[p++] = '-'
            absVal = -value
        } else {
            absVal = value
        }
        val len = intDecimalLength(absVal)
        val endPos = p + len
        writePositiveIntDigits(buf, endPos, absVal)
        return endPos
    }

    /** Formats [value] as ASCII decimal into [buf] at [startPos], returning the new cursor. */
    @Suppress("ReturnCount")
    fun writeLongInto(buf: CharArray, startPos: Int, value: Long): Int {
        if (value in 0L..9L) {
            buf[startPos] = ('0'.code + value.toInt()).toChar()
            return startPos + 1
        }
        if (value == Long.MIN_VALUE) {
            LONG_MIN_STRING.toCharArray(buf, startPos, 0, LONG_MIN_STRING.length)
            return startPos + LONG_MIN_STRING.length
        }
        var p = startPos
        val absVal: Long
        if (value < 0L) {
            buf[p++] = '-'
            absVal = -value
        } else {
            absVal = value
        }
        val len = longDecimalLength(absVal)
        val endPos = p + len
        writePositiveLongDigits(buf, endPos, absVal)
        return endPos
    }

    private fun writeNullInto(buf: CharArray, startPos: Int): Int {
        buf[startPos] = 'n'
        buf[startPos + 1] = 'u'
        buf[startPos + 2] = 'l'
        buf[startPos + 3] = 'l'
        return startPos + 4
    }

    private fun writeDecimalInto(
        buf: CharArray,
        startPos: Int,
        negative: Boolean,
        digits: Long,
        exponent: Int,
    ): Int {
        var p = startPos
        if (negative) buf[p++] = '-'
        val numDigits = longDecimalLength(digits)
        val point = numDigits + exponent
        if (point in PLAIN_MIN_POINT..PLAIN_MAX_POINT) {
            return writePlainDecimal(buf, p, digits, numDigits, point)
        }
        return writeExponentDecimal(buf, p, digits, numDigits, point)
    }

    private fun writePlainDecimal(
        buf: CharArray,
        startPos: Int,
        digits: Long,
        numDigits: Int,
        point: Int,
    ): Int =
        when {
            point <= 0 -> {
                var p = startPos
                buf[p++] = '0'
                buf[p++] = '.'
                repeat(-point) { buf[p++] = '0' }
                val end = p + numDigits
                writePositiveLongDigits(buf, end, digits)
                end
            }
            point >= numDigits -> {
                val digitsEnd = startPos + numDigits
                writePositiveLongDigits(buf, digitsEnd, digits)
                var end = digitsEnd
                repeat(point - numDigits) { buf[end++] = '0' }
                end
            }
            else -> {
                var d = digits
                var cursor = startPos + numDigits
                val dotPos = startPos + point
                while (cursor > dotPos) {
                    val q = d / TEN
                    buf[cursor--] = ('0'.code + (d - q * TEN).toInt()).toChar()
                    d = q
                }
                buf[dotPos] = '.'
                writePositiveLongDigits(buf, dotPos, d)
                startPos + numDigits + 1
            }
        }

    private fun writeExponentDecimal(
        buf: CharArray,
        startPos: Int,
        digits: Long,
        numDigits: Int,
        point: Int,
    ): Int {
        var p = startPos
        if (numDigits == 1) {
            buf[p++] = ('0'.code + digits.toInt()).toChar()
        } else {
            var d = digits
            var cursor = p + numDigits
            while (cursor > p + 1) {
                val q = d / TEN
                buf[cursor--] = ('0'.code + (d - q * TEN).toInt()).toChar()
                d = q
            }
            buf[p + 1] = '.'
            buf[p] = ('0'.code + d.toInt()).toChar()
            p += numDigits + 1
        }
        buf[p++] = 'e'
        val exp = point - 1
        if (exp >= 0) buf[p++] = '+'
        return writeIntInto(buf, p, exp)
    }

    private fun writePositiveIntDigits(buf: CharArray, endPos: Int, value: Int) {
        var v = value
        var pos = endPos
        while (v >= HUNDRED) {
            val q = v / HUNDRED
            val r = v - q * HUNDRED
            buf[--pos] = DIGIT_ONES[r]
            buf[--pos] = DIGIT_TENS[r]
            v = q
        }
        if (v >= TEN) {
            buf[--pos] = DIGIT_ONES[v]
            buf[--pos] = DIGIT_TENS[v]
        } else {
            buf[--pos] = ('0'.code + v).toChar()
        }
    }

    private fun writePositiveLongDigits(buf: CharArray, endPos: Int, value: Long) {
        var v = value
        var pos = endPos
        while (v > Int.MAX_VALUE) {
            val q = v / HUNDRED
            val r = (v - q * HUNDRED).toInt()
            buf[--pos] = DIGIT_ONES[r]
            buf[--pos] = DIGIT_TENS[r]
            v = q
        }
        writePositiveIntDigits(buf, pos, v.toInt())
    }

    private fun intDecimalLength(v: Int): Int =
        when {
            v < 10 -> 1
            v < 100 -> 2
            v < 1_000 -> 3
            v < 10_000 -> 4
            v < 100_000 -> 5
            v < 1_000_000 -> 6
            v < 10_000_000 -> 7
            v < 100_000_000 -> 8
            v < 1_000_000_000 -> 9
            else -> 10
        }

    private fun longDecimalLength(v: Long): Int =
        if (v <= Int.MAX_VALUE) {
            intDecimalLength(v.toInt())
        } else {
            when {
                v < 10_000_000_000L -> 10
                v < 100_000_000_000L -> 11
                v < 1_000_000_000_000L -> 12
                v < 10_000_000_000_000L -> 13
                v < 100_000_000_000_000L -> 14
                v < 1_000_000_000_000_000L -> 15
                v < 10_000_000_000_000_000L -> 16
                v < 100_000_000_000_000_000L -> 17
                v < 1_000_000_000_000_000_000L -> 18
                else -> 19
            }
        }

    fun normalize(value: Long): String = value.toString()

    fun normalize(value: Int): String = value.toString()

    fun normalize(value: Short): String = value.toString()

    fun normalize(value: Byte): String = value.toString()
}
