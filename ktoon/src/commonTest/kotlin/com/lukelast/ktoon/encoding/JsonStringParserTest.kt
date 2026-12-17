package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonEncodingException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class JsonStringParserTest {

    @Serializable private data class WithNullableList(val id: Int, val tags: List<String>?)

    @Serializable private data class WithNonNullableList(val id: Int, val tags: List<String>)

    @Test
    fun `json string parser matches JsonElement encoding across edge cases`() {
        val cases =
            listOf(
                """{"a":1,"b":2,"a":3}""",
                """{"k1":1,"k2":2,"k3":3,"k4":4,"k5":5,"k6":6,"k7":7,"k8":8,"k9":9,"k1":99,"k9":100}""",
                """[{"a":1,"b":2},{"a":3,"b":4},{"a":5,"a":6,"b":7}]""",
                """[{"a":1,"b":2},{"a":3,"b":4,"c":5}]""",
                """[{"a":1,"b":2},{"a":3}]""",
                """[{"a\\b":1,"c\"d":2},{"a\\b":3,"c\"d":4}]""",
                """{"esc":"a\"b\\c\/d\be\ff\ng\rh\ti\u0041\uD83D\uDE80","empty":""}""",
                """{"bom":"\uFEFFhello","kw":"true","num":"0123","neg":"-1","comma":"a,b"}""",
                """"\uFEFFroot-bom"""",
                """{"s1":{"x":1,"y":2},"s2":{"x":3,"y":4},"s3":{"y":6,"x":5}}""",
                "01",
                ".5",
                "1.",
                "\"raw\nnewline\"",
            )
        val configs = listOf(Ktoon.Default, Ktoon { sortFields = true })
        for (ktoon in configs) {
            for (json in cases) {
                val expected = ktoon.encodeJsonToToon(Json.parseToJsonElement(json))
                val actual = ktoon.encodeJsonToToon(json)
                assertEquals(
                    expected,
                    actual,
                    "Mismatch for json=$json sortFields=${ktoon.configuration.sortFields}",
                )
            }
        }
    }

    @Test
    fun `decimal tokens stop at the delimiter and preserve exact notation boundaries`() {
        val json =
            "[-0,-0.000001,0.0000001,0.00000010,999999999999999999999.01,1000000000000000000000,1.2300E+3]"
        val expected = "[7]: 0,-0.000001,1e-7,1e-7,999999999999999999999.01,1e+21,1230"
        assertEquals(expected, Ktoon.Default.encodeJsonToToon(json))
        assertEquals(expected, Ktoon.Default.encodeJsonToToon(Json.parseToJsonElement(json)))
    }

    @Test
    fun `malformed json falls back to serialization exception`() {
        val malformed =
            listOf(
                "",
                "   ",
                "[1, 2,]",
                """{"a": 1,}""",
                "true false",
                """{"a": "\x"}""",
                """{"a": "\u12"}""",
                "{",
            )
        for (bad in malformed) {
            assertFailsWith<SerializationException>("Expected error for: $bad") {
                Ktoon.Default.encodeJsonToToon(bad)
            }
        }
    }

    @Test
    fun `unpaired surrogate in json string throws KtoonEncodingException`() {
        assertFailsWith<KtoonEncodingException> {
            Ktoon.Default.encodeJsonToToon("""{"bad":"\uD800"}""")
        }
    }

    @Test
    fun `unpaired surrogate discarded by a duplicate key is not an error`() {
        for (bad in listOf("\\uD800", "\uD800")) {
            assertEquals("a: ok", Ktoon.Default.encodeJsonToToon("""{"a":"$bad","a":"ok"}"""))
        }
    }

    @Test
    fun `json syntax error wins over an earlier unpaired surrogate`() {
        for (bad in listOf("\\uD800", "\uD800")) {
            val json = """["$bad", 1"""
            val expected = assertFailsWith<SerializationException> { Json.parseToJsonElement(json) }
            val actual =
                assertFailsWith<SerializationException> { Ktoon.Default.encodeJsonToToon(json) }
            assertEquals(expected::class, actual::class)
            assertEquals(expected.message, actual.message)
        }
    }

    @Test
    fun `array of objects with nullable list field stays tabular when all null`() {
        val allNull = listOf(WithNullableList(1, null), WithNullableList(2, null))
        assertEquals(
            "[2]{id,tags}:\n  1,null\n  2,null",
            Ktoon.Default.encodeToString(allNull),
        )

        val mixed = listOf(WithNullableList(1, null), WithNullableList(2, listOf("a")))
        assertEquals(
            "[2]:\n  - id: 1\n    tags: null\n  - id: 2\n    tags[1]: a",
            Ktoon.Default.encodeToString(mixed),
        )

        val nonNull =
            listOf(WithNonNullableList(1, listOf("x", "y")), WithNonNullableList(2, emptyList()))
        assertEquals(
            "[2]:\n  - id: 1\n    tags[2]: x,y\n  - id: 2\n    tags: []",
            Ktoon.Default.encodeToString(nonNull),
        )
    }

    @Test
    fun `shortest decimal formatting handles cross-platform boundary values`() {
        val samples =
            listOf(
                0.0 to "0",
                -0.0 to "0",
                0.1 to "0.1",
                0.3 to "0.3",
                1e-6 to "0.000001",
                1e-7 to "1e-7",
                1e20 to "100000000000000000000",
                1e21 to "1e+21",
                Double.MIN_VALUE to "5e-324",
                Double.MAX_VALUE to "1.7976931348623157e+308",
                Double.NaN to "null",
                Double.POSITIVE_INFINITY to "null",
            )
        for ((value, expected) in samples) {
            assertEquals(expected, NumberNormalizer.normalize(value), "Double value=$value")
        }
        assertEquals("1e-45", NumberNormalizer.normalize(Float.MIN_VALUE))
        assertEquals("3.4028235e+38", NumberNormalizer.normalize(Float.MAX_VALUE))
    }
}
