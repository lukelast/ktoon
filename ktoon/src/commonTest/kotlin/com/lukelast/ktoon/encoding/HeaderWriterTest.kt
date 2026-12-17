package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonConfiguration.Delimiter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class HeaderWriterTest {
    private fun Ktoon.assertRoundTrip(json: String, expected: String) {
        val input = Json.parseToJsonElement(json)
        val encoded = encodeJsonToToon(input)
        assertEquals(expected, encoded)
        assertEquals(input, decodeToonToJson(encoded))
    }

    @Test
    fun `only list item empty arrays carry a counted header`() {
        for (delim in Delimiter.entries) {
            val toon = Ktoon { delimiter = delim }
            val marker = if (delim == Delimiter.COMMA) "" else delim.char.toString()

            assertEquals("[]", toon.encodeJsonToToon("[]"))
            assertEquals("items: []", toon.encodeJsonToToon("""{"items":[]}"""))
            assertEquals(
                "[2${marker}]:\n  - [0${marker}]:\n  - [2${marker}]: 1${delim.char}2",
                toon.encodeJsonToToon("[[],[1,2]]"),
            )
        }
    }

    @Test
    fun `tab headers place the keyed marker before the delimiter and preserve nested groups`() {
        val toon = Ktoon { delimiter = Delimiter.TAB }
        val row = """{"id":1,"pos":{"x":2,"y":3}}"""
        assertEquals(
            "[1\t]{id\tpos{x\ty}}:\n  1\t2\t3",
            toon.encodeJsonToToon("[$row]"),
        )
        assertEquals(
            "[2:\t]{id\tpos{x\ty}}:\n  a: 1\t2\t3\n  b: 1\t2\t3",
            toon.encodeJsonToToon("""{"a":$row,"b":$row}"""),
        )
    }

    @Test
    fun `tab headers escape field names at every level of a nested table`() {
        val toon = Ktoon { delimiter = Delimiter.TAB }
        val row = """{"a:b":{"x{y}":{"say\"hi":1,"true":2,"":3}}}"""
        val tab = '\t'
        val fields = """{"a:b"{"x{y}"{"say\"hi"${tab}true$tab""}}}"""

        toon.assertRoundTrip(
            """{"all\trows":[$row]}""",
            "\"all\\trows\"[1\t]$fields:\n  1\t2\t3",
        )
        toon.assertRoundTrip(
            """{"by\tname":{"a":$row,"b":$row}}""",
            "\"by\\tname\"[2:\t]$fields:\n  a: 1\t2\t3\n  b: 1\t2\t3",
        )
    }

    @Test
    fun `an empty array in the first field of a list item keeps field syntax`() {
        Ktoon.Default.assertRoundTrip("""[{"a":[],"b":1}]""", "[1]:\n  - a: []\n    b: 1")
    }

    @Test
    fun `a uniform object array directly after a list marker stays in list form`() {
        Ktoon.Default.assertRoundTrip("""[[{"id":1}]]""", "[1]:\n  - [1]:\n    - id: 1")
    }
}
