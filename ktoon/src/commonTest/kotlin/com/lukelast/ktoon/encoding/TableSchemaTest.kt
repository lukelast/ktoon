package com.lukelast.ktoon.encoding

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Table eligibility and column order under §9.3 and §9.5. */
class TableSchemaTest {

    private fun structure(vararg names: String): EncodedElement.Structure =
        EncodedElement.Structure(names.map { it to EncodedElement.Primitive("1") })

    @Test
    fun `an element repeating a field name is not tabular`() {
        // §9.3: all objects must share one key set, and a repeated name means one is missing.
        assertNull(detectTabularSchema(listOf(structure("a", "b"), structure("a", "a"))))
    }

    @Test
    fun `an entry value repeating a field name is not keyed tabular`() {
        val entries =
            listOf<Pair<String, EncodedElement>>(
                "x" to structure("a", "b"),
                "y" to structure("a", "a"),
            )
        assertNull(detectKeyedSchema(entries))
    }

    @Test
    fun `a nested column repeating a field name is not tabular`() {
        val first = EncodedElement.Structure(listOf("n" to structure("a", "b")))
        val second = EncodedElement.Structure(listOf("n" to structure("a", "a")))
        assertNull(detectTabularSchema(listOf(first, second)))
    }

    @Test
    fun `the same field names in another order stay tabular`() {
        assertNotNull(detectTabularSchema(listOf(structure("a", "b"), structure("b", "a"))))
    }

    @Test
    fun `nested columns follow the first row at each level`() {
        val id = EncodedElement.Primitive("1")
        val first = EncodedElement.Structure(listOf("id" to id, "point" to structure("y", "x")))
        val second = EncodedElement.Structure(listOf("point" to structure("x", "y"), "id" to id))

        val columns = assertNotNull(detectTabularSchema(listOf(first, second)))
        assertEquals(listOf("id", "point"), columns.map { it.name })
        assertNull(columns.first().children)
        val children = assertNotNull(columns.last().children)
        assertEquals(listOf("y", "x"), children.map { it.name })
    }

    @Test
    fun `one row qualifies for an array but one entry cannot form a keyed table`() {
        val row = structure("a")
        assertNotNull(detectTabularSchema(listOf(row)))
        assertNull(detectKeyedSchema(listOf("only" to row)))
    }

    @Test
    fun `mixing a primitive and a nested object disqualifies both table forms`() {
        val first = structure("value")
        val second = EncodedElement.Structure(listOf("value" to structure("id")))
        assertNull(detectTabularSchema(listOf(first, second)))
        assertNull(detectKeyedSchema(listOf("a" to first, "b" to second)))
    }

    @Test
    fun `a wide table is detected without rescanning each object per field`() {
        // Scanning an object's entries per field made detection quadratic in the field count,
        // which a table this wide turns into hundreds of millions of comparisons.
        val width = 5_000
        val names = List(width) { "f$it" }
        val first = EncodedElement.Structure(names.map { it to EncodedElement.Primitive("1") })
        val second =
            EncodedElement.Structure(names.reversed().map { it to EncodedElement.Primitive("2") })
        val columns = assertNotNull(detectTabularSchema(listOf(first, second)))
        assertEquals(width, columns.size)
        assertEquals(names, columns.map { it.name })
    }
}
