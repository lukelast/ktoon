package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.util.isAsciiDigit

/** §2: plain decimal form is required down to 1e-6, i.e. a decimal point at position -5. */
private const val PLAIN_MIN_POINT = -5

/** §2: plain decimal form is required up to but excluding 1e21. */
private const val PLAIN_MAX_POINT = 21

/**
 * Normalizes numbers to TOON canonical format per SPEC §2:
 * - Plain decimal for magnitudes in [1e-6, 1e21), signed exponents outside that range
 * - No trailing zeros in fractional part (e.g., 1.5000 → 1.5)
 * - If fractional part is zero, emit as integer (e.g., 1.0 → 1)
 * - -0 normalized to 0
 * - NaN/Infinity become null
 */
@Suppress("TooManyFunctions")
internal object NumberNormalizer {

    fun normalize(value: Double): String =
        formatFloatingPoint(value.toBits(), fractionBits = 52, bias = 1023)

    fun normalize(value: Float): String =
        formatFloatingPoint(value.toBits().toLong(), fractionBits = 23, bias = 127)

    private fun formatFloatingPoint(bits: Long, fractionBits: Int, bias: Int): String {
        val exponentMask = 2 * bias + 1
        val biasedExponent = (bits ushr fractionBits).toInt() and exponentMask
        val hiddenBit = 1L shl fractionBits
        val fraction = bits and (hiddenBit - 1)
        return when {
            biasedExponent == exponentMask -> "null"
            biasedExponent == 0 && fraction == 0L -> "0"
            else -> {
                val significand = if (biasedExponent == 0) fraction else fraction + hiddenBit
                val power = maxOf(1, biasedExponent) - bias - fractionBits
                // At a normal power of two the predecessor is half as far away, except
                // at the transition from subnormals to normals.
                val asymmetric = fraction == 0L && biasedExponent > 1
                val decimal = shortestDecimal(significand, power, asymmetric)
                val digits = decimal.coefficient.toString()
                val body = formatDecimal(digits, digits.length.toLong() + decimal.exponent)
                if (bits < 0) "-$body" else body
            }
        }
    }

    /** JSON literals already carry their exact decimal value, independent of host precision. */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    fun normalizeLiteral(literal: String): String {
        var i = 0
        val negative = literal[0] == '-'
        if (negative) i++

        val intStart = i
        while (i < literal.length && literal[i].isAsciiDigit()) i++
        val intPart = literal.substring(intStart, i)

        var fracPart = ""
        if (i < literal.length && literal[i] == '.') {
            i++
            val fracStart = i
            while (i < literal.length && literal[i].isAsciiDigit()) i++
            fracPart = literal.substring(fracStart, i)
        }

        val digits = intPart + fracPart
        var leadingZeroCount = 0
        while (
            leadingZeroCount < digits.length && digits[leadingZeroCount] == '0'
        ) leadingZeroCount++
        val significant = digits.substring(leadingZeroCount).trimEnd('0')
        if (significant.isEmpty()) return "0" // §2: -0 normalizes to 0

        var exponent = 0L
        if (i < literal.length && (literal[i] == 'e' || literal[i] == 'E')) {
            // Leave room for shifting the point even at the limits of an Int exponent.
            exponent = literal.substring(i + 1).toIntOrNull()?.toLong() ?: return literal
        }

        val body = formatDecimal(significant, intPart.length + exponent - leadingZeroCount)
        return if (negative) "-$body" else body
    }

    private fun formatDecimal(digits: String, point: Long): String =
        if (point in PLAIN_MIN_POINT..PLAIN_MAX_POINT) plainDecimal(digits, point.toInt())
        else exponentForm(digits, point)

    private fun plainDecimal(significant: String, pointPos: Int): String =
        when {
            pointPos <= 0 -> "0." + "0".repeat(-pointPos) + significant
            pointPos >= significant.length ->
                significant + "0".repeat(pointPos - significant.length)
            else -> significant.substring(0, pointPos) + "." + significant.substring(pointPos)
        }

    private fun exponentForm(significant: String, pointPos: Long): String {
        val mantissa =
            if (significant.length == 1) significant
            else significant.substring(0, 1) + "." + significant.substring(1)
        val exponent = pointPos - 1
        return if (exponent < 0) "${mantissa}e$exponent" else "${mantissa}e+$exponent"
    }

    fun normalize(value: Long): String = value.toString()

    fun normalize(value: Int): String = value.toString()

    fun normalize(value: Short): String = value.toString()

    fun normalize(value: Byte): String = value.toString()
}
