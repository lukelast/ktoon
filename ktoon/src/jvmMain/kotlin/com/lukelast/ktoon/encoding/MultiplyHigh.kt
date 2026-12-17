package com.lukelast.ktoon.encoding

internal actual fun multiplyHighUnsignedLeft(a: Long, b: Long): Long =
    Math.multiplyHigh(a, b) + ((a shr (Long.SIZE_BITS - 1)) and b)

internal actual fun multiplyHighNonNegative(a: Long, b: Long): Long = Math.multiplyHigh(a, b)
