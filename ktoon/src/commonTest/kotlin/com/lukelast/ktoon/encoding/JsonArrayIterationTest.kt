package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Indexing a linked list is linear, so encoding a [JsonArray] backed by one must only iterate. */
class JsonArrayIterationTest {
    private class IterationOnlyList(private val items: List<JsonElement>) :
        AbstractList<JsonElement>() {
        override val size
            get() = items.size

        // The first element is cheap to reach in any list.
        override fun get(index: Int) =
            if (index == 0) items[0] else error("Indexed access to element $index")

        override fun iterator() = items.iterator()
    }

    private fun JsonElement.iterationOnly(): JsonElement =
        when (this) {
            is JsonArray -> JsonArray(IterationOnlyList(map { it.iterationOnly() }))
            is JsonObject -> JsonObject(mapValues { it.value.iterationOnly() })
            else -> this
        }

    @Test
    fun `every array layout is written without indexed access`() {
        val layouts =
            listOf(
                "[]",
                "[1,2,3]",
                """[{"a":1,"b":2},{"a":3,"b":4}]""",
                """[{"a":1,"b":2},{"b":3,"a":4}]""",
                """[{"a":{"x":1},"b":2},{"a":{"x":3},"b":4}]""",
                """[{"a":1},{"b":2}]""",
                """[1,[2,3],[],{"a":[{"x":1},{"x":2}]}]""",
            )
        for (json in layouts) {
            val tree = Json.parseToJsonElement(json)
            val expected = Ktoon.Default.encodeJsonToToon(tree)
            assertEquals(expected, Ktoon.Default.encodeJsonToToon(tree.iterationOnly()), json)
        }
    }
}
