package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonEncodingException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.serializer

class StreamingParityTest {
    @Serializable private data class Point(val y: Double, val x: Int)

    @Serializable private data class Row(val label: String?, val point: Point)

    // Same descriptor and output, but only the generated serializer guarantees field order.
    private val generated = serializer<Row>()
    private val captured = object : KSerializer<Row> by generated {}
    private val rows =
        listOf(
            Row("1e+3", Point(1e-7, 2)),
            Row(null, Point(-0.0, 3)),
            Row("a,\t|🚀", Point(1e21, 4)),
        )
    private val entries = rows.indices.associate { "key $it" to rows[it] }

    @Test
    fun `streaming and captured tables agree for all delimiters`() {
        for (delimiter in KtoonConfiguration.Delimiter.entries) {
            val toon = Ktoon(KtoonConfiguration(delimiter = delimiter, indentSize = 3))
            assertEquals(
                toon.encodeToString(ListSerializer(captured), rows),
                toon.encodeToString(ListSerializer(generated), rows),
            )
            assertEquals(
                toon.encodeToString(MapSerializer(String.serializer(), captured), entries),
                toon.encodeToString(MapSerializer(String.serializer(), generated), entries),
            )
        }
    }

    @Test
    fun `omitting fields in later rows keeps names paired with values`() {
        @Serializable data class Item(val id: Int, val z: Int = 0, val a: Int = 0)

        val items = listOf(Item(1, 2, 3), Item(4, a = 5), Item(6), Item(7, 8, 9))
        val json = """[{"id":1,"z":2,"a":3},{"id":4,"a":5},{"id":6},{"id":7,"z":8,"a":9}]"""
        for (sort in listOf(false, true)) {
            val toon = Ktoon {
                encodeDefaults = false
                sortFields = sort
            }
            assertEquals(toon.encodeJsonToToon(json), toon.encodeToString(items))
        }
    }

    @Test
    fun `nested rows enforce the same depth limit with either serializer`() {
        val shallow = Ktoon { maxNestingDepth = 2 }
        for (row in listOf(generated, captured)) {
            assertFailsWith<KtoonEncodingException> {
                shallow.encodeToString(ListSerializer(row), rows)
            }
            assertFailsWith<KtoonEncodingException> {
                shallow.encodeToString(MapSerializer(String.serializer(), row), entries)
            }
        }
    }
}
