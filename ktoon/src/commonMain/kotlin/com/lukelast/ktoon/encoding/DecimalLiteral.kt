package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.util.isAsciiDigit

/** Exact JSON numbers stay decimal, including values beyond the range of Long or Double. */
internal object DecimalLiteral {
    fun normalizeOrNull(text: String): String? =
        read(text, 0) { end -> if (end != text.length) return null }

    /** Read one §4 number and report its end to the caller without allocating a token wrapper. */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    inline fun read(text: String, start: Int, onEnd: (Int) -> Unit): String? {
        val len = text.length
        if (start >= len) return null
        val negative = text[start] == '-'
        val digits = if (negative) start + 1 else start
        var i = digits
        while (i < len && text[i].isAsciiDigit()) i++
        val intLength = i - digits
        if (intLength == 0 || (intLength > 1 && text[digits] == '0')) return null
        val intEnd = i

        if (i < len && text[i] == '.') {
            i++
            val fraction = i
            while (i < len && text[i].isAsciiDigit()) i++
            if (i == fraction) return null
        }
        val mantissaEnd = i
        if (i < len && (text[i] == 'e' || text[i] == 'E')) {
            i++
            if (i < len && (text[i] == '+' || text[i] == '-')) i++
            val exponent = i
            while (i < len && text[i].isAsciiDigit()) i++
            if (i == exponent) return null
        }
        onEnd(i)
        val raw = if (start == 0 && i == len) text else text.substring(start, i)
        if (mantissaEnd == i && intLength <= PLAIN_MAX_POINT) {
            if (intEnd == i) return if (negative && text[digits] == '0') "0" else raw
            if (text[i - 1] != '0' && fitsPlainDecimal(text, digits, intEnd)) return raw
        }
        return format(raw, intEnd - start, mantissaEnd - start)
    }

    private fun fitsPlainDecimal(text: String, digits: Int, intEnd: Int): Boolean {
        if (text[digits] != '0') return true
        // The fraction ends with a nonzero digit. Count zeros only up to the §2 threshold.
        val first = intEnd + 1
        var i = first
        while (text[i] == '0' && i - first < -PLAIN_MIN_POINT) i++
        return text[i] != '0'
    }

    @Suppress("ReturnCount")
    private fun format(raw: String, intEnd: Int, mantissaEnd: Int): String {
        val negative = raw[0] == '-'
        val integer = raw.substring(if (negative) 1 else 0, intEnd)
        val digits =
            if (intEnd == mantissaEnd) integer else integer + raw.substring(intEnd + 1, mantissaEnd)
        val first = digits.indexOfFirst { it != '0' }
        if (first < 0) return "0"
        val significant = digits.substring(first).trimEnd('0')
        // Leave room for shifting the point even at the limits of an Int exponent.
        val exponent =
            if (mantissaEnd == raw.length) 0L
            else raw.substring(mantissaEnd + 1).toIntOrNull()?.toLong() ?: return raw
        val body = formatDecimal(significant, integer.length + exponent - first)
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
}
