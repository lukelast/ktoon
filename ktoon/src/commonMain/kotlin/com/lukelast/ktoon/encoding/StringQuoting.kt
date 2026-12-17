package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration.Delimiter
import com.lukelast.ktoon.KtoonEncodingException
import com.lukelast.ktoon.util.isAsciiDigit
import com.lukelast.ktoon.util.isAsciiLetter
import com.lukelast.ktoon.util.toCodePointLabel

/** First character allowed to appear literally; C0 controls below it always require quoting. */
internal const val FIRST_LITERAL_CHAR = 0x20

/** Size of the ASCII lookup tables. */
internal const val ASCII_TABLE_SIZE = 128

/** A leading U+FEFF is a document's byte-order mark, never content (§12). */
internal const val BYTE_ORDER_MARK = '\uFEFF'

/** Mask and tag isolating the UTF-16 surrogate block U+D800..U+DFFF in one bitwise op. */
internal const val SURROGATE_MASK = 0xF800
internal const val SURROGATE_TAG = 0xD800
internal const val LOW_SURROGATE_START = 0xDC00

/** Hex digits for `\u00XX` control-character escapes (§7.1). */
internal const val HEX_DIGITS = "0123456789abcdef"

/** §7.2: values spelled as one of these must be quoted so they do not decode as non-strings. */
internal const val LITERAL_TRUE = "true"
internal const val LITERAL_NULL = "null"
internal const val LITERAL_FALSE = "false"

/** Sentinel indicating the string does not require quoting. */
internal const val NO_QUOTING_NEEDED = -1

private const val UNROLL_STEP = 4
private const val UNROLL_TAIL = UNROLL_STEP - 1

/**
 * Decides when a string needs quotes and escapes it for encoding (§7). For the inverse, see
 * [com.lukelast.ktoon.decoding.unquote].
 */
@Suppress("TooManyFunctions")
internal object StringQuoting {

    enum class QuotingContext {
        OBJECT_KEY,
        OBJECT_VALUE,

        /** A value captured before its final position (field, cell or array element) is known. */
        CAPTURED_VALUE,

        /** A primitive that is the whole document, where the first character starts the file. */
        ROOT_VALUE,
    }

    // 0 = valid bare key char, 1 = invalid (allows branchless OR across 4 chars).
    private val NON_BARE_KEY_START =
        ByteArray(ASCII_TABLE_SIZE) { i ->
            val c = i.toChar()
            if (c.isAsciiLetter() || c == '_') 0 else 1
        }

    private val NON_BARE_KEY_PART =
        ByteArray(ASCII_TABLE_SIZE) { i ->
            val c = i.toChar()
            if (NON_BARE_KEY_START[i] == 0.toByte() || c.isAsciiDigit() || c == '.') 0 else 1
        }

    // 0 = safe literal in values, 1 = requires quoting (controls < 0x20, syntax chars, delimiter).
    private val SPECIAL_BASE =
        ByteArray(ASCII_TABLE_SIZE).apply {
            for (i in 0 until FIRST_LITERAL_CHAR) this[i] = 1
            this['"'.code] = 1
            this['\\'.code] = 1
            this[':'.code] = 1
            this['['.code] = 1
            this[']'.code] = 1
            this['{'.code] = 1
            this['}'.code] = 1
        }

    private val SPECIAL_COMMA = SPECIAL_BASE.copyOf().apply { this[','.code] = 1 }

    private val SPECIAL_PIPE = SPECIAL_BASE.copyOf().apply { this['|'.code] = 1 }

    internal fun specialTableFor(delimiter: Delimiter): ByteArray =
        when (delimiter) {
            Delimiter.COMMA -> SPECIAL_COMMA
            Delimiter.PIPE -> SPECIAL_PIPE
            Delimiter.TAB -> SPECIAL_BASE // Tab is already a control character.
        }

    internal fun throwUnpairedSurrogate(c: Char): Nothing {
        throw KtoonEncodingException(
            "Unpaired surrogate ${c.toCodePointLabel()} cannot be encoded to TOON",
        )
    }

    /**
     * Validates that `str[startIndex until str.length]` contains no unpaired UTF-16 surrogates,
     * assuming `startIndex == 0` or `str[startIndex - 1]` is not a high surrogate.
     */
    private fun validateSurrogatesFrom(str: String, startIndex: Int) {
        val len = str.length
        var i = startIndex
        while (i < len) {
            val code = str[i].code
            if ((code and SURROGATE_MASK) == SURROGATE_TAG) {
                validateHighSurrogatePair(str, i, len, str[i], code)
                i++
            }
            i++
        }
    }

    fun needsQuoting(str: String, context: QuotingContext): Boolean {
        val prefix =
            if (context == QuotingContext.OBJECT_KEY) scanKeySafePrefix(str)
            else scanValueSafePrefix(str, context, SPECIAL_COMMA)
        if (prefix == NO_QUOTING_NEEDED) return false
        validateSurrogatesFrom(str, prefix)
        return true
    }

    /** Streams a raw key directly into [writer], quoting and escaping in one pass when needed. */
    fun writeKeyTo(writer: ToonWriter, key: String) {
        val prefix = scanKeySafePrefix(key)
        if (prefix == NO_QUOTING_NEEDED) {
            writer.write(key)
        } else {
            writer.writeEscapedQuoted(key, prefix)
        }
    }

    fun quoteIfNeeded(
        str: String,
        context: QuotingContext,
        specialTable: ByteArray,
        plainContent: Boolean = false,
    ): String {
        val prefix = scanValueSafePrefix(str, context, specialTable, plainContent)
        return if (prefix == NO_QUOTING_NEEDED) str else escapeQuotedToString(str, prefix)
    }

    /**
     * Checks §7.3 bare-key eligibility `^[A-Za-z_][A-Za-z0-9_.]*$`.
     *
     * Returns [NO_QUOTING_NEEDED] when [str] is a valid bare key (which is purely ASCII and thus
     * already guaranteed surrogate-free), or the length of the verified ASCII prefix before the
     * first non-bare character.
     */
    @Suppress("ReturnCount")
    internal fun scanKeySafePrefix(str: String): Int {
        val len = str.length
        if (len == 0) return 0
        val firstCode = str[0].code
        if (firstCode >= ASCII_TABLE_SIZE || NON_BARE_KEY_START[firstCode] != 0.toByte()) return 0
        val partTable = NON_BARE_KEY_PART
        var i = 1
        val limit4 = len - UNROLL_TAIL
        while (i < limit4) {
            val c0 = str[i].code
            val c1 = str[i + 1].code
            val c2 = str[i + 2].code
            val c3 = str[i + 3].code
            val ok =
                (c0 or c1 or c2 or c3) < ASCII_TABLE_SIZE &&
                    (partTable[c0].toInt() or
                        partTable[c1].toInt() or
                        partTable[c2].toInt() or
                        partTable[c3].toInt()) == 0
            if (!ok) break
            i += UNROLL_STEP
        }
        while (i < len) {
            val code = str[i].code
            if (code >= ASCII_TABLE_SIZE || partTable[code] != 0.toByte()) return i
            i++
        }
        return NO_QUOTING_NEEDED
    }

    /**
     * Single-pass value quoting check fused with UTF-16 surrogate validation.
     *
     * Returns [NO_QUOTING_NEEDED] when [str] needs no quotes (having already validated every
     * surrogate in [str]). Otherwise returns a `safePrefixLen >= 0` such that `str[0 until
     * safePrefixLen]` contains neither escapable characters nor unpaired surrogates.
     */
    @Suppress("ReturnCount", "CyclomaticComplexMethod", "NOTHING_TO_INLINE")
    internal inline fun scanValueSafePrefix(
        str: String,
        context: QuotingContext,
        specialTable: ByteArray,
        plainContent: Boolean = false,
    ): Int {
        val len = str.length
        if (len == 0) return 0
        val first = str[0]
        if (first <= ' ' || first == '-' || first == '#') return 0
        if (context == QuotingContext.ROOT_VALUE && first == BYTE_ORDER_MARK) return 0
        val last = str[len - 1]
        if (last <= ' ') return 0
        if (len == LITERAL_TRUE.length && (str == LITERAL_TRUE || str == LITERAL_NULL)) return len
        if (len == LITERAL_FALSE.length && str == LITERAL_FALSE) return len
        if ((first.isAsciiDigit() || first == '+') && last.isAsciiDigit()) {
            return scanNumericCandidate(str, specialTable)
        }
        // The JSON parser already checked for special characters and surrogates while
        // looking for the closing quote. Only the token-level rules above still apply.
        return if (plainContent) NO_QUOTING_NEEDED else scanPlainValueFast(str, specialTable)
    }

    /** Unrolled 4-char ASCII scan for standard TOON delimiters (comma, pipe, tab). */
    @Suppress("ReturnCount")
    internal fun scanPlainValueFast(str: String, specialTable: ByteArray): Int {
        val len = str.length
        var i = 0
        val limit4 = len - UNROLL_TAIL
        while (i < limit4) {
            val c0 = str[i].code
            val c1 = str[i + 1].code
            val c2 = str[i + 2].code
            val c3 = str[i + 3].code
            val ok =
                (c0 or c1 or c2 or c3) < ASCII_TABLE_SIZE &&
                    (specialTable[c0].toInt() or
                        specialTable[c1].toInt() or
                        specialTable[c2].toInt() or
                        specialTable[c3].toInt()) == 0
            if (!ok) break
            i += UNROLL_STEP
        }
        while (i < len) {
            val c = str[i]
            val code = c.code
            if (code < ASCII_TABLE_SIZE) {
                if (specialTable[code] != 0.toByte()) return i
            } else if ((code and SURROGATE_MASK) == SURROGATE_TAG) {
                validateHighSurrogatePair(str, i, len, c, code)
                i++
            }
            i++
        }
        return NO_QUOTING_NEEDED
    }

    /** Single-pass scan for strings whose endpoints could satisfy the §7.2 numeric-like pattern. */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    internal fun scanNumericCandidate(
        str: String,
        specialTable: ByteArray,
    ): Int {
        val len = str.length
        var couldBeNumericLike = true
        var seenDot = false
        var seenExp = false
        var seenDigitInPart = false
        var i = 0
        while (i < len) {
            val c = str[i]
            val code = c.code
            if (code >= ASCII_TABLE_SIZE) {
                couldBeNumericLike = false
                if ((code and SURROGATE_MASK) == SURROGATE_TAG) {
                    validateHighSurrogatePair(str, i, len, c, code)
                    i++
                }
                i++
                continue
            }
            if (specialTable[code] != 0.toByte()) return i
            if (couldBeNumericLike) {
                when {
                    c.isAsciiDigit() -> seenDigitInPart = true
                    c == '.' -> {
                        if (seenDot || seenExp || !seenDigitInPart) couldBeNumericLike = false
                        seenDot = true
                        seenDigitInPart = false
                    }
                    c == 'e' || c == 'E' -> {
                        if (seenExp || !seenDigitInPart) couldBeNumericLike = false
                        seenExp = true
                        seenDigitInPart = false
                    }
                    c == '+' || c == '-' -> {
                        val afterExp = i > 0 && (str[i - 1] == 'e' || str[i - 1] == 'E')
                        if (i != 0 && !(seenExp && afterExp)) couldBeNumericLike = false
                    }
                    else -> couldBeNumericLike = false
                }
            }
            i++
        }
        return if (couldBeNumericLike) len else NO_QUOTING_NEEDED
    }

    private fun validateHighSurrogatePair(str: String, i: Int, len: Int, c: Char, code: Int) {
        if (code >= LOW_SURROGATE_START || i + 1 >= len || !str[i + 1].isLowSurrogate()) {
            throwUnpairedSurrogate(c)
        }
    }

    /** Copy safe runs between escapes, validating the unscanned suffix exactly once. */
    internal inline fun escapeContent(
        str: String,
        safePrefixLen: Int,
        copy: (start: Int, end: Int) -> Unit,
        escape: (index: Int, code: Char) -> Unit,
    ) {
        var chunkStart = 0
        var i = safePrefixLen
        while (i < str.length) {
            val c = str[i]
            if (c.code < FIRST_LITERAL_CHAR || c == '"' || c == '\\') {
                if (i > chunkStart) copy(chunkStart, i)
                val code =
                    when (c) {
                        '\\',
                        '"' -> c
                        '\n' -> 'n'
                        '\r' -> 'r'
                        '\t' -> 't'
                        else -> 'u'
                    }
                escape(i, code)
                chunkStart = i + 1
            } else if ((c.code and SURROGATE_MASK) == SURROGATE_TAG) {
                validateHighSurrogatePair(str, i, str.length, c, c.code)
                i++
            }
            i++
        }
        if (str.length > chunkStart) copy(chunkStart, str.length)
    }

    @Suppress("MagicNumber")
    private fun escapeQuotedToString(str: String, safePrefixLen: Int): String =
        buildString(str.length + 2) {
            append('"')
            escapeContent(
                str,
                safePrefixLen,
                copy = { start, end -> append(str, start, end) },
                escape = { index, code ->
                    append('\\')
                    append(code)
                    if (code == 'u') {
                        val control = str[index].code
                        append("00")
                        append(HEX_DIGITS[(control ushr 4) and 0xF])
                        append(HEX_DIGITS[control and 0xF])
                    }
                },
            )
            append('"')
        }
}
