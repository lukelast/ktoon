package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonEncodingException
import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext

private const val MAX_LINEAR_KEY_SCAN = 8
private const val MAX_SPECULATIVE_COLUMNS = 16
private const val HEX_BASE = 16
private const val HEX_LETTER_OFFSET = 10
private const val UNICODE_HEX_DIGITS = 4
private const val EMPTY_QUOTED_STRING = "\"\""

/**
 * Single-pass RFC-8259 JSON parser that builds [CapturedElement] directly for
 * [com.lukelast.ktoon.Ktoon.encodeJsonToToon] without allocating intermediate `JsonElement` trees
 * or per-row `LinkedHashMap`s.
 *
 * Returns `null` on malformed JSON so the caller can delegate to `Json.parseToJsonElement` and
 * preserve exact `kotlinx.serialization.json` error types and messages. Nesting-depth violations
 * throw [com.lukelast.ktoon.KtoonEncodingException] immediately as containers are entered.
 */
@Suppress("TooManyFunctions", "ReturnCount")
internal class JsonStringParser(
    private val json: String,
    private val config: KtoonConfiguration,
) {
    private val len = json.length
    private val specialTable = StringQuoting.specialTableFor(config.delimiter)
    private var pos = 0

    fun parseRootOrNull(): Any? {
        skipWhitespace()
        if (pos >= len) return null
        val root = parseValue(depth = 0, context = QuotingContext.ROOT_VALUE, expectedNames = null)
        if (root == null) return null
        skipWhitespace()
        return if (pos == len) root else null
    }

    private fun parseValue(
        depth: Int,
        context: QuotingContext,
        expectedNames: List<String>?,
    ): Any? {
        if (pos >= len) return null
        return when (json[pos]) {
            '{' -> parseObject(depth, expectedNames)
            '[' -> parseArray(depth)
            '"' ->
                try {
                    parseQuotedStringToken(context)
                } catch (ignored: KtoonEncodingException) {
                    null // Unpaired surrogate: only an error if the fallback writes this string.
                }
            't' -> if (consumeLiteral(LITERAL_TRUE)) LITERAL_TRUE else null
            'f' -> if (consumeLiteral(LITERAL_FALSE)) LITERAL_FALSE else null
            'n' -> if (consumeLiteral(LITERAL_NULL)) LITERAL_NULL else null
            '-',
            in '0'..'9' -> DecimalLiteral.read(json, pos) { pos = it }
            else -> null
        }
    }

    private fun parseArray(depth: Int): CapturedElement.Array? {
        val nextDepth = depth + 1
        config.checkEncoderNesting(nextDepth)
        pos++ // skip '['
        skipWhitespace()
        if (pos < len && json[pos] == ']') {
            pos++
            return CapturedElement.Array(emptyList())
        }
        val first =
            parseValue(nextDepth, QuotingContext.CAPTURED_VALUE, expectedNames = null)
                ?: return null
        val elements = ArrayList<Any>()
        elements.add(first)
        val expectedNames =
            (first as? CapturedElement.Object)?.names?.takeIf { isPlainKeySchema(it) }
        while (true) {
            skipWhitespace()
            if (pos >= len) return null
            when (json[pos]) {
                ']' -> {
                    pos++
                    return CapturedElement.Array(elements)
                }
                ',' -> {
                    pos++
                    skipWhitespace()
                    val elem =
                        parseValue(nextDepth, QuotingContext.CAPTURED_VALUE, expectedNames)
                            ?: return null
                    elements.add(elem)
                }
                else -> return null
            }
        }
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun parseObject(depth: Int, expectedNames: List<String>?): CapturedElement.Object? {
        val nextDepth = depth + 1
        config.checkEncoderNesting(nextDepth)
        pos++ // skip '{'
        skipWhitespace()
        if (pos < len && json[pos] == '}') {
            pos++
            return CapturedElement.Object(emptyList(), emptyList(), uniqueNames = true)
        }

        if (expectedNames != null && !config.sortFields) {
            return parseObjectWithExpectedNames(nextDepth, expectedNames)
        }

        return parseFields(nextDepth, ObjectFields())
    }

    private fun parseFields(depth: Int, fields: ObjectFields): CapturedElement.Object? {
        var childExpectedNames: List<String>? = null
        var firstChildSeen = false
        while (true) {
            if (pos >= len || json[pos] != '"') return null
            val key = parseRawStringOrNull() ?: return null
            skipWhitespace()
            if (pos >= len || json[pos] != ':') return null
            pos++
            skipWhitespace()
            val value =
                parseValue(depth, QuotingContext.CAPTURED_VALUE, childExpectedNames) ?: return null
            if (!firstChildSeen) {
                firstChildSeen = true
                childExpectedNames =
                    (value as? CapturedElement.Object)?.names?.takeIf { isPlainKeySchema(it) }
            }
            fields.put(key, value)
            skipWhitespace()
            if (pos >= len) return null
            when (json[pos]) {
                '}' -> {
                    pos++
                    return fields.finish(config.sortFields)
                }
                ',' -> {
                    pos++
                    skipWhitespace()
                }
                else -> return null
            }
        }
    }

    /**
     * Fast path for homogeneous rows in JSON arrays and keyed tables: matches each unescaped key
     * slice directly against [expectedNames] without allocating per-row key [String]s, sharing the
     * [expectedNames] reference across rows when the schema aligns.
     */
    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun parseObjectWithExpectedNames(
        depth: Int,
        expectedNames: List<String>,
    ): CapturedElement.Object? {
        val expectedCount = expectedNames.size
        // A wide first row can be followed by many one-field rows. Grow with actual matches.
        val values = ArrayList<Any>(expectedCount.coerceAtMost(MAX_SPECULATIVE_COLUMNS))
        var col = 0
        while (col < expectedCount) {
            if (pos >= len || json[pos] != '"') return null
            if (!consumeMatchingPlainKey(expectedNames[col])) {
                return finishDivergedObject(depth, expectedNames, values, col)
            }
            skipWhitespace()
            if (pos >= len || json[pos] != ':') return null
            pos++
            skipWhitespace()
            val value = parseValue(depth, QuotingContext.CAPTURED_VALUE, null) ?: return null
            values.add(value)
            col++
            skipWhitespace()
            if (pos >= len) return null
            when (json[pos]) {
                '}' -> {
                    pos++
                    val names =
                        if (col == expectedCount) expectedNames else expectedNames.copyPrefix(col)
                    return CapturedElement.Object(names, values, uniqueNames = true)
                }
                ',' -> {
                    pos++
                    skipWhitespace()
                }
                else -> return null
            }
        }
        // More fields than expectedNames: fall into diverged completion.
        return finishDivergedObject(depth, expectedNames, values, col)
    }

    private fun finishDivergedObject(
        depth: Int,
        expectedNames: List<String>,
        values: ArrayList<Any>,
        matchedCount: Int,
    ): CapturedElement.Object? {
        return parseFields(depth, ObjectFields(expectedNames.copyPrefix(matchedCount), values))
    }

    /** Duplicate JSON keys replace the value while preserving the first insertion position. */
    private class ObjectFields(
        private val names: ArrayList<String> = ArrayList(),
        private val values: ArrayList<Any> = ArrayList(),
    ) {
        @Suppress("DoubleMutabilityForCollection") private var index: HashMap<String, Int>? = null

        fun put(key: String, value: Any) {
            val previous =
                if (names.size < MAX_LINEAR_KEY_SCAN) {
                    names.indexOf(key)
                } else {
                    val lookup =
                        index
                            ?: HashMap<String, Int>(hashMapCapacity(names.size)).also {
                                for (i in names.indices) it[names[i]] = i
                                index = it
                            }
                    lookup[key] ?: -1
                }
            if (previous >= 0) {
                values[previous] = value
            } else {
                index?.put(key, names.size)
                names.add(key)
                values.add(value)
            }
        }

        fun finish(sort: Boolean): CapturedElement.Object =
            captureFields(names, values, sort, uniqueNames = true)
    }

    /**
     * Checks whether every key in [names] is non-empty and free of quotes, backslashes, and C0
     * controls so [consumeMatchingPlainKey] can compare slices directly with
     * [String.regionMatches].
     */
    private fun isPlainKeySchema(names: List<String>): Boolean {
        if (names.isEmpty()) return false
        for (k in names.indices) {
            val key = names[k]
            for (i in key.indices) {
                val c = key[i]
                if (c == '"' || c == '\\' || c.code < FIRST_LITERAL_CHAR) return false
            }
        }
        return true
    }

    /**
     * Checks whether the JSON string literal starting at `json[pos] == '"'` equals [expected]
     * (whose characters are pre-verified escape-free by [isPlainKeySchema]); if so, advances [pos]
     * past the closing quote without allocating.
     */
    private fun consumeMatchingPlainKey(expected: String): Boolean {
        val keyLen = expected.length
        val start = pos + 1
        val end = start + keyLen
        if (end >= len || json[end] != '"') return false
        if (!json.regionMatches(start, expected, 0, keyLen)) return false
        pos = end + 1
        return true
    }

    @Suppress("CyclomaticComplexMethod")
    private fun parseQuotedStringToken(context: QuotingContext): String? {
        val s = json
        val start = pos + 1
        if (start < len && s[start] == '"') {
            pos = start + 1
            return EMPTY_QUOTED_STRING
        }
        val table = specialTable
        var needsQuote = false
        var i = start
        while (i < len) {
            val c = s[i]
            val code = c.code
            if (code < ASCII_TABLE_SIZE) {
                if (c == '"') {
                    pos = i + 1
                    val raw = s.substring(start, i)
                    return StringQuoting.quoteIfNeeded(
                        raw,
                        context,
                        table,
                        plainContent = !needsQuote,
                    )
                }
                if (c == '\\') {
                    val unescaped = parseEscapedStringOrNull(start, i) ?: return null
                    return StringQuoting.quoteIfNeeded(unescaped, context, table)
                }
                if (code < FIRST_LITERAL_CHAR) return null
                if (table[code] != 0.toByte()) needsQuote = true
            } else if ((code and SURROGATE_MASK) == SURROGATE_TAG) {
                needsQuote = true
            }
            i++
        }
        return null
    }

    private fun parseRawStringOrNull(): String? {
        val start = pos + 1
        var i = start
        while (i < len) {
            val c = json[i]
            if (c == '"') {
                pos = i + 1
                return json.substring(start, i)
            }
            if (c == '\\') return parseEscapedStringOrNull(start, i)
            if (c.code < FIRST_LITERAL_CHAR) return null
            i++
        }
        return null
    }

    @Suppress("CyclomaticComplexMethod")
    private fun parseEscapedStringOrNull(start: Int, firstBackslash: Int): String? {
        val sb = StringBuilder()
        sb.append(json, start, firstBackslash)
        var i = firstBackslash
        while (i < len) {
            val c = json[i]
            if (c == '"') {
                pos = i + 1
                return sb.toString()
            }
            if (c.code < FIRST_LITERAL_CHAR) return null
            if (c == '\\') {
                i++
                if (i >= len) return null
                val escaped =
                    when (json[i]) {
                        '"' -> '"'
                        '\\' -> '\\'
                        '/' -> '/'
                        'b' -> '\b'
                        'f' -> '\u000C'
                        'n' -> '\n'
                        'r' -> '\r'
                        't' -> '\t'
                        'u' -> {
                            val code = parseHex4(i + 1)
                            if (code < 0) return null
                            i += UNICODE_HEX_DIGITS
                            code.toChar()
                        }
                        else -> return null
                    }
                sb.append(escaped)
            } else {
                sb.append(c)
            }
            i++
        }
        return null
    }

    private fun parseHex4(start: Int): Int {
        if (start + UNICODE_HEX_DIGITS > len) return -1
        var value = 0
        for (i in 0 until UNICODE_HEX_DIGITS) {
            val c = json[start + i]
            val digit =
                when (c) {
                    in '0'..'9' -> c.code - '0'.code
                    in 'a'..'f' -> c.code - 'a'.code + HEX_LETTER_OFFSET
                    in 'A'..'F' -> c.code - 'A'.code + HEX_LETTER_OFFSET
                    else -> return -1
                }
            value = value * HEX_BASE + digit
        }
        return value
    }

    private fun consumeLiteral(expected: String): Boolean {
        val literalLen = expected.length
        if (pos + literalLen > len) return false
        for (i in 1 until literalLen) {
            if (json[pos + i] != expected[i]) return false
        }
        pos += literalLen
        return true
    }

    private fun skipWhitespace() {
        val s = json
        var i = pos
        if (i < len && s[i] > ' ') return
        while (i < len) {
            when (s[i]) {
                ' ',
                '\n',
                '\r',
                '\t' -> i++
                else -> break
            }
        }
        pos = i
    }
}
