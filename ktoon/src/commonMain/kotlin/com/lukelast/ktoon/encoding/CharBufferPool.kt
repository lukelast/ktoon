package com.lukelast.ktoon.encoding

/** Obtains a scratch [CharArray] for one [ToonWriter] encoding pass. */
internal expect fun acquireCharBuffer(): CharArray

/** Returns a [ToonWriter] buffer after encoding finishes (may pool on JVM). */
internal expect fun releaseCharBuffer(buffer: CharArray)
