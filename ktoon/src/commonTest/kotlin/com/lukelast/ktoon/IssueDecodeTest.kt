package com.lukelast.ktoon

import kotlin.jvm.JvmInline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Regression tests for decoding issues reported in `.workflow/issues`. */
class IssueDecodeTest {

    private val strict = Ktoon()
    private val lenient = Ktoon { strictMode = false }

    @Serializable data class OneString(val key: String)

    @Test
    fun `a literal unpaired surrogate is rejected while decoding`() {
        // §7.1: `unescaped-char` excludes U+D800–U+DFFF, and the encoder rejects such strings,
        // so accepting one on decode would produce a value that cannot be encoded again.
        // Built at runtime: a "\uD800" literal is constant-folded into the compiled JS bundle,
        // where the unencodable lone surrogate is mangled to U+FFFD in transit to the browser.
        val lone = Char(0xD800).toString()
        assertFailsWith<KtoonException> { strict.decodeFromString<OneString>("key: a${lone}b") }
        assertFailsWith<KtoonException> { strict.decodeFromString<OneString>("key: \"a${lone}b\"") }
        assertFailsWith<KtoonException> { lenient.decodeFromString<OneString>("key: a${lone}b") }
        assertFailsWith<KtoonException> { strict.decodeFromString<OneString>("a${lone}b: v") }
    }

    @Test
    fun `a well-formed surrogate pair still decodes`() {
        assertEquals(OneString("a😀b"), strict.decodeFromString("key: a😀b"))
    }

    @Serializable data class OneValue(val value: String)

    @Test
    fun `hyphens in an object remain part of the key across blank lines`() {
        val input = "outer:\n  a: 1\n\n  - b: 2\n\n  -  c: 3"
        val expected = Json.parseToJsonElement("""{"outer":{"a":1,"- b":2,"-  c":3}}""")
        for (toon in listOf(strict, lenient)) {
            assertEquals(expected, toon.decodeToonToJson(input))
        }
    }

    @Test
    fun `hyphen keys can open nested objects and arrays`() {
        val input = "outer:\n  - key:\n    - ids[2]: 1,2\n  - rows[1]{id}:\n    3"
        val expected = """{"outer":{"- key":{"- ids":[1,2]},"- rows":[{"id":3}]}}"""
        assertEquals(Json.parseToJsonElement(expected), strict.decodeToonToJson(input))
    }

    @Test
    fun `hyphen keys support keyed tables and lists with nested arrays`() {
        val input = "outer:\n  - rows[1:]{id}:\n    x: 1\n  - lists[1]:\n    - [2]: 2,3"
        val expected = """{"outer":{"- rows":{"x":{"id":1}},"- lists":[[2,3]]}}"""
        assertEquals(Json.parseToJsonElement(expected), strict.decodeToonToJson(input))
    }

    @Test
    fun `a hyphen before a bracket preserves the space before the header`() {
        val input = "outer:\n  - [2]: 1,2"
        assertFailsWith<KtoonParsingException> { strict.decodeToonToJson(input) }
        assertEquals(
            Json.parseToJsonElement("""{"outer":{"- [2]":"1,2"}}"""),
            lenient.decodeToonToJson(input),
        )
    }

    @Test
    fun `lenient objects accept over-indented hyphen keys like ordinary keys`() {
        for (prefix in listOf("", "  a: 0\n", "  a: 0\n\n")) {
            val input = "outer:\n${prefix}    - key: 1"
            val quoted = "outer:\n${prefix}    \"- key\": 1"
            assertEquals(lenient.decodeToonToJson(quoted), lenient.decodeToonToJson(input))
            assertFailsWith<KtoonException> { strict.decodeToonToJson(input) }
        }
    }

    @Test
    fun `blank lines preserve over-indented key and header shaped rows in lenient tables`() {
        for (cell in listOf("y: z", "y[1]: z")) {
            val expected = Json.parseToJsonElement("""[{"a":1,"b":"x"},{"a":2,"b":"$cell"}]""")
            for (separator in listOf("\n", "\n\n")) {
                val input = "[2]{a,b}:\n  1,x${separator}    2,$cell"
                assertEquals(expected, lenient.decodeToonToJson(input))
                assertFailsWith<KtoonException> { strict.decodeToonToJson(input) }
            }
        }
    }

    @Test
    fun `a misplaced list marker cannot overwrite a parent key`() {
        for (separator in listOf("\n", "\n\n")) {
            val input = "\"- b\": 0\nitems[1]:\n  - a: 1${separator}    - b: 2"
            for (toon in listOf(strict, lenient)) {
                assertFailsWith<KtoonException> { toon.decodeToonToJson(input) }
            }
        }
    }

    @Test
    fun `hyphens inside list items are keys only in nested objects`() {
        val input = "items[2]:\n  - outer:\n      - key: 1\n  - outer:"
        val expected = """{"items":[{"outer":{"- key":1}},{"outer":{}}]}"""
        assertEquals(Json.parseToJsonElement(expected), strict.decodeToonToJson(input))
        assertFailsWith<KtoonException> {
            strict.decodeToonToJson("items[1]:\n  - a: 1\n    - b: 2")
        }
        for (toon in listOf(strict, lenient)) {
            assertFailsWith<KtoonException> { toon.decodeToonToJson("outer:\n  -") }
            assertFailsWith<KtoonException> { toon.decodeToonToJson("outer:\n  - foo") }
        }
    }

    @Test
    fun `a dash-prefixed tabular row is a row and not a list item`() {
        // §5.2: outside a list scope a leading hyphen has no structural meaning.
        val rows = listOf(OneValue("- x"), OneValue("- y"))
        assertEquals(rows, strict.decodeFromString("[2]{value}:\n  - x\n  - y"))
    }

    @Serializable data class TwoInts(val a: Int, val b: Int)

    @Serializable @JvmInline value class Inventory(val counts: Map<String, Int>)

    @Test
    fun `a root array cannot supply positional fields to a class or map`() {
        for (toon in listOf(strict, lenient)) {
            assertFailsWith<KtoonDecodingException> { toon.decodeFromString<TwoInts>("[2]: 1,2") }
            assertFailsWith<KtoonDecodingException> {
                toon.decodeFromString<Map<String, Int>>("[4]: a,1,b,2")
            }
        }
    }

    @Test
    fun `an inline class wrapping a map round trips at the root`() {
        val inventory = Inventory(mapOf("bolts" to 120, "nuts" to 45))
        val text = strict.encodeToString(inventory)
        assertEquals("bolts: 120\nnuts: 45", text)
        assertEquals(inventory, strict.decodeFromString<Inventory>(text))
    }

    @Serializable data class BlankItem(val a: Map<String, String> = emptyMap(), val b: Int = 0)

    @Serializable data class BlankItems(val items: List<BlankItem>)

    @Serializable data class NestedTable(val items: List<TableItem>)

    @Serializable data class TableItem(val t: List<TwoInts>)

    @Serializable data class TableRoot(val items: List<TwoInts>)

    @Test
    fun `a dedented scalar after a list item belongs to the enclosing scope`() {
        for (item in listOf("a: 1", "a:\n      b: 1", "a:", "a:\n      b:")) {
            val list = "[1]:\n  - $item"
            val expected = strict.decodeToonToJson(list)
            for (separator in listOf("\n", "\n\n")) {
                val input = "$list${separator}loose"
                assertEquals(expected, lenient.decodeToonToJson(input))
                assertFailsWith<KtoonException> { strict.decodeToonToJson(input) }
            }
        }
    }

    @Test
    fun `a trailing scalar cannot replace an object field even in non-strict mode`() {
        for (toon in listOf(strict, lenient)) {
            assertFailsWith<KtoonException> { toon.decodeToonToJson("items[1]:\n  - a: 1\nloose") }
            assertFailsWith<KtoonException> { toon.decodeToonToJson("[1]:\n  - a:\n    loose") }
            assertFailsWith<KtoonException> { toon.decodeToonToJson("[1]:\n  - a:\n\n  loose") }
            assertFailsWith<KtoonException> { toon.decodeToonToJson("[1]:\n  - a: 1\n\n    loose") }
        }
    }

    @Test
    fun `trailing text after a root table follows the root strictness setting`() {
        val expected = Json.parseToJsonElement("""[{"id":1}]""")
        for (separator in listOf("\n", "\n\n")) {
            val input = "[1]{id}:\n  1${separator}loose"
            assertEquals(expected, lenient.decodeToonToJson(input))
            assertFailsWith<KtoonException> { strict.decodeToonToJson(input) }
        }
        // A field's table ends here, but its enclosing object still requires a key.
        assertFailsWith<KtoonException> { lenient.decodeToonToJson("items[1]{id}:\n  1\nloose") }
        assertFailsWith<KtoonValidationException> { strict.decodeToonToJson("[1]{id}:\n      1") }
    }

    @Test
    fun `a blank line inside a started list item span errors in strict mode`() {
        // §12: the span starts at the item line, so a blank between a bare field and the next
        // sibling is inside it even though the item's own content had not begun.
        val input = "items[1]:\n  - a:\n\n    b: 1"
        assertFailsWith<KtoonException> { strict.decodeFromString<BlankItems>(input) }
        assertEquals(
            BlankItems(listOf(BlankItem(b = 1))),
            lenient.decodeFromString<BlankItems>(input),
        )
    }

    @Test
    fun `a blank line before a nested table's first row errors inside a started span`() {
        val input = "items[1]:\n  - t[2]{a,b}:\n\n      1,2\n      3,4"
        assertFailsWith<KtoonException> { strict.decodeFromString<NestedTable>(input) }
    }

    @Test
    fun `a blank line before a root header's first row is still accepted`() {
        // §12: blanks between a header and its scope's first row are ignored, not span errors.
        val input = "items[2]{a,b}:\n\n  1,2\n  3,4"
        val expected = TableRoot(listOf(TwoInts(1, 2), TwoInts(3, 4)))
        assertEquals(expected, strict.decodeFromString(input))
    }

    @Serializable data class TableAndField(val items: List<TwoInts>, val other: Int)

    @Test
    fun `a blank line after a scope's content is still accepted`() {
        val input = "items[1]{a,b}:\n  1,2\n\nother: 5"
        assertEquals(
            TableAndField(listOf(TwoInts(1, 2)), 5),
            strict.decodeFromString<TableAndField>(input),
        )
    }

    private fun nestedObjects(levels: Int): String = buildString {
        for (i in 0 until levels) {
            append("  ".repeat(i))
            append("a:\n")
        }
        append("  ".repeat(levels))
        append("b: 1")
    }

    private fun nestedFieldGroups(levels: Int): String =
        "[1]" + "{a".repeat(levels) + "}".repeat(levels) + ":\n  1"

    @Test
    fun `nesting deeper than the configured limit is rejected`() {
        // SPEC §15: a decoder may impose a documented depth limit and report exceeding it.
        val toon = Ktoon { maxNestingDepth = 5 }
        toon.decodeToonToJson(nestedObjects(4))
        assertFailsWith<KtoonException> { toon.decodeToonToJson(nestedObjects(5)) }
    }

    @Test
    fun `very deep values fail with a library error rather than exhausting the stack`() {
        assertFailsWith<KtoonException> { strict.decodeToonToJson(nestedObjects(1000)) }
        assertFailsWith<KtoonException> { lenient.decodeToonToJson(nestedObjects(1000)) }
    }

    @Test
    fun `very deep header field groups fail with a library error`() {
        assertFailsWith<KtoonException> { strict.decodeToonToJson(nestedFieldGroups(1000)) }
        assertFailsWith<KtoonException> { lenient.decodeToonToJson(nestedFieldGroups(1000)) }
    }

    @Test
    fun `embedded quotes protect delimiters while remaining part of the value`() {
        assertEquals(listOf("a\"b,c\""), strict.decodeFromString<List<String>>("[1]: a\"b,c\""))
        assertEquals(listOf("a\"b,c"), strict.decodeFromString<List<String>>("[1]: a\"b,c"))
        assertFailsWith<KtoonException> { strict.decodeFromString<List<String>>("[2]: a\"b,c") }
    }

    @Test
    fun `keys end at the first colon outside embedded quotes`() {
        assertEquals(
            mapOf("a\"b:c\"" to 1),
            strict.decodeFromString<Map<String, Int>>("a\"b:c\": 1"),
        )
        assertFailsWith<KtoonException> { strict.decodeFromString<Map<String, Int>>("a\"b: 1") }
    }

    @Test
    fun `a backslash outside a quoted token does not hide a colon or delimiter`() {
        // §7.1/§7.4: backslash escapes are syntax only inside a quoted token.
        assertEquals(mapOf("path\\" to 1), strict.decodeFromString<Map<String, Int>>("path\\: 1"))
        assertEquals(
            mapOf("items\\" to listOf("left", "right")),
            strict.decodeFromString<Map<String, List<String>>>("items\\[2]: left,right"),
        )
        assertEquals(
            listOf("left\\", "right"),
            strict.decodeFromString<List<String>>("[2]: left\\,right"),
        )
    }

    @Test
    fun `a backslash in a field list does not hide a separator or brace`() {
        assertEquals(
            Json.parseToJsonElement("""[{"left\\": 1, "right": 2}]"""),
            strict.decodeToonToJson("[1]{left\\,right}:\n  1,2"),
        )
        assertEquals(
            Json.parseToJsonElement("""[{"group\\": {"value": 1}}]"""),
            strict.decodeToonToJson("[1]{group\\{value}}:\n  1"),
        )
        // The comma is still a foreign delimiter for a pipe-delimited header (§14.2).
        assertFailsWith<KtoonException> { strict.decodeToonToJson("[1|]{left\\,right}:\n  1|2") }
    }

    @Test
    fun `a token that starts with a quote is still a quoted token`() {
        assertEquals(mapOf("a:b" to 1), strict.decodeFromString<Map<String, Int>>("\"a:b\": 1"))
        assertEquals(listOf("a,b", "c"), strict.decodeFromString<List<String>>("[2]: \"a,b\",c"))
    }

    @Test
    fun `a string value is not converted to a number`() {
        // §4: quoted tokens stay strings, and `05` fails the number grammar; neither is a number.
        for (ktoon in listOf(strict, lenient)) {
            assertFailsWith<KtoonException> { ktoon.decodeFromString<Int>("\"42\"") }
            assertFailsWith<KtoonException> { ktoon.decodeFromString<OneInt>("value: 05") }
            assertFailsWith<KtoonException> { ktoon.decodeFromString<List<Int>>("[1]: 05") }
            assertEquals(OneInt(5), ktoon.decodeFromString<OneInt>("value: 5"))
        }
    }

    @Test
    fun `a number or boolean does not decode as a string`() {
        // §7.4: a string that looks like a literal is quoted, so an unquoted one is a real
        // number or boolean and the document is mistyped.
        for (ktoon in listOf(strict, lenient)) {
            assertFailsWith<KtoonException> { ktoon.decodeFromString<OneString>("key: 42") }
            assertFailsWith<KtoonException> { ktoon.decodeFromString<OneString>("key: false") }
            assertFailsWith<KtoonException> { ktoon.decodeFromString<OneString>("key: null") }
            assertEquals(OneString("42"), ktoon.decodeFromString<OneString>("key: \"42\""))
            assertEquals(OneString("plain"), ktoon.decodeFromString<OneString>("key: plain"))
        }
    }

    @Serializable data class OneLong(val value: Long)

    @Test
    fun `a number outside the requested type's range is rejected`() {
        assertFailsWith<KtoonException> { strict.decodeFromString<OneInt>("value: 2147483648") }
        assertFailsWith<KtoonException> { strict.decodeFromString<OneInt>("value: -2147483649") }
        assertFailsWith<KtoonException> {
            strict.decodeFromString<OneLong>("value: 9223372036854775808")
        }
        assertEquals(OneInt(2147483647), strict.decodeFromString("value: 2147483647"))
        assertEquals(
            OneLong(9223372036854775807),
            strict.decodeFromString("value: 9223372036854775807"),
        )
    }

    @Test
    fun `a fractional number is not truncated into an integer field`() {
        assertFailsWith<KtoonException> { strict.decodeFromString<OneInt>("value: 1.5") }
        assertEquals(OneInt(15), strict.decodeFromString("value: 1.5e1"))
    }

    @Test
    fun `the two to the sixty-third literal does not become Long MAX_VALUE`() {
        assertEquals(
            Json.parseToJsonElement("""{"value":9223372036854775808}"""),
            strict.decodeToonToJson("value: 9223372036854775808"),
        )
    }

    @Test
    fun `large integer map keys keep every digit`() {
        val input = "\"9007199254740992\": a\n\"9007199254740993\": b"
        assertEquals(
            mapOf(9007199254740992L to "a", 9007199254740993L to "b"),
            strict.decodeFromString<Map<Long, String>>(input),
        )
    }

    @Serializable data class OneBoolean(val value: Boolean)

    @Test
    fun `quoted booleans are string values even in non-strict mode`() {
        for (toon in listOf(strict, lenient)) {
            val input = "value: \"true\""
            assertEquals(OneValue("true"), toon.decodeFromString<OneValue>(input))
            assertFailsWith<KtoonDecodingException> { toon.decodeFromString<OneBoolean>(input) }
            assertFailsWith<KtoonDecodingException> { toon.decodeFromString<Boolean>("\"false\"") }
            assertFailsWith<KtoonDecodingException> {
                toon.decodeFromString<Map<String, Boolean>>("enabled: \"true\"")
            }
        }
    }

    @Test
    fun `a string that is not a boolean literal does not decode as false`() {
        for (ktoon in listOf(strict, lenient)) {
            for (token in listOf("yes", "no", "TRUE", "\"maybe\"")) {
                assertFailsWith<KtoonException> {
                    ktoon.decodeFromString<OneBoolean>("value: $token")
                }
            }
            assertEquals(OneBoolean(false), ktoon.decodeFromString<OneBoolean>("value: false"))
        }
    }

    @Test
    fun `boolean map keys still decode`() {
        assertEquals(
            mapOf(true to 1, false to 2),
            strict.decodeFromString<Map<Boolean, Int>>("true: 1\nfalse: 2"),
        )
    }

    @Test
    fun `numeric map keys still decode`() {
        assertEquals(
            mapOf(1 to "one", 2 to "two"),
            strict.decodeFromString<Map<Int, String>>("\"1\": one\n\"2\": two"),
        )
    }

    @Serializable data class OneDouble(val value: Double)

    @Test
    fun `schemaless decoding keeps a number's exact literal`() {
        // §4: lossless-first is recommended; the host Double cannot hold these digits.
        assertEquals(
            Json.parseToJsonElement("""{"value":0.123456789012345678901}"""),
            strict.decodeToonToJson("value: 0.123456789012345678901"),
        )
        assertEquals(
            Json.parseToJsonElement("""{"value":1e21}"""),
            strict.decodeToonToJson("value: 1e21"),
        )
        // Asking for a Double still yields the host approximation.
        assertEquals(
            OneDouble(0.12345678901234568),
            strict.decodeFromString<OneDouble>("value: 0.123456789012345678901"),
        )
    }

    @Test
    fun `a quoted token error does not report a made-up column`() {
        val error = assertFailsWith<KtoonParsingException> { strict.decodeToonToJson("\"abc\\q\"") }
        assertEquals(1, error.line)
        assertEquals(-1, error.column)
        assertEquals(
            "Invalid escape sequence: '\\q' " +
                "(only \\\\, \\\", \\n, \\r, \\t, \\uXXXX are allowed) at line 1",
            error.message,
        )
    }

    @Test
    fun `a lone quote reports an unterminated string`() {
        for (ktoon in listOf(strict, lenient)) {
            for (input in listOf("\"", "a: \"")) {
                val error =
                    assertFailsWith<KtoonParsingException> {
                        ktoon.decodeFromString<Map<String, String>>(input)
                    }
                assertEquals(1, error.line)
                assertEquals("Unterminated string literal at line 1", error.message)
            }
        }
    }

    @Test
    fun `content a root object could not read is not silently dropped`() {
        // §5: a root object extends to the last line, so the non-strict allowance for trailing
        // content after a root array or keyed root object does not apply to it.
        assertFailsWith<KtoonException> {
            lenient.decodeToonToJson("fruits:\n  - apple\n  - banana")
        }
        assertFailsWith<KtoonException> { lenient.decodeToonToJson("a: 1\n\nloose") }
    }

    @Test
    fun `trailing content after a root array is still ignored in non-strict mode`() {
        assertEquals(listOf(1, 2), lenient.decodeFromString<List<Int>>("[2]: 1,2\nextra: 1"))
        assertEquals(emptyList(), lenient.decodeFromString<List<Int>>("[]\nextra: 1"))
        assertEquals(
            mapOf("a" to OneValueInt(1)),
            lenient.decodeFromString<Map<String, OneValueInt>>("[1:]{v}:\n  a: 1\nextra: 1"),
        )
    }

    @Test
    fun `an indented root line is rejected in strict mode`() {
        // §5: root-form discovery works on depth-0 lines.
        assertFailsWith<KtoonException> { strict.decodeFromString<Int>("  42") }
        assertFailsWith<KtoonException> { strict.decodeFromString<List<Int>>("  []") }
        assertFailsWith<KtoonException> { strict.decodeFromString<List<Int>>("  [1]: 7") }
        assertFailsWith<KtoonException> {
            strict.decodeFromString<Map<String, OneValueInt>>("  [1:]{v}:\n    row: 7")
        }
        assertEquals(42, lenient.decodeFromString<Int>("  42"))
        assertEquals(listOf(7), lenient.decodeFromString<List<Int>>("  [1]: 7"))
    }

    @Serializable data class OneValueInt(val v: Int)

    @Test
    fun `an over-indented header-shaped keyed entry is rejected in strict mode`() {
        // §9.5/§12: an entry row stands at exactly the entry depth whatever its key looks like.
        assertFailsWith<KtoonException> {
            strict.decodeFromString<Map<String, OneValueInt>>("[1:]{v}:\n    k[1]: 1")
        }
        assertEquals(
            mapOf("k[1]" to OneValueInt(1)),
            strict.decodeFromString<Map<String, OneValueInt>>("[1:]{v}:\n  k[1]: 1"),
        )
        assertEquals(
            mapOf("k[1]" to OneValueInt(1)),
            lenient.decodeFromString<Map<String, OneValueInt>>("[1:]{v}:\n    k[1]: 1"),
        )
    }

    @Serializable data class OneInt(val value: Int)

    @Test
    fun `a dash-prefixed keyed entry row keeps the hyphen in its entry key`() {
        val expected = mapOf("- key" to OneInt(1), "other" to OneInt(2))
        assertEquals(expected, strict.decodeFromString("[2:]{value}:\n  - key: 1\n  other: 2"))
    }
}
