package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

class KeyQuotingTest {
    @Serializable private data class Label(@SerialName("\"name\"") val name: String)

    @Serializable
    private data class Record(
        @SerialName("a:b") val label: Label,
        @SerialName("empty[]") val empty: List<Int>,
        @SerialName("items[2]") val items: List<Int>,
    )

    @Test
    fun `streamed and captured fields escape raw names exactly once`() {
        val record = Record(Label("true"), emptyList(), listOf(1, 2))
        val expected =
            """
            "a:b":
              "\"name\"": "true"
            "empty[]": []
            "items[2]"[2]: 1,2
            """
                .trimIndent()

        for (toon in listOf(Ktoon.Default, Ktoon { sortFields = true })) {
            assertEquals(expected, toon.encodeToString(record))
            assertEquals(record, toon.decodeFromString<Record>(expected))
        }
    }

    @Test
    fun `map keys keep their spelling in ordinary fields and keyed tables`() {
        val toon = Ktoon.Default
        val names = linkedMapOf("\"first\"" to "one", "true" to "two")
        assertEquals("\"\\\"first\\\"\": one\ntrue: two", toon.encodeToString(names))

        val labels = names.mapValues { Label(it.value) }
        val expected =
            """
            [2:]{"\"name\""}:
              "\"first\"": one
              true: two
            """
                .trimIndent()
        assertEquals(expected, toon.encodeToString(labels))
        assertEquals(labels, toon.decodeFromString<Map<String, Label>>(expected))
    }
}
