package com.lukelast.ktoon.decoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonParsingException
import com.lukelast.ktoon.util.isAsciiDigit

/** A prepared line. The enclosing scope determines its meaning (§5.2). */
internal data class PreparedLine(val content: String, val depth: Int, val lineNumber: Int)

/** Prepares physical lines in the order specified by §12, preserving source line numbers. */
internal class ToonLinePreprocessor(
    private val input: String,
    private val config: KtoonConfiguration,
) {
    fun prepareLines(): List<PreparedLine> = buildList {
        for ((index, raw) in input.removePrefix("\uFEFF").splitToSequence('\n').withIndex()) {
            val line = raw.removeSuffix("\r").trimEnd(' ')
            if (line.trimStart(' ').startsWith('#')) continue
            add(prepareLine(line, index + 1))
        }
    }

    private fun prepareLine(line: String, lineNumber: Int): PreparedLine {
        var spaces = 0
        var tabs = 0
        for (char in line) {
            when (char) {
                ' ' -> spaces++
                '\t' -> tabs++
                else -> break
            }
        }
        if (config.strictMode && (tabs != 0 || spaces % config.indentSize != 0)) {
            throw KtoonParsingException(
                "Indentation must use multiples of ${config.indentSize} spaces",
                lineNumber,
            )
        }
        // §14.4: tabs each count as a level. Discard any fractional space level.
        return PreparedLine(
            line.substring(spaces + tabs),
            tabs + spaces / config.indentSize,
            lineNumber,
        )
    }
}

/** Classification outside row and entry scopes, after removing any list marker. */
internal sealed interface LineClassification {
    data class Scalar(val content: String) : LineClassification

    data class KeyValue(val keyToken: String, val inlineValueText: String) : LineClassification

    data class Header(
        val keyToken: String,
        val lengthText: String,
        val keyed: Boolean,
        val delimiter: KtoonConfiguration.Delimiter,
        val fields: List<FieldNode>?,
        val inlineArrayText: String,
    ) : LineClassification
}

internal class ToonLineLexer(private val config: KtoonConfiguration, private val lineNumber: Int) {
    fun classify(content: String): LineClassification {
        val colon = findUnquoted(content, ':')
        if (colon == -1) return LineClassification.Scalar(content)
        val bracketStart = findUnquoted(content, '[')
        return if (bracketStart in 0 until colon) parseHeader(content, bracketStart)
        else
            LineClassification.KeyValue(
                content.substring(0, colon).trimSpaces(),
                content.substring(colon + 1).trimSpaces(),
            )
    }

    private fun malformed(reason: String): Nothing =
        throw KtoonParsingException.invalidArrayFormat(reason, lineNumber)

    /**
     * Parses a header candidate per §6 from the full line [content].
     *
     * Grammar: `key? '[' N ':'? delim? ']' fields-seg? ':'` where the colon inside the bracket
     * marks a keyed header and fields-seg is a brace-enclosed field list allowing nested field
     * groups. No whitespace or other content may appear between the key, bracket segment, field
     * list, and terminating colon.
     */
    @Suppress("CyclomaticComplexMethod", "LongMethod", "ReturnCount")
    private fun parseHeader(content: String, bracketStart: Int): LineClassification.Header {
        val bracketEnd = findUnquoted(content, ']', bracketStart)
        if (bracketEnd == -1) malformed("unclosed bracket segment")

        // §6: whitespace between a key and its bracket segment is a header syntax error.
        if (
            bracketStart > 0 &&
                (content[bracketStart - 1] == ' ' || content[bracketStart - 1] == '\t')
        ) {
            malformed("whitespace between key and bracket segment")
        }

        val keyToken = content.substring(0, bracketStart)
        val bracket = content.substring(bracketStart + 1, bracketEnd)

        // Parse the bracket segment: N, optional ':' (keyed), optional delimiter symbol.
        var i = 0
        while (i < bracket.length && bracket[i].isAsciiDigit()) i++
        if (i == 0) {
            malformed(
                if (bracket.isEmpty()) "bracket segment without a length"
                else "invalid bracket length",
            )
        }
        val lengthStr = bracket.substring(0, i)
        if (lengthStr.length > 1 && lengthStr[0] == '0') {
            malformed("leading zeros in bracket length")
        }
        var keyed = false
        if (i < bracket.length && bracket[i] == ':') {
            keyed = true
            i++
        }
        val delimiter =
            when (val rest = bracket.substring(i)) {
                "" -> KtoonConfiguration.Delimiter.COMMA // absent always means comma (§6)
                "\t" -> KtoonConfiguration.Delimiter.TAB
                "|" -> KtoonConfiguration.Delimiter.PIPE
                else -> malformed("invalid bracket segment content '$rest'")
            }

        // After the bracket segment: the terminating colon, or a field list starting immediately
        // with '{' and followed immediately by the terminating colon.
        var fields: List<FieldNode>? = null
        var pos = bracketEnd + 1
        if (pos < content.length && content[pos] == '{') {
            val braceEnd = findMatchingBrace(content, pos)
            if (braceEnd == -1) {
                malformed("unterminated field list")
            }
            val parsed =
                parseFieldListOrNull(
                    content.substring(pos + 1, braceEnd),
                    delimiter.char,
                    depth = 1,
                ) ?: malformed("invalid field list")
            fields = parsed
            pos = braceEnd + 1
        }

        if (content.getOrNull(pos) != ':') {
            malformed(
                if (fields == null) "unexpected content after bracket segment"
                else "unexpected content after field list",
            )
        }

        // §6: a keyed header requires a field list.
        if (keyed && fields == null) {
            malformed("keyed header without a field list")
        }

        // §6: a fields-bearing header — keyed or not — carries no inline content; decoding the
        // values as an inline array would silently drop the fields.
        val inline = content.substring(pos + 1).trimSpaces()
        if (fields != null && inline.isNotEmpty()) {
            malformed("content after a fields-bearing header's colon")
        }

        return LineClassification.Header(keyToken, lengthStr, keyed, delimiter, fields, inline)
    }

    /** Finds the unquoted '}' matching the unquoted '{' at [openIndex], or -1. */
    private fun findMatchingBrace(str: String, openIndex: Int): Int {
        var depth = 0
        var inQuotes = false
        var escapeNext = false
        for (i in openIndex until str.length) {
            val c = str[i]
            when {
                escapeNext -> escapeNext = false
                c == '\\' && inQuotes -> escapeNext = true
                c == '"' -> inQuotes = !inQuotes
                inQuotes -> {}
                c == '{' -> depth++
                c == '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    /**
     * Parses a field list (the content between braces) into field entries, allowing nested field
     * groups (§6, §9.3). Returns null if the list is malformed: empty, containing empty entries or
     * empty groups, or using a delimiter other than the active one.
     */
    @Suppress("ReturnCount")
    private fun parseFieldListOrNull(
        content: String,
        delimiter: Char,
        depth: Int,
    ): List<FieldNode>? {
        if (depth > config.maxNestingDepth) {
            throw KtoonParsingException(
                "Maximum nesting depth of ${config.maxNestingDepth} exceeded",
                lineNumber,
            )
        }
        if (content.trimSpaces().isEmpty()) return null

        val entries = splitFieldEntriesOrNull(content, delimiter) ?: return null
        val nodes = mutableListOf<FieldNode>()
        for (entryRaw in entries) {
            val entry = entryRaw.trimSpaces()
            if (entry.isEmpty()) return null
            val braceStart = findUnquoted(entry, '{')
            if (braceStart == -1) {
                if (containsOtherDelimiter(entry, delimiter)) return null
                nodes.add(FieldNode(entry, null))
            } else {
                val nameToken = entry.substring(0, braceStart)
                if (nameToken.endsWith(' ') || nameToken.endsWith('\t')) return null
                if (nameToken.isEmpty() || containsOtherDelimiter(nameToken, delimiter)) return null
                val braceEnd = findMatchingBrace(entry, braceStart)
                if (braceEnd != entry.length - 1) return null
                val group =
                    parseFieldListOrNull(
                        entry.substring(braceStart + 1, braceEnd),
                        delimiter,
                        depth + 1,
                    ) ?: return null
                nodes.add(FieldNode(nameToken, group))
            }
        }
        return nodes
    }

    /**
     * Splits field-list content on the active delimiter, respecting quotes and brace nesting.
     * Returns null if quotes and braces are not balanced.
     */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    private fun splitFieldEntriesOrNull(content: String, delimiter: Char): List<String>? {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        var depth = 0
        var inQuotes = false
        var escapeNext = false
        for (c in content) {
            when {
                escapeNext -> {
                    escapeNext = false
                    current.append(c)
                }
                c == '\\' && inQuotes -> {
                    escapeNext = true
                    current.append(c)
                }
                c == '"' -> {
                    inQuotes = !inQuotes
                    current.append(c)
                }
                inQuotes -> current.append(c)
                c == '{' -> {
                    depth++
                    current.append(c)
                }
                c == '}' -> {
                    depth--
                    if (depth < 0) return null
                    current.append(c)
                }
                c == delimiter && depth == 0 -> {
                    result.add(current.toString())
                    current = StringBuilder()
                }
                else -> current.append(c)
            }
        }
        if (inQuotes || depth != 0) return null
        result.add(current.toString())
        return result
    }

    /**
     * §14.2: the delimiter declared in the bracket segment must also be the field-list delimiter.
     * An unquoted occurrence of a different delimiter symbol in a field name means the field list
     * was written with the wrong delimiter.
     */
    private fun containsOtherDelimiter(name: String, delimiter: Char): Boolean {
        for (d in charArrayOf(',', '|', '\t')) {
            if (d != delimiter && findUnquoted(name, d) != -1) return true
        }
        return false
    }
}

/**
 * One member of a header's field list: a field name (raw, possibly quoted) optionally carrying a
 * nested field group (§6, §9.3).
 */
internal data class FieldNode(val nameToken: String, val group: List<FieldNode>?)

/** Total number of leaf fields under [nodes], via a depth-first walk. */
internal fun leafFieldCount(nodes: List<FieldNode>): Int {
    var count = 0
    for ((_, group) in nodes) {
        count += if (group == null) 1 else leafFieldCount(group)
    }
    return count
}
