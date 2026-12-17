package com.lukelast.ktoon.encoding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Table eligibility and column order under §9.3 and §9.5. */
class TableSchemaTest {

    private fun capturedObject(vararg names: String): CapturedElement.Object =
        CapturedElement.Object(names.toList(), List(names.size) { "1" })

    private fun capturedObject(vararg entries: Pair<String, Any>): CapturedElement.Object =
        CapturedElement.Object(entries.map { it.first }, entries.map { it.second })

    @Test
    fun `an element repeating a field name is not tabular`() {
        // §9.3: all objects must share one key set, and a repeated name means one is missing.
        assertNull(detectTabularPlan(listOf(capturedObject("a", "b"), capturedObject("a", "a"))))
    }

    @Test
    fun `an entry value repeating a field name is not keyed tabular`() {
        val entries =
            capturedObject(
                "x" to capturedObject("a", "b"),
                "y" to capturedObject("a", "a"),
            )
        assertNull(detectKeyedPlan(entries))
    }

    @Test
    fun `a nested column repeating a field name is not tabular`() {
        val first = capturedObject("n" to capturedObject("a", "b"))
        val second = capturedObject("n" to capturedObject("a", "a"))
        assertNull(detectTabularPlan(listOf(first, second)))
    }

    @Test
    fun `the same field names in another order stay tabular`() {
        assertNotNull(
            detectTabularPlan(listOf(capturedObject("a", "b"), capturedObject("b", "a"))),
        )
    }

    @Test
    fun `nested columns follow the first row at each level`() {
        val first = capturedObject("id" to "1", "point" to capturedObject("y", "x"))
        val second = capturedObject("point" to capturedObject("x", "y"), "id" to "1")

        val columns = assertNotNull(detectTabularPlan(listOf(first, second))).columns
        assertEquals(listOf("id", "point"), columns.map { it.name })
        assertNull(columns.first().children)
        val children = assertNotNull(columns.last().children)
        assertEquals(listOf("y", "x"), children.map { it.name })
    }

    @Test
    fun `tabular arrays need one row and keyed tables need two entries`() {
        val row = capturedObject("a")
        assertNotNull(detectTabularPlan(listOf(row)))
        assertNull(detectKeyedPlan(capturedObject("only" to row)))
        assertNotNull(detectKeyedPlan(capturedObject("first" to row, "second" to row)))
    }

    @Test
    fun `mixing a primitive and a nested object disqualifies both table forms`() {
        val first = capturedObject("value")
        val second = capturedObject("value" to capturedObject("id"))
        assertNull(detectTabularPlan(listOf(first, second)))
        assertNull(detectKeyedPlan(capturedObject("a" to first, "b" to second)))
    }

    @Test
    fun `a wide table is detected without rescanning each object per field`() {
        // Scanning an object's entries per field made detection quadratic in the field count,
        // which a table this wide turns into hundreds of millions of comparisons.
        val width = 5_000
        val names = List(width) { "f$it" }
        val first = CapturedElement.Object(names, List(width) { "1" })
        val second = CapturedElement.Object(names.reversed(), List(width) { "2" })
        val columns = assertNotNull(detectTabularPlan(listOf(first, second))).columns
        assertEquals(width, columns.size)
        assertEquals(names, columns.map { it.name })
    }
}
