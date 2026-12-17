package com.lukelast.ktoon.encoding

internal actual fun acquireCharBuffer(): CharArray = CharArray(INITIAL_CHAR_BUFFER_SIZE)

internal actual fun releaseCharBuffer(buffer: CharArray) = Unit
