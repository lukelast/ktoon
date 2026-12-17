package com.lukelast.ktoon.decoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonParsingException
import com.lukelast.ktoon.KtoonValidationException

/**
 * Parser for prepared TOON lines that builds a logical value structure.
 *
 * Converts the flat list of lines from ToonLinePreprocessor into a nested structure of ToonValue
 * objects that can be consumed by the decoder.
 *
 * Handles:
 * - Object structures (nested key-value pairs)
 * - Arrays in inline, tabular, and list form; keyed tabular objects (§9.5)
 * - Nested field groups (§9.3)
 * - Primitive values under the normative number grammar (§4)
 * - Structural validation and non-strict recoveries (§14)
 */
@Suppress("LargeClass", "TooManyFunctions")
internal class ToonParser(
    private val lines: List<PreparedLine>,
    private val config: KtoonConfiguration,
) {
    private var firstUnconsumedIndex = 0

    private var insideHeaderSpan = false

    /** Look past blanks without assigning them to a scope until the next line is consumed. */
    private var nextNonBlankIndex = findNextNonBlankIndex()

    private fun findNextNonBlankIndex(): Int {
        var index = firstUnconsumedIndex
        while (index < lines.size && lines[index].content.isEmpty()) index++
        return index
    }

    private fun peek(): PreparedLine? = lines.getOrNull(nextNonBlankIndex)

    private fun takeLine(depth: Int): PreparedLine {
        val line = lines[nextNonBlankIndex]
        if (line.depth != depth) {
            throw KtoonValidationException(
                "Invalid indentation: expected depth $depth, got ${line.depth}",
                line.lineNumber,
            )
        }
        if (config.strictMode && insideHeaderSpan && firstUnconsumedIndex != nextNonBlankIndex) {
            throw KtoonValidationException(
                "Blank lines are not allowed within an array or keyed header span in strict mode",
                lines[firstUnconsumedIndex].lineNumber,
            )
        }
        firstUnconsumedIndex = nextNonBlankIndex + 1
        nextNonBlankIndex = findNextNonBlankIndex()
        return line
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
    private inline fun <T> withNesting(lineNumber: Int, block: () -> T): T {
        if (nestingDepth >= config.maxNestingDepth) {
            throw KtoonParsingException(
                "Maximum nesting depth of ${config.maxNestingDepth} exceeded",
                lineNumber,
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
    private fun validateCount(header: LineClassification.Header, actual: Int, lineNumber: Int) {
        if (config.strictMode && header.lengthText.toIntOrNull() != actual) {
            val countName = if (header.keyed) "Entry count" else "Array length"
            throw KtoonValidationException(
                "$countName mismatch: declared ${header.lengthText}, found $actual",
                lineNumber,
            )
        }
    }

    fun readRoot(): ToonValue {
        if (peek() == null) return readEmptyObject(lineNumber = 1)
        val first = takeLine(0)
        val result = readValue(first, first.content, isItem = false)
        peek()?.let {
            throw KtoonParsingException("Unexpected content after root value", it.lineNumber)
        }
        return result
    }

    /** A root or list item can be a scalar, a keyless header, or an object's first field. */
    private fun readValue(line: PreparedLine, content: String, isItem: Boolean): ToonValue {
        val classification = ToonLineLexer(config, line.lineNumber).classify(content)
        return when {
            classification is LineClassification.Scalar ->
                readPrimitiveOrEmptyArray(classification.content, line.lineNumber)
            classification is LineClassification.Header && classification.keyToken.isEmpty() -> {
                if (isItem && classification.fields != null) {
                    throw KtoonParsingException(
                        "Keyless fields-bearing header as list item",
                        line.lineNumber,
                    )
                }
                readValueFromHeader(classification, line.depth, line.lineNumber)
            }
            // §10: the field on the marker line already occupies the object's field depth.
            else ->
                readObject(
                    if (isItem) line.depth + 1 else line.depth,
                    classification,
                    line.lineNumber,
                )
        }
    }

    private fun readPrimitiveOrEmptyArray(content: String, lineNumber: Int): ToonValue =
        if (content == "[]") withNesting(lineNumber) { ToonValue.Array(emptyList()) }
        else parsePrimitive(content, lineNumber)

    private fun readEmptyObject(lineNumber: Int): ToonValue.Object =
        withNesting(lineNumber) { ToonValue.Object(emptyMap()) }

    private fun readObject(
        depth: Int,
        first: LineClassification,
        lineNumber: Int,
    ): ToonValue.Object =
        withNesting(lineNumber) {
            val properties = mutableMapOf<String, ToonValue>()
            readField(properties, first, depth, lineNumber)
            while ((peek()?.depth ?: -1) >= depth) {
                val line = takeLine(depth)
                val field = ToonLineLexer(config, line.lineNumber).classify(line.content)
                readField(properties, field, depth, line.lineNumber)
            }
            ToonValue.Object(properties)
        }

    private fun readField(
        properties: MutableMap<String, ToonValue>,
        field: LineClassification,
        depth: Int,
        lineNumber: Int,
    ) {
        when (field) {
            is LineClassification.Scalar ->
                throw KtoonParsingException("Misplaced scalar line (missing colon?)", lineNumber)
            is LineClassification.KeyValue -> {
                val key = unquote(field.keyToken, lineNumber)
                val value =
                    if (field.inlineValueText.isEmpty()) readNestedObject(depth, lineNumber)
                    else readPrimitiveOrEmptyArray(field.inlineValueText, lineNumber)
                insertProperty(properties, key, value, lineNumber)
            }
            is LineClassification.Header -> {
                if (field.keyToken.isEmpty()) {
                    throw KtoonParsingException(
                        "Header without a key in object field position",
                        lineNumber,
                    )
                }
                val key = unquote(field.keyToken, lineNumber)
                insertProperty(
                    properties,
                    key,
                    readValueFromHeader(field, depth, lineNumber),
                    lineNumber,
                )
            }
        }
    }

    private fun readNestedObject(parent: Int, lineNumber: Int): ToonValue.Object {
        if ((peek()?.depth ?: -1) <= parent) return readEmptyObject(lineNumber)
        val line = takeLine(childDepth(parent))
        val first = ToonLineLexer(config, line.lineNumber).classify(line.content)
        return readObject(line.depth, first, line.lineNumber)
    }

    private fun insertProperty(
        properties: MutableMap<String, ToonValue>,
        key: String,
        value: ToonValue,
        lineNumber: Int,
    ) {
        // §14.3: duplicate sibling keys error in strict mode; last-write-wins in non-strict mode.
        // The surviving entry keeps the key's first document position (plain put on an
        // insertion-ordered map), matching the reference implementation — §2's equality rule
        // makes key order observable, so the position is part of conformance.
        if (config.strictMode && properties.containsKey(key)) {
            throw KtoonValidationException.duplicateKey(key, lineNumber)
        }
        properties[key] = value
    }

    private fun readValueFromHeader(
        header: LineClassification.Header,
        depth: Int,
        lineNumber: Int,
    ): ToonValue =
        withNesting(lineNumber) {
            val delimiter = header.delimiter.char
            val fields = header.fields
            when {
                fields != null -> readTable(header, fields, depth, lineNumber)
                header.inlineArrayText.isNotEmpty() -> {
                    val values =
                        parseDelimitedPrimitives(header.inlineArrayText, delimiter, lineNumber)
                    validateCount(header, values.size, lineNumber)
                    ToonValue.Array(values)
                }
                else -> {
                    val items = mutableListOf<ToonValue>()
                    readHeaderSpan(header, depth, lineNumber) { items.add(readListItem(it)) }
                    ToonValue.Array(items)
                }
            }
        }

    private fun readTable(
        header: LineClassification.Header,
        fields: List<FieldNode>,
        depth: Int,
        lineNumber: Int,
    ): ToonValue {
        val delimiter = header.delimiter.char
        validateFieldNames(fields, lineNumber)
        val width = leafFieldCount(fields)
        return if (header.keyed) {
            val properties = mutableMapOf<String, ToonValue>()
            readHeaderSpan(header, depth, lineNumber) { row ->
                val colon = findUnquoted(row.content, ':')
                if (colon == -1) {
                    throw KtoonParsingException(
                        "Entry row without a colon in keyed scope",
                        row.lineNumber,
                    )
                }
                val key = unquote(row.content.substring(0, colon).trimSpaces(), row.lineNumber)
                val content = row.content.substring(colon + 1).trimSpaces()
                val value = parseRowObject(content, fields, width, delimiter, row.lineNumber)
                insertProperty(properties, key, value, row.lineNumber)
            }
            ToonValue.Object(properties)
        } else {
            val rows = mutableListOf<ToonValue>()
            readHeaderSpan(header, depth, lineNumber) { row ->
                if (!isRowLine(row.content, delimiter)) {
                    throw KtoonParsingException("Expected a tabular row", row.lineNumber)
                }
                rows.add(parseRowObject(row.content, fields, width, delimiter, row.lineNumber))
            }
            ToonValue.Array(rows)
        }
    }

    /** A header span starts at its first content line and includes every nested scope (§12). */
    private inline fun readHeaderSpan(
        header: LineClassification.Header,
        parent: Int,
        lineNumber: Int,
        read: (PreparedLine) -> Unit,
    ) {
        val depth = childDepth(parent)
        val enclosingSpan = insideHeaderSpan
        var count = 0
        while ((peek()?.depth ?: -1) > parent) {
            val line = takeLine(depth)
            insideHeaderSpan = true
            read(line)
            count++
        }
        insideHeaderSpan = enclosingSpan
        validateCount(header, count, lineNumber)
    }

    private fun readListItem(line: PreparedLine): ToonValue {
        if (line.content == "-") return readEmptyObject(line.lineNumber)
        if (!line.content.startsWith("- ")) {
            throw KtoonParsingException("Expected a list item", line.lineNumber)
        }
        return readValue(line, line.content.drop(1).trimStart(' '), isItem = true)
    }

    private fun parseDelimitedPrimitives(
        content: String,
        delimiter: Char,
        lineNumber: Int,
    ): List<ToonValue> =
        splitRespectingQuotes(content, delimiter).map {
            parsePrimitive(it.trimSpaces(), lineNumber)
        }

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
        lineNumber: Int,
    ): ToonValue.Object {
        // A bare entry key has no cells (§9.5).
        val cells =
            if (content.isEmpty()) emptyList()
            else parseDelimitedPrimitives(content, delimiter, lineNumber)
        if (cells.size != leafCount) {
            throw KtoonValidationException(
                "Row has ${cells.size} cells, expected $leafCount",
                lineNumber,
            )
        }

        val cursor = intArrayOf(0)
        return buildRowObject(fields, cells, cursor, lineNumber)
    }

    /** Maps cells to leaf fields depth-first, materializing nested field groups (§9.3). */
    private fun buildRowObject(
        fields: List<FieldNode>,
        cells: List<ToonValue>,
        cursor: IntArray,
        lineNumber: Int,
    ): ToonValue.Object =
        withNesting(lineNumber) {
            val properties = mutableMapOf<String, ToonValue>()
            for ((nameToken, group) in fields) {
                val name = unquote(nameToken, lineNumber)
                val value =
                    if (group == null) {
                        cells[cursor[0]++]
                    } else {
                        buildRowObject(group, cells, cursor, lineNumber)
                    }
                // Strict mode rejects duplicate fields in the header. In non-strict mode the
                // last value wins while the key keeps its first position (§9.3).
                properties[name] = value
            }
            ToonValue.Object(properties)
        }

    /** §9.3/§14.2: repeated field names within one field list are a strict-mode header defect. */
    private fun validateFieldNames(fields: List<FieldNode>, lineNumber: Int) {
        val seen = mutableSetOf<String>()
        for ((nameToken, group) in fields) {
            val name = unquote(nameToken, lineNumber)
            if (config.strictMode && !seen.add(name)) {
                throw KtoonValidationException("Duplicate field name: '$name'", lineNumber)
            }
            if (group != null) validateFieldNames(group, lineNumber)
        }
    }

    /** Parses a primitive value from a string. */
    @Suppress("ReturnCount")
    private fun parsePrimitive(content: String, lineNumber: Int): ToonValue {
        // Check if value is quoted (§7.4 - quoting disambiguates type)
        val isQuoted = content.startsWith('"')

        // Call this unconditionally: it also validates bare tokens, which it returns unchanged
        val unquoted = unquote(content, lineNumber)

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
        val numberValue = parseNumberOrNull(unquoted)
        if (numberValue != null) {
            return numberValue
        }

        // Default to string
        return ToonValue.String(unquoted)
    }

    /**
     * Tries to parse a string as a number. Returns null if the token does not match the number
     * grammar, or if it is a valid literal outside the supported numeric domain (e.g. `1e400`).
     */
    @Suppress("ReturnCount")
    private fun parseNumberOrNull(str: String): ToonValue? {
        if (!matchesNumberGrammar(str)) return null

        // Whole numbers are classified from the digits, so a literal is only an Int or a Long when
        // it is exactly one; 9223372036854775808 must not become Long.MAX_VALUE (§4).
        val integral = exactLongOrNull(str)
        if (integral != null) {
            return if (integral in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                ToonValue.Number(integral.toInt(), str)
            } else {
                ToonValue.Number(integral, str)
            }
        }

        val doubleValue = parseDecimalDoubleOrNull(str)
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
     * @property hostValue the host representation (Int, Long, or Double), which may be an
     *   approximation of a literal that needs more precision than the host type carries
     * @property literal the accepted source token, which carries the exact value (§4)
     */
    data class Number(val hostValue: kotlin.Number, val literal: kotlin.String) : ToonValue

    /** String value */
    data class String(val value: kotlin.String) : ToonValue

    /** Object (map of key-value pairs) */
    data class Object(val properties: Map<kotlin.String, ToonValue>) : ToonValue

    /** Array (list of values) */
    data class Array(val elements: List<ToonValue>) : ToonValue
}
