package com.lukelast.ktoon.encoding

/**
 * High 64 bits of the unsigned product `a * b`, where `a` is interpreted as an unsigned 64-bit
 * integer and `b >= 0`.
 */
internal expect fun multiplyHighUnsignedLeft(a: Long, b: Long): Long

/** High 64 bits of the signed product `a * b`, where `a >= 0` and `b >= 0`. */
internal expect fun multiplyHighNonNegative(a: Long, b: Long): Long
