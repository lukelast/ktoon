package com.lukelast.ktoon

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

class SortedFieldsEncodeTest {

    @Test
    fun `sorts fields alphabetically when enabled`() {
        @Serializable data class User(val id: Int, val name: String, val active: Boolean)

        val user = User(1, "Alice", true)

        val config = KtoonConfiguration(sortFields = true)
        val toon = Ktoon(configuration = config)
        val encoded = toon.encodeToString(user)

        val expected =
            """
            active: true
            id: 1
            name: Alice
            """
                .trimIndent()

        assertEquals(expected, encoded.trim())
    }

    @Test
    fun `preserves order when sortFields is false`() {
        @Serializable data class User(val id: Int, val name: String, val active: Boolean)

        val user = User(1, "Alice", true)

        val config = KtoonConfiguration(sortFields = false)
        val toon = Ktoon(configuration = config)
        val encoded = toon.encodeToString(user)

        val expected =
            """
            id: 1
            name: Alice
            active: true
            """
                .trimIndent()

        assertEquals(expected, encoded.trim())
    }

    @Test
    fun `sorts nested objects`() {
        @Serializable data class Address(val zip: String, val city: String)
        @Serializable data class User(val name: String, val address: Address)

        val user = User("Alice", Address("12345", "Wonderland"))

        val config = KtoonConfiguration(sortFields = true)
        val toon = Ktoon(configuration = config)
        val encoded = toon.encodeToString(user)

        // address comes before name
        // city comes before zip
        val expected =
            """
            address:
              city: Wonderland
              zip: "12345"
            name: Alice
            """
                .trimIndent()

        assertEquals(expected, encoded.trim())
    }

    @Test
    fun `sorts by unquoted serial names after omitting defaults in objects and table rows`() {
        @Serializable
        data class Score(
            val bonus: Int = 0,
            @SerialName("total points") val amount: Int,
            @SerialName("name") val player: String,
        )

        val toon = Ktoon {
            sortFields = true
            encodeDefaults = false
        }
        val score = Score(amount = 3, player = "Amy")
        assertEquals("name: Amy\n\"total points\": 3", toon.encodeToString(score))
        assertEquals("[1]{name,\"total points\"}:\n  Amy,3", toon.encodeToString(listOf(score)))
    }

    @Test
    fun `sorted fields keep polymorphic wrappers and count their nesting depth`() {
        @Serializable data class Drawing(val shape: Shape, val name: String)

        val drawing = Drawing(Shape.Circle(2), "dot")
        val toon = Ktoon {
            sortFields = true
            maxNestingDepth = 3
        }
        val expected = "name: dot\nshape:\n  type: circle\n  value:\n    r: 2"
        assertEquals(expected, toon.encodeToString(drawing))
        assertEquals(drawing, toon.decodeFromString<Drawing>(expected))

        val shallow = Ktoon {
            sortFields = true
            maxNestingDepth = 2
        }
        assertFailsWith<KtoonEncodingException> { shallow.encodeToString(drawing) }
    }

    @Test
    fun `sorted fields keep complete arrays and keyed tables`() {
        @Serializable data class Score(val points: Int)
        @Serializable data class Report(val scores: Map<String, Score>, val rounds: List<Int>)

        val report = Report(linkedMapOf("bob" to Score(3), "amy" to Score(5)), listOf(1, 2))
        val toon = Ktoon { sortFields = true }
        assertEquals(
            "rounds[2]: 1,2\nscores[2:]{points}:\n  bob: 3\n  amy: 5",
            toon.encodeToString(report),
        )
    }

    @Test
    fun `sorted fields keep a nested map with array values in entry order`() {
        @Serializable data class Report(val scores: Map<String, List<Int>>, val name: String)

        val report = Report(linkedMapOf("team b" to listOf(3, 5), "a" to emptyList()), "final")
        val toon = Ktoon { sortFields = true }
        assertEquals(
            "name: final\nscores:\n  \"team b\"[2]: 3,5\n  a: []",
            toon.encodeToString(report),
        )
    }
}
