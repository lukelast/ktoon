package com.lukelast.ktoon.encoding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Table eligibility and column order under §9.3 and §9.5. */
class TableSchemaTest {

    private fun capturedObject(vararg names: String): CapturedElement.Object =
        CapturedElement.Object(names.map { it to CapturedElement.Primitive("1") })

    @Test
    fun `an element repeating a field name is not tabular`() {
        // §9.3: all objects must share one key set, and a repeated name means one is missing.
        assertNull(detectTabularSchema(listOf(capturedObject("a", "b"), capturedObject("a", "a"))))
    }

    @Test
    fun `an entry value repeating a field name is not keyed tabular`() {
        val entries =
            listOf<Pair<String, CapturedElement>>(
                "x" to capturedObject("a", "b"),
                "y" to capturedObject("a", "a"),
            )
        assertNull(detectKeyedSchema(entries))
    }

    @Test
    fun `a nested column repeating a field name is not tabular`() {
        val first = CapturedElement.Object(listOf("n" to capturedObject("a", "b")))
        val second = CapturedElement.Object(listOf("n" to capturedObject("a", "a")))
        assertNull(detectTabularSchema(listOf(first, second)))
    }

    @Test
    fun `the same field names in another order stay tabular`() {
        assertNotNull(
            detectTabularSchema(listOf(capturedObject("a", "b"), capturedObject("b", "a"))),
        )
    }

    @Test
    fun `nested columns follow the first row at each level`() {
        val id = CapturedElement.Primitive("1")
        val first = CapturedElement.Object(listOf("id" to id, "point" to capturedObject("y", "x")))
        val second = CapturedElement.Object(listOf("point" to capturedObject("x", "y"), "id" to id))

        val columns = assertNotNull(detectTabularSchema(listOf(first, second)))
        assertEquals(listOf("id", "point"), columns.map { it.name })
        assertNull(columns.first().children)
        val children = assertNotNull(columns.last().children)
        assertEquals(listOf("y", "x"), children.map { it.name })
    }

    @Test
    fun `tabular arrays need one row and keyed tables need two entries`() {
        val row = capturedObject("a")
        assertNotNull(detectTabularSchema(listOf(row)))
        assertNull(detectKeyedSchema(listOf("only" to row)))
        assertNotNull(detectKeyedSchema(listOf("first" to row, "second" to row)))
    }

    @Test
    fun `mixing a primitive and a nested object disqualifies both table forms`() {
        val first = capturedObject("value")
        val second = CapturedElement.Object(listOf("value" to capturedObject("id")))
        assertNull(detectTabularSchema(listOf(first, second)))
        assertNull(detectKeyedSchema(listOf("a" to first, "b" to second)))
    }

    @Test
    fun `a wide table is detected without rescanning each object per field`() {
        // Scanning an object's entries per field made detection quadratic in the field count,
        // which a table this wide turns into hundreds of millions of comparisons.
        val width = 5_000
        val names = List(width) { "f$it" }
        val first = CapturedElement.Object(names.map { it to CapturedElement.Primitive("1") })
        val second =
            CapturedElement.Object(names.reversed().map { it to CapturedElement.Primitive("2") })
        val columns = assertNotNull(detectTabularSchema(listOf(first, second)))
        assertEquals(width, columns.size)
        assertEquals(names, columns.map { it.name })
    }
}
