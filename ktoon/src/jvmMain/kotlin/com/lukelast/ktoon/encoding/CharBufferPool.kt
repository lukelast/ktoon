package com.lukelast.ktoon.encoding

/** Cap per-thread retained buffer at 64K chars (128 KiB) so giant documents do not pin memory. */
private const val MAX_POOLED_CHAR_BUFFER_SIZE = 65_536

private val threadBuffer = ThreadLocal<CharArray?>()

internal actual fun acquireCharBuffer(): CharArray {
    val existing = threadBuffer.get()
    if (existing != null) {
        threadBuffer.set(null)
        return existing
    }
    return CharArray(INITIAL_CHAR_BUFFER_SIZE)
}

internal actual fun releaseCharBuffer(buffer: CharArray) {
    if (buffer.size <= MAX_POOLED_CHAR_BUFFER_SIZE) {
        threadBuffer.set(buffer)
    }
}
