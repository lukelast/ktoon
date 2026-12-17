package com.lukelast.ktoon.encoding

private const val LOW_32_MASK = 0xFFFF_FFFFL
private const val HALF_BITS = 32

internal actual fun multiplyHighUnsignedLeft(a: Long, b: Long): Long {
    val aLo = a and LOW_32_MASK
    val aHi = a ushr HALF_BITS
    val bLo = b and LOW_32_MASK
    val bHi = b ushr HALF_BITS

    val p00 = aLo * bLo
    val p01 = aLo * bHi
    val p10 = aHi * bLo
    val p11 = aHi * bHi

    val mid = (p00 ushr HALF_BITS) + (p10 and LOW_32_MASK) + (p01 and LOW_32_MASK)
    return p11 + (p10 ushr HALF_BITS) + (p01 ushr HALF_BITS) + (mid ushr HALF_BITS)
}

internal actual fun multiplyHighNonNegative(a: Long, b: Long): Long = multiplyHighUnsignedLeft(a, b)
