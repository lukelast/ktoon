package com.lukelast.ktoon.decoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonParsingException
import com.lukelast.ktoon.KtoonValidationException

/**
 * Parser for TOON tokens that builds a logical value structure.
 *
 * Converts the flat token stream from ToonLexer into a nested structure of ToonValue objects that
 * can be consumed by the decoder.
 *
 * Handles:
 * - Object structures (nested key-value pairs)
 * - Arrays in inline, tabular, and list form; keyed tabular objects (§9.5)
 * - Nested field groups (§9.3)
 * - Primitive values under the normative number grammar (§4)
 * - Structural validation and non-strict recoveries (§14)
 */
@Suppress("LargeClass", "TooManyFunctions")
internal class ToonParser(private val tokens: List<Token>, private val config: KtoonConfiguration) {
    private var position = 0

    private var insideHeaderSpan = false

    /** Look past blanks without assigning them to a scope until the next line is consumed. */
    private var nextIndex = nextContentIndex()

    private fun nextContentIndex(): Int {
        var index = position
        while (index < tokens.size && tokens[index].content.isEmpty()) index++
        return index
    }

    private fun peek(): Token? = tokens.getOrNull(nextIndex)

    private fun takeLine(depth: Int): Token {
        val token = tokens[nextIndex]
        if (token.depth != depth) {
            throw KtoonValidationException(
                "Invalid indentation: expected depth $depth, got ${token.depth}",
                token.line,
            )
        }
        if (config.strictMode && insideHeaderSpan && position != nextIndex) {
            throw KtoonValidationException(
                "Blank lines are not allowed within an array or keyed header span in strict mode",
                tokens[position].line,
            )
        }
        position = nextIndex + 1
        nextIndex = nextContentIndex()
        return token
    }

    /**
     * §14.4: only the first child can establish a deeper content depth. Subsequent lines must match
     * it until the scope ends at or above the opener.
     */
    private fun childDepth(parent: Int): Int {
        val expected = parent + 1
        if (config.strictMode) return expected
        return maxOf(expected, peek()?.depth ?: expected)
    }

    /**
     * Number of container values currently being read. SPEC §15 lets a decoder impose a documented
     * nesting limit and report exceeding it, rather than recursing until the host stack is gone.
     */
    private var nestingDepth = 0

    /**
     * Reads one nested container, refusing input deeper than [KtoonConfiguration.maxNestingDepth].
     */
    private inline fun <T> withNesting(line: Int, block: () -> T): T {
        if (nestingDepth >= config.maxNestingDepth) {
            throw KtoonParsingException(
                "Maximum nesting depth of ${config.maxNestingDepth} exceeded",
                line,
            )
        }
        nestingDepth++
        return try {
            block()
        } finally {
            nestingDepth--
        }
    }

    /**
     * §14.1: a declared count must match the actual count in strict mode (never truncates). The
     * message quotes the header's own length text, so a declaration beyond the host's number range
     * is reported as the document wrote it.
     */
    private fun validateCount(header: LineValue.Header, actual: Int, line: Int) {
        if (config.strictMode && header.lengthText.toIntOrNull() != actual) {
            throw KtoonValidationException(
                "Array length mismatch: declared ${header.lengthText}, found $actual",
                line,
            )
        }
    }

    fun readRoot(): ToonValue {
        if (peek() == null) return readEmptyObject(line = 1)
        val first = takeLine(0)
        val result = readValue(first, first.content, isItem = false)
        peek()?.let { throw KtoonParsingException("Unexpected content after root value", it.line) }
        return result
    }

    /** A root or list item can be a scalar, a keyless header, or an object's first field. */
    private fun readValue(token: Token, content: String, isItem: Boolean): ToonValue {
        val value = ToonLineLexer(config, token.line).classify(content)
        return when {
            value is LineValue.Scalar -> readScalar(value.content, token.line)
            value is LineValue.Header && value.key.isEmpty() -> {
                if (isItem && value.fields != null) {
                    throw KtoonParsingException(
                        "Keyless fields-bearing header as list item",
                        token.line,
                    )
                }
                readHeader(value, token.depth, token.line)
            }
            // §10: the field on the marker line already occupies the object's field depth.
            else -> readObject(if (isItem) token.depth + 1 else token.depth, value, token.line)
        }
    }

    private fun readScalar(content: String, line: Int): ToonValue =
        if (content == "[]") withNesting(line) { ToonValue.Array(emptyList()) }
        else parsePrimitive(content, line)

    private fun readEmptyObject(line: Int): ToonValue.Object =
        withNesting(line) { ToonValue.Object(emptyMap()) }

    private fun readObject(depth: Int, first: LineValue, line: Int): ToonValue.Object =
        withNesting(line) {
            val properties = mutableMapOf<String, ToonValue>()
            readField(properties, first, depth, line)
            while ((peek()?.depth ?: -1) >= depth) {
                val token = takeLine(depth)
                val field = ToonLineLexer(config, token.line).classify(token.content)
                readField(properties, field, depth, token.line)
            }
            ToonValue.Object(properties)
        }

    private fun readField(
        properties: MutableMap<String, ToonValue>,
        field: LineValue,
        depth: Int,
        line: Int,
    ) {
        when (field) {
            is LineValue.Scalar ->
                throw KtoonParsingException("Misplaced scalar line (missing colon?)", line)
            is LineValue.Key -> {
                val key = unquote(field.name, line)
                val value =
                    if (field.inlineValue.isEmpty()) readNestedObject(depth, line)
                    else readScalar(field.inlineValue, line)
                insertProperty(properties, key, value, line)
            }
            is LineValue.Header -> {
                if (field.key.isEmpty()) {
                    throw KtoonParsingException(
                        "Array header without a key in object field position",
                        line,
                    )
                }
                val key = unquote(field.key, line)
                insertProperty(properties, key, readHeader(field, depth, line), line)
            }
        }
    }

    private fun readNestedObject(parent: Int, line: Int): ToonValue.Object {
        if ((peek()?.depth ?: -1) <= parent) return readEmptyObject(line)
        val token = takeLine(childDepth(parent))
        val first = ToonLineLexer(config, token.line).classify(token.content)
        return readObject(token.depth, first, token.line)
    }

    private fun insertProperty(
        properties: MutableMap<String, ToonValue>,
        key: String,
        value: ToonValue,
        line: Int,
    ) {
        // §14.3: duplicate sibling keys error in strict mode; last-write-wins in non-strict mode.
        // The surviving entry keeps the key's first document position (plain put on an
        // insertion-ordered map), matching the reference implementation — §2's equality rule
        // makes key order observable, so the position is part of conformance.
        if (config.strictMode && properties.containsKey(key)) {
            throw KtoonValidationException.duplicateKey(key, line)
        }
        properties[key] = value
    }

    private fun readHeader(header: LineValue.Header, depth: Int, line: Int): ToonValue =
        withNesting(line) {
            val delimiter = header.delimiter.char
            val fields = header.fields
            when {
                fields != null -> readTable(header, fields, depth, line)
                header.inlineValue.isNotEmpty() -> {
                    val values = parseCells(header.inlineValue, delimiter, line)
                    validateCount(header, values.size, line)
                    ToonValue.Array(values)
                }
                else -> {
                    val items = mutableListOf<ToonValue>()
                    readLines(header, depth, line) { items.add(readListItem(it)) }
                    ToonValue.Array(items)
                }
            }
        }

    private fun readTable(
        header: LineValue.Header,
        fields: List<FieldNode>,
        depth: Int,
        line: Int,
    ): ToonValue {
        val delimiter = header.delimiter.char
        validateFieldNames(fields, line)
        val width = leafFieldCount(fields)
        return if (header.keyed) {
            val properties = mutableMapOf<String, ToonValue>()
            readLines(header, depth, line) { row ->
                val colon = findUnquoted(row.content, ':')
                if (colon == -1) {
                    throw KtoonParsingException(
                        "Entry row without a colon in keyed scope",
                        row.line,
                    )
                }
                val key = unquote(row.content.substring(0, colon).trimSpaces(), row.line)
                val content = row.content.substring(colon + 1).trimSpaces()
                val value = parseRowObject(content, fields, width, delimiter, row.line)
                insertProperty(properties, key, value, row.line)
            }
            ToonValue.Object(properties)
        } else {
            val rows = mutableListOf<ToonValue>()
            readLines(header, depth, line) { row ->
                if (!isRowLine(row.content, delimiter)) {
                    throw KtoonParsingException("Expected a tabular row", row.line)
                }
                rows.add(parseRowObject(row.content, fields, width, delimiter, row.line))
            }
            ToonValue.Array(rows)
        }
    }

    /** A header span starts at its first content line and includes every nested scope (§12). */
    private inline fun readLines(
        header: LineValue.Header,
        parent: Int,
        line: Int,
        read: (Token) -> Unit,
    ) {
        val depth = childDepth(parent)
        val enclosingSpan = insideHeaderSpan
        var count = 0
        while ((peek()?.depth ?: -1) > parent) {
            val token = takeLine(depth)
            insideHeaderSpan = true
            read(token)
            count++
        }
        insideHeaderSpan = enclosingSpan
        validateCount(header, count, line)
    }

    private fun readListItem(token: Token): ToonValue {
        if (token.content == "-") return readEmptyObject(token.line)
        if (!token.content.startsWith("- ")) {
            throw KtoonParsingException("Expected a list item", token.line)
        }
        return readValue(token, token.content.drop(1).trimStart(' '), isItem = true)
    }

    private fun parseCells(content: String, delimiter: Char, line: Int): List<ToonValue> =
        splitRespectingQuotes(content, delimiter).map { parsePrimitive(it.trimSpaces(), line) }

    /**
     * §9.3: a line at row depth with no unquoted colon is a row; when it has one, it is a row only
     * if the first unquoted delimiter precedes that colon.
     */
    private fun isRowLine(rawContent: String, delimiter: Char): Boolean {
        val colonPos = findUnquoted(rawContent, ':')
        if (colonPos == -1) return true
        val delimPos = findUnquoted(rawContent, delimiter)
        return delimPos != -1 && delimPos < colonPos
    }

    /** Decodes one row of cells against the header's field list (§9.3). */
    private fun parseRowObject(
        content: String,
        fields: List<FieldNode>,
        leafCount: Int,
        delimiter: Char,
        line: Int,
    ): ToonValue.Object {
        // A bare entry key has no cells (§9.5).
        val cells = if (content.isEmpty()) emptyList() else parseCells(content, delimiter, line)
        if (cells.size != leafCount) {
            throw KtoonValidationException(
                "Row has ${cells.size} cells, expected $leafCount",
                line,
            )
        }

        val cursor = intArrayOf(0)
        return buildRowObject(fields, cells, cursor, line)
    }

    /** Maps cells to leaf fields depth-first, materializing nested field groups (§9.3). */
    private fun buildRowObject(
        fields: List<FieldNode>,
        cells: List<ToonValue>,
        cursor: IntArray,
        line: Int,
    ): ToonValue.Object =
        withNesting(line) {
            val properties = mutableMapOf<String, ToonValue>()
            for ((name1, group) in fields) {
                val name = unquote(name1, line)
                val value =
                    if (group == null) {
                        cells[cursor[0]++]
                    } else {
                        buildRowObject(group, cells, cursor, line)
                    }
                // Strict mode rejects duplicate fields in the header. In non-strict mode the
                // last value wins while the key keeps its first position (§9.3).
                properties[name] = value
            }
            ToonValue.Object(properties)
        }

    /** §9.3/§14.2: repeated field names within one field list are a strict-mode header defect. */
    private fun validateFieldNames(fields: List<FieldNode>, line: Int) {
        val seen = mutableSetOf<String>()
        for ((name1, group) in fields) {
            val name = unquote(name1, line)
            if (config.strictMode && !seen.add(name)) {
                throw KtoonValidationException("Duplicate field name: '$name'", line)
            }
            if (group != null) validateFieldNames(group, line)
        }
    }

    /** Parses a primitive value from a string. */
    @Suppress("ReturnCount")
    private fun parsePrimitive(content: String, line: Int): ToonValue {
        // Check if value is quoted (§7.4 - quoting disambiguates type)
        val isQuoted = content.startsWith('"')

        // Unquote if quoted
        val unquoted = unquote(content, line)

        // If originally quoted, return as string (prevents parsing "42" as number, etc.)
        if (isQuoted) {
            return ToonValue.String(unquoted)
        }

        // Check for null
        if (unquoted == "null") {
            return ToonValue.Null
        }

        // Check for boolean
        if (unquoted == "true") {
            return ToonValue.Boolean(true)
        }
        if (unquoted == "false") {
            return ToonValue.Boolean(false)
        }

        // Try to parse as number under the normative grammar (§4)
        val numberValue = tryParseNumber(unquoted)
        if (numberValue != null) {
            return numberValue
        }

        // Default to string
        return ToonValue.String(unquoted)
    }

    /** Tries to parse a string as a number. Returns null if not a valid number token. */
    @Suppress("ReturnCount")
    private fun tryParseNumber(str: String): ToonValue? {
        if (!matchesNumberGrammar(str)) return null

        // Whole numbers are classified from the digits, so a literal is only an Int or a Long when
        // it is exactly one; 9223372036854775808 must not become Long.MAX_VALUE (§4).
        val integral = exactIntegralValue(str)
        if (integral != null) {
            return if (integral in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                ToonValue.Number(integral.toInt(), str)
            } else {
                ToonValue.Number(integral, str)
            }
        }

        val doubleValue = parseDecimalDouble(str)
        if (doubleValue != null && doubleValue.isFinite()) {
            return ToonValue.Number(doubleValue, str)
        }

        // Out-of-domain (e.g. overflowing exponent): documented policy is to decode as string
        return null
    }
}

/** Represents a parsed TOON value. */
internal sealed interface ToonValue {
    /** Null value */
    object Null : ToonValue

    /** Boolean value */
    data class Boolean(val value: kotlin.Boolean) : ToonValue

    /**
     * Numeric value.
     *
     * @property value the host representation (Int, Long, or Double), which may be an approximation
     *   of a literal that needs more precision than the host type carries
     * @property lexeme the accepted source token, which carries the exact value (§4)
     */
    data class Number(val value: kotlin.Number, val lexeme: kotlin.String) : ToonValue

    /** String value */
    data class String(val value: kotlin.String) : ToonValue

    /** Object (map of key-value pairs) */
    data class Object(val properties: Map<kotlin.String, ToonValue>) : ToonValue

    /** Array (list of values) */
    data class Array(val elements: List<ToonValue>) : ToonValue
}
