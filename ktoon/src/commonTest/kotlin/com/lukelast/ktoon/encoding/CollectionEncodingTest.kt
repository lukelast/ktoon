package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonEncodingException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.buildSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.encodeCollection
import kotlinx.serialization.encoding.encodeStructure
import kotlinx.serialization.serializer

class CollectionEncodingTest {
    @Serializable private data class Row(val a: Int, val b: Int)

    // Reuse the generated descriptor but vary the order in which fields are emitted.
    private object RowSerializer : KSerializer<Row> by serializer<Row>() {
        override fun serialize(encoder: Encoder, value: Row) {
            encoder.encodeStructure(descriptor) {
                if (value.a < 20) encodeIntElement(descriptor, 0, value.a)
                encodeIntElement(descriptor, 1, value.b)
                if (value.a >= 20) encodeIntElement(descriptor, 0, value.a)
            }
        }
    }

    @Serializable private data class Nested(@Serializable(with = RowSerializer::class) val row: Row)

    private object LowercaseKey : KSerializer<String> by String.serializer() {
        override fun serialize(encoder: Encoder, value: String) =
            encoder.encodeString(value.lowercase())
    }

    /** Declares a string but writes an object for negative values. */
    private object StringOrObject : KSerializer<Int> {
        override val descriptor = PrimitiveSerialDescriptor("StringOrObject", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: Int) =
            if (value < 0) encoder.encodeSerializableValue(serializer<One>(), One(value))
            else encoder.encodeString("s$value")

        override fun deserialize(decoder: Decoder): Int = error("Not used")
    }

    // One field, so flattening it would keep the cell count right and go unnoticed.
    @Serializable private data class One(val x: Int)

    private object UIntOrObject : KSerializer<UInt> by UInt.serializer() {
        override fun serialize(encoder: Encoder, value: UInt) {
            if (value == 0u) encoder.encodeSerializableValue(serializer<One>(), One(0))
            else UInt.serializer().serialize(encoder, value)
        }
    }

    @Serializable
    private data class UnsignedRow(@Serializable(with = UIntOrObject::class) val n: UInt)

    @Serializable
    private data class MixedRow(
        val one: One,
        @Serializable(with = StringOrObject::class) val v: Int,
        @Serializable(with = StringOrObject::class) val n: Int?,
    )

    /**
     * Writes [One] under a contextual descriptor, either through its own serializer or directly.
     */
    @OptIn(InternalSerializationApi::class)
    private class ContextualOne(private val delegate: Boolean) : KSerializer<One> {
        override val descriptor =
            buildSerialDescriptor("ContextualOne", SerialKind.CONTEXTUAL) { element<Int>("x") }

        override fun serialize(encoder: Encoder, value: One) =
            if (delegate) encoder.encodeSerializableValue(serializer<One>(), value)
            else encoder.encodeStructure(descriptor) { encodeIntElement(descriptor, 0, value.x) }

        override fun deserialize(decoder: Decoder): One = error("Not used")
    }

    /** Writes [declaredSize] in place of the real size. */
    private class MisreportedSize(private val declaredSize: Int) :
        KSerializer<List<Int>> by ListSerializer(Int.serializer()) {
        override fun serialize(encoder: Encoder, value: List<Int>) {
            encoder.encodeCollection(descriptor, declaredSize) {
                value.forEachIndexed { i, v -> encodeIntElement(descriptor, i, v) }
            }
        }
    }

    @Serializable private data class Tagged(val id: Int, val tags: List<String>)

    /** Declares an object with a list field but writes a string. */
    private object TaggedAsString : KSerializer<Tagged> by serializer<Tagged>() {
        override fun serialize(encoder: Encoder, value: Tagged) =
            encoder.encodeString("item-${value.id}")
    }

    private val toon = Ktoon.Default
    private val first = Row(10, 11)
    private val second = Row(20, 21)

    private fun assertKeyCollision(encode: () -> String) {
        val error = assertFailsWith<KtoonEncodingException> { encode() }
        assertEquals("Map keys collapsed to the same TOON property name 'a'", error.message)
    }

    @Test
    fun `an object from a primitive serializer is rejected instead of flattened`() {
        val row = serializer<MixedRow>()
        val good = MixedRow(One(1), 2, null)
        assertEquals(
            "[2]{one{x},v,n}:\n  1,s2,null\n  1,s2,s3",
            toon.encodeToString(ListSerializer(row), listOf(good, good.copy(n = 3))),
        )
        assertEquals(
            "[2]: s1,s2",
            toon.encodeToString(ListSerializer(StringOrObject), listOf(1, 2)),
        )

        val rejected =
            listOf<() -> String>(
                { toon.encodeToString(ListSerializer(StringOrObject), listOf(1, -1)) },
                { toon.encodeToString(ListSerializer(StringOrObject.nullable), listOf(null, -1)) },
                { toon.encodeToString(ListSerializer(row), listOf(good, good.copy(v = -1))) },
                { toon.encodeToString(ListSerializer(row), listOf(good, good.copy(n = -1))) },
                {
                    toon.encodeToString(
                        MapSerializer(String.serializer(), row),
                        linkedMapOf("a" to good, "b" to good.copy(v = -1)),
                    )
                },
            )
        for (encode in rejected) assertFailsWith<KtoonEncodingException> { encode() }
    }

    @Test
    fun `a primitive from an object serializer is rejected in a list-form array`() {
        val error =
            assertFailsWith<KtoonEncodingException> {
                toon.encodeToString(ListSerializer(TaggedAsString), listOf(Tagged(1, emptyList())))
            }
        assertEquals(
            "Cannot write a primitive value here: its serializer's descriptor declares an object",
            error.message,
        )
    }

    @Test
    fun `unsigned columns reject objects in tabular arrays and keyed tables`() {
        val good = UnsignedRow(UInt.MAX_VALUE)
        val bad = UnsignedRow(0u)
        assertEquals("[1]{n}:\n  4294967295", toon.encodeToString(listOf(good)))
        assertFailsWith<KtoonEncodingException> { toon.encodeToString(listOf(good, bad)) }
        assertFailsWith<KtoonEncodingException> {
            toon.encodeToString(linkedMapOf("a" to good, "b" to bad))
        }
    }

    @Test
    fun `structures with a contextual descriptor are rejected unless they delegate`() {
        val one = One(1)
        fun encodings(serializer: KSerializer<One>) =
            listOf<() -> String>(
                { toon.encodeToString(serializer, one) },
                { toon.encodeToString(ListSerializer(serializer), listOf(one, one)) },
                {
                    toon.encodeToString(
                        MapSerializer(String.serializer(), serializer),
                        linkedMapOf("a" to one, "b" to one),
                    )
                },
            )
        assertEquals(
            listOf("x: 1", "[2]{x}:\n  1\n  1", "[2:]{x}:\n  a: 1\n  b: 1"),
            encodings(ContextualOne(delegate = true)).map { it() },
        )
        for (encode in encodings(ContextualOne(delegate = false))) {
            val error = assertFailsWith<KtoonEncodingException> { encode() }
            assertNull(error.cause)
        }
    }

    @Test
    fun `custom collections are counted instead of trusting their declared size`() {
        val values = listOf(1, 2)
        for (declared in listOf(-1, 0, 1, 3, Int.MAX_VALUE)) {
            val serializer = MisreportedSize(declared)
            assertEquals("[2]: 1,2", toon.encodeToString(serializer, values), "size=$declared")
            assertEquals(
                "a[2]: 1,2",
                toon.encodeToString(
                    MapSerializer(String.serializer(), serializer),
                    mapOf("a" to values),
                ),
            )
            assertEquals(
                "[1]:\n  - [2]: 1,2",
                toon.encodeToString(ListSerializer(serializer), listOf(values)),
            )
        }
    }

    @Test
    fun `tabular rows follow the first row's field order`() {
        val serializer = ListSerializer(RowSerializer)
        assertEquals(
            "[2]{a,b}:\n  10,11\n  20,21",
            toon.encodeToString(serializer, listOf(first, second)),
        )
        assertEquals(
            "[2]{b,a}:\n  21,20\n  11,10",
            toon.encodeToString(serializer, listOf(second, first)),
        )
    }

    @Test
    fun `custom collections may change serializer after the first row`() {
        val serializer =
            object : KSerializer<List<Row>> by ListSerializer(serializer<Row>()) {
                override fun serialize(encoder: Encoder, value: List<Row>) {
                    encoder.encodeCollection(descriptor, value.size) {
                        encodeSerializableElement(descriptor, 0, serializer<Row>(), value[0])
                        encodeSerializableElement(descriptor, 1, RowSerializer, value[1])
                    }
                }
            }
        assertEquals(
            "[2]{a,b}:\n  10,11\n  20,21",
            toon.encodeToString(serializer, listOf(first, second)),
        )
    }

    @Test
    fun `keyed rows follow the first value's field order`() {
        val serializer = MapSerializer(String.serializer(), RowSerializer)
        val rows = linkedMapOf("x" to second, "y" to first)
        assertEquals("[2:]{b,a}:\n  x: 21,20\n  y: 11,10", toon.encodeToString(serializer, rows))
    }

    @Test
    fun `nested field groups honor custom field order`() {
        val rows = listOf(Nested(second), Nested(first))
        assertEquals("[2]{row{b,a}}:\n  21,20\n  11,10", toon.encodeToString(rows))
    }

    @Test
    fun `captured string maps preserve custom serializers for nested values`() {
        val serializer = ListSerializer(MapSerializer(String.serializer(), RowSerializer))
        val rows = listOf(mapOf("item" to second), mapOf("item" to first))
        assertEquals(
            "[2]{item{b,a}}:\n  21,20\n  11,10",
            toon.encodeToString(serializer, rows),
        )
        val nested =
            MapSerializer(String.serializer(), MapSerializer(LowercaseKey, Int.serializer()))
        assertKeyCollision {
            toon.encodeToString(
                ListSerializer(nested),
                listOf(mapOf("k" to mapOf("A" to 1, "a" to 2))),
            )
        }
    }

    @Test
    fun `empty captured maps preserve their position and count towards nesting`() {
        val rows = listOf(emptyMap(), mapOf("a" to 1), emptyMap())
        assertEquals("[3]:\n  -\n  - a: 1\n  -", toon.encodeToString(rows))
        val shallow = Ktoon { maxNestingDepth = 1 }
        assertFailsWith<KtoonEncodingException> {
            shallow.encodeToString(listOf(emptyMap<String, Int>()))
        }
    }

    @Test
    fun `direct maps reject collisions after string key serialization`() {
        val serializer = MapSerializer(LowercaseKey, Int.serializer())
        assertKeyCollision {
            toon.encodeToString(serializer, linkedMapOf("A" to 1, "a" to 2))
        }
        assertEquals("a: 1\nb: 2", toon.encodeToString(serializer, linkedMapOf("A" to 1, "B" to 2)))
    }

    @Test
    fun `captured maps reject collisions after string key serialization`() {
        val serializer = ListSerializer(MapSerializer(LowercaseKey, Int.serializer()))
        assertKeyCollision {
            toon.encodeToString(serializer, listOf(linkedMapOf("A" to 1, "a" to 2)))
        }
    }

    @Test
    fun `keyed tables reject collisions after string key serialization`() {
        val serializer = MapSerializer(LowercaseKey, serializer<Row>())
        assertKeyCollision {
            toon.encodeToString(serializer, linkedMapOf("A" to first, "a" to second))
        }
    }
}
