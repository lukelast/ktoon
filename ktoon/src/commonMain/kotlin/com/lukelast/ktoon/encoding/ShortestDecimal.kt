package com.lukelast.ktoon.encoding

/** A positive number represented as coefficient × 10^exponent. */
internal data class ShortestDecimal(val coefficient: Long, val exponent: Int)

/**
 * Find the shortest decimal that rounds to significand × 2^power (§2). Its interval runs between
 * the midpoints to the preceding and following binary values. A midpoint belongs to this value only
 * when its significand is even.
 *
 * Work in quarter units so even the narrower lower margin at a power of two is integral. All three
 * numbers use the same decimal scale. A negative power is exact because 2^-n = 5^n × 10^-n.
 */
internal fun shortestDecimal(significand: Long, power: Int, asymmetric: Boolean): ShortestDecimal {
    val center = significand shl 2
    val scale = BinaryScale(power - 2)
    val even = significand and 1L == 0L

    scale.expand(center)
    // Binary64 needs at most 17 digits. Keep one more for rounding and remember
    // whether the discarded tail was nonzero. Binary32 needs at most 9.
    val drop = maxOf(0, scale.digitCount() - RETAINED_DIGITS)
    val value = scale.prefix(drop)
    val tail = scale.hasRemainder

    scale.expand(center - if (asymmetric) 1 else 2)
    var lower = scale.prefix(drop)
    if (!even || scale.hasRemainder) lower++

    scale.expand(center + 2)
    var upper = scale.prefix(drop)
    if (!even && !scale.hasRemainder) upper--

    return roundInInterval(value, tail, lower, upper, minOf(0, power - 2) + drop)
}

private const val RETAINED_DIGITS = 18
private const val RADIX = 10
private const val HALF = RADIX / 2

/** Remove a digit as long as the interval still contains a multiple of ten. */
private fun roundInInterval(
    value: Long,
    tail: Boolean,
    lower: Long,
    upper: Long,
    exponent: Int,
): ShortestDecimal {
    var lo = lower
    var hi = upper
    var digits = value
    var decimalExponent = exponent
    var lastDiscardedDigit = 0
    var sticky = tail
    while ((lo + RADIX - 1) / RADIX <= hi / RADIX) {
        lo = (lo + RADIX - 1) / RADIX
        hi /= RADIX
        sticky = sticky || lastDiscardedDigit != 0
        lastDiscardedDigit = (digits % RADIX).toInt()
        digits /= RADIX
        decimalExponent++
    }
    // Round only once. At an asymmetric boundary the nearest decimal may lie outside.
    val roundUpOnFive = sticky || digits and 1L != 0L
    if (lastDiscardedDigit > HALF || (lastDiscardedDigit == HALF && roundUpOnFive)) digits++
    return ShortestDecimal(digits.coerceIn(lo, hi), decimalExponent)
}

private const val WORD_BASE = 1_000_000_000
private const val WORD_DIGITS = 9
private const val TWO_STEP = 29 // 2^29 fits in one word
private const val FIVE_STEP = 12 // 5^12 fits in one word
private val powersOfFive =
    IntArray(FIVE_STEP + 1).apply {
        this[0] = 1
        for (i in 1..lastIndex) this[i] = this[i - 1] * 5
    }

// The extreme binary64 midpoint exponents are -1076 and 969. Cache only every
// full step (about 18 KiB in total), then apply the remaining factor once per value.
private const val MAX_FIVES = 1076
private const val MAX_TWOS = 969
private val fiveBlocks by lazy { blocks(powersOfFive[FIVE_STEP], MAX_FIVES / FIVE_STEP) }
private val twoBlocks by lazy { blocks(1 shl TWO_STEP, MAX_TWOS / TWO_STEP) }

private fun blocks(multiplier: Int, count: Int): List<IntArray> = buildList {
    add(intArrayOf(1))
    repeat(count) { add(timesWord(last(), multiplier)) }
}

private fun timesWord(input: IntArray, multiplier: Int): IntArray {
    val result = IntArray(input.size + 1)
    var carry = 0L
    for (i in input.indices) {
        val product = input[i].toLong() * multiplier + carry
        carry = product / WORD_BASE
        result[i] = (product - carry * WORD_BASE).toInt()
    }
    result[input.size] = carry.toInt()
    return if (carry == 0L) result.copyOf(input.size) else result
}

private fun scaleFactor(power: Int): IntArray {
    val step = if (power < 0) FIVE_STEP else TWO_STEP
    val count = kotlin.math.abs(power)
    val block = (if (power < 0) fiveBlocks else twoBlocks)[count / step]
    val rest = count % step
    if (rest == 0) return block
    return timesWord(block, if (power < 0) powersOfFive[rest] else 1 shl rest)
}

/**
 * Reuse the same buffer for the three exact products. The binary significand with its two extra
 * bits fits in two base 10^9 words. Each product plus carry therefore fits in a signed Long, even
 * when both words contribute.
 */
private class BinaryScale(power: Int) {
    private val scale = scaleFactor(power)
    private val words = IntArray(scale.size + 2)
    private var size = 0
    var hasRemainder: Boolean = false
        private set

    fun expand(factor: Long) {
        val high = factor / WORD_BASE
        val low = factor - high * WORD_BASE
        var carry = 0L
        var previous = 0
        for (i in scale.indices) {
            val product = low * scale[i] + high * previous + carry
            carry = product / WORD_BASE
            words[i] = (product - carry * WORD_BASE).toInt()
            previous = scale[i]
        }
        size = scale.size
        val head = high * previous + carry
        if (head != 0L) {
            words[size++] = (head % WORD_BASE).toInt()
            if (head >= WORD_BASE) words[size++] = (head / WORD_BASE).toInt()
        }
    }

    fun digitCount(): Int = (size - 1) * WORD_DIGITS + words[size - 1].toString().length

    /** Divide by 10^drop, tracking exactness so that open interval ends and ties are preserved. */
    fun prefix(drop: Int): Long {
        val skip = drop / WORD_DIGITS
        var divisor = 1
        repeat(drop % WORD_DIGITS) { divisor *= RADIX }
        var remainder = 0L
        var result = 0L
        for (i in size - 1 downTo skip) {
            val part = remainder * WORD_BASE + words[i]
            result = result * WORD_BASE + part / divisor
            remainder = part % divisor
        }
        hasRemainder = remainder != 0L || (0 until skip).any { words[it] != 0 }
        return result
    }
}
