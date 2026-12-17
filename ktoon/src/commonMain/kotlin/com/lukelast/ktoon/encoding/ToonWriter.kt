package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration

internal const val INITIAL_CHAR_BUFFER_SIZE = 256
private const val UNICODE_ESCAPE_LEN = 6
private const val HEX_SHIFT = 4
private const val HEX_MASK = 0xF
private const val SPACE_CACHE_SIZE = 128
private const val NULL_LEN = 4
private const val TRUE_LEN = 4
private const val FALSE_LEN = 5

/**
 * Buffered writer for TOON format output. This is not thread safe.
 *
 * Uses a pooled [CharArray] (on JVM) so typical encodes allocate only the final output [String],
 * formatting numbers and escaped strings directly into the buffer.
 */
@Suppress("NOTHING_TO_INLINE", "TooManyFunctions")
internal class ToonWriter(val config: KtoonConfiguration) {
    private var array: CharArray = acquireCharBuffer()
    private var size = 0
    private var atLineStart = true
    private val delimiterChar = config.delimiter.char
    private val valueSpecialTable = StringQuoting.specialTableFor(config.delimiter)
    private val indentSize = config.indentSize

    fun release() {
        releaseCharBuffer(array)
    }

    inline fun writeIndent(level: Int) {
        if (!atLineStart) return
        writeSpaces(level * indentSize)
        atLineStart = false
    }

    /** Writes a newline followed by indentation for [level] in one capacity check. */
    fun writeNewlineAndIndent(level: Int) {
        val spaces = level * indentSize
        ensureAdditionalCapacity(1 + spaces)
        array[size++] = '\n'
        writeSpacesUnchecked(spaces)
        atLineStart = false
    }

    /** Writes `"- "` for list items in one capacity check. */
    fun writeDashSpace() {
        ensureAdditionalCapacity(2)
        array[size++] = '-'
        array[size++] = ' '
    }

    private inline fun writeSpaces(count: Int) {
        if (count == 0) return
        ensureAdditionalCapacity(count)
        writeSpacesUnchecked(count)
    }

    private fun writeSpacesUnchecked(count: Int) {
        if (count == 0) return
        if (count <= SPACE_CACHE_SIZE) {
            SPACES.copyInto(array, size, 0, count)
        } else {
            array.fill(' ', size, size + count)
        }
        size += count
    }

    /** Writes a raw key with §7.3 quoting and no trailing punctuation, as used in headers. */
    inline fun writeKeyToken(key: String) {
        StringQuoting.writeKeyTo(this, key)
    }

    inline fun writeKeyWithColon(key: String) {
        writeKeyToken(key)
        write(':')
    }

    /** Writes `key: ` (quoting [key] if needed), using one capacity check for bare keys. */
    fun writeKeyColonSpace(key: String) {
        val prefix = StringQuoting.scanKeySafePrefix(key)
        if (prefix < 0) {
            val len = key.length
            ensureAdditionalCapacity(len + 2)
            key.toCharArray(array, size, 0, len)
            size += len
            array[size++] = ':'
            array[size++] = ' '
        } else {
            writeEscapedQuoted(key, prefix)
            ensureAdditionalCapacity(2)
            array[size++] = ':'
            array[size++] = ' '
        }
    }

    /** The key is raw and the value is already encoded. */
    inline fun writeKeyValue(key: String, valueToken: String) {
        writeKeyColonSpace(key)
        write(valueToken)
    }

    /**
     * Streams a string value directly into the buffer, quoting and escaping in a single pass when
     * required (§7).
     */
    fun writeQuotedValue(value: String, context: StringQuoting.QuotingContext) {
        val prefix = StringQuoting.scanValueSafePrefix(value, context, valueSpecialTable)
        if (prefix == NO_QUOTING_NEEDED) write(value) else writeEscapedQuoted(value, prefix)
    }

    internal fun writeEscapedQuoted(str: String, safePrefixLen: Int) {
        ensureAdditionalCapacity(str.length + 2)
        array[size++] = '"'
        StringQuoting.escapeContent(
            str,
            safePrefixLen,
            copy = { start, end ->
                str.toCharArray(array, size, start, end)
                size += end - start
            },
            escape = { index, code ->
                // Keep capacity for the remaining characters and the closing quote.
                ensureAdditionalCapacity(str.length - index + UNICODE_ESCAPE_LEN)
                array[size++] = '\\'
                array[size++] = code
                if (code == 'u') {
                    val control = str[index].code
                    array[size++] = '0'
                    array[size++] = '0'
                    array[size++] = HEX_DIGITS[(control ushr HEX_SHIFT) and HEX_MASK]
                    array[size++] = HEX_DIGITS[control and HEX_MASK]
                }
            },
        )
        array[size++] = '"'
    }

    @Suppress("MagicNumber")
    fun writeNull() {
        ensureAdditionalCapacity(NULL_LEN)
        val buf = array
        val p = size
        buf[p] = 'n'
        buf[p + 1] = 'u'
        buf[p + 2] = 'l'
        buf[p + 3] = 'l'
        size = p + NULL_LEN
    }

    @Suppress("MagicNumber")
    fun writeBoolean(value: Boolean) {
        if (value) {
            ensureAdditionalCapacity(TRUE_LEN)
            val buf = array
            val p = size
            buf[p] = 't'
            buf[p + 1] = 'r'
            buf[p + 2] = 'u'
            buf[p + 3] = 'e'
            size = p + TRUE_LEN
        } else {
            ensureAdditionalCapacity(FALSE_LEN)
            val buf = array
            val p = size
            buf[p] = 'f'
            buf[p + 1] = 'a'
            buf[p + 2] = 'l'
            buf[p + 3] = 's'
            buf[p + 4] = 'e'
            size = p + FALSE_LEN
        }
    }

    inline fun write(value: String) {
        val length = value.length
        if (length == 0) return
        ensureAdditionalCapacity(length)
        value.toCharArray(array, size, 0, length)
        size += length
    }

    inline fun write(value: Char) {
        ensureAdditionalCapacity(1)
        array[size++] = value
    }

    inline fun write(value: Int) {
        writeInt(value)
    }

    fun writeInt(value: Int) {
        ensureAdditionalCapacity(MAX_INT_CHARS)
        size = NumberNormalizer.writeIntInto(array, size, value)
    }

    fun writeLong(value: Long) {
        ensureAdditionalCapacity(MAX_LONG_CHARS)
        size = NumberNormalizer.writeLongInto(array, size, value)
    }

    fun writeFloat(value: Float) {
        ensureAdditionalCapacity(MAX_FLOAT_CHARS)
        size = NumberNormalizer.writeFloatInto(array, size, value)
    }

    fun writeDouble(value: Double) {
        ensureAdditionalCapacity(MAX_FLOAT_CHARS)
        size = NumberNormalizer.writeDoubleInto(array, size, value)
    }

    inline fun writeSpace() {
        write(' ')
    }

    inline fun writeDelimiter() {
        write(delimiterChar)
    }

    inline fun writeNewline() {
        write('\n')
        atLineStart = true
    }

    fun writeDash() {
        write('-')
    }

    override fun toString(): String = array.concatToString(0, size)

    private inline fun ensureAdditionalCapacity(expected: Int) {
        val newSize = size + expected
        if (array.size < newSize) {
            array = array.copyOf(newSize.coerceAtLeast(array.size * 2))
        }
    }

    private companion object {
        val SPACES = CharArray(SPACE_CACHE_SIZE) { ' ' }
    }
}
