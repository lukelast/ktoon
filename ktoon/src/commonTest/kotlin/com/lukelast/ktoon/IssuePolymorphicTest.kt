package com.lukelast.ktoon

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

@Serializable
sealed interface Shape {
    @Serializable @SerialName("circle") data class Circle(val r: Int) : Shape

    @Serializable @SerialName("sphere") data class Sphere(val r: Int) : Shape

    @Serializable @SerialName("square") data class Square(val side: Int) : Shape
}

interface Note

@Serializable @SerialName("memo") data class Memo(val text: String) : Note

/** Regression tests for polymorphic values reported in `.workflow/issues`. */
class IssuePolymorphicTest {

    private val ktoon = Ktoon()

    @Serializable data class Holder(val name: String, val shape: Shape)

    @Test
    fun `a sealed value keeps its own object in a field`() {
        val value = Holder("a", Shape.Circle(3))
        val expected = "name: a\nshape:\n  type: circle\n  value:\n    r: 3"
        assertEquals(expected, ktoon.encodeToString(value))
        assertEquals(value, ktoon.decodeFromString<Holder>(expected))
    }

    @Test
    fun `a sealed value round-trips at the root`() {
        val value: Shape = Shape.Square(2)
        val expected = "type: square\nvalue:\n  side: 2"
        assertEquals(expected, ktoon.encodeToString(value))
        assertEquals(value, ktoon.decodeFromString<Shape>(expected))
    }

    @Test
    fun `sealed values round-trip as list elements`() {
        val value = listOf<Shape>(Shape.Circle(1), Shape.Square(2))
        val encoded = ktoon.encodeToString(value)
        assertEquals(value, ktoon.decodeFromString<List<Shape>>(encoded))
    }

    @Test
    fun `uniform sealed map values use a keyed table`() {
        val value = mapOf<String, Shape>("a" to Shape.Circle(1), "b" to Shape.Circle(2))
        val expected = "[2:]{type,value{r}}:\n  a: circle,1\n  b: circle,2"
        assertEquals(expected, ktoon.encodeToString(value))
        assertEquals(value, ktoon.decodeFromString<Map<String, Shape>>(expected))
    }

    @Test
    fun `sealed map values with different fields stay nested`() {
        val value = mapOf<String, Shape>("a" to Shape.Circle(1), "b" to Shape.Square(2))
        val expected =
            "a:\n  type: circle\n  value:\n    r: 1\nb:\n  type: square\n  value:\n    side: 2"
        assertEquals(expected, ktoon.encodeToString(value))
        assertEquals(value, ktoon.decodeFromString<Map<String, Shape>>(expected))
    }

    @Serializable data class ShapePair(val a: Shape, val b: Shape, val label: String = "")

    @Test
    fun `different sealed subtypes can share a table when their serialized fields match`() {
        val format = Ktoon { encodeDefaults = false }
        val value = ShapePair(Shape.Circle(1), Shape.Sphere(2))
        val expected = "[2:]{type,value{r}}:\n  a: circle,1\n  b: sphere,2"
        assertEquals(expected, format.encodeToString(value))
        assertEquals(value, format.decodeFromString<ShapePair>(expected))
    }

    @Serializable data class Drawing(val shapes: Map<String, Shape?>)

    @Test
    fun `a nested map of nullable shapes uses a table only when all values are objects`() {
        val value = Drawing(mapOf("a" to Shape.Circle(1), "b" to Shape.Circle(2)))
        val expected = "shapes[2:]{type,value{r}}:\n  a: circle,1\n  b: circle,2"
        assertEquals(expected, ktoon.encodeToString(value))
        assertEquals(value, ktoon.decodeFromString<Drawing>(expected))

        val withNull = Drawing(mapOf("a" to Shape.Circle(1), "b" to null))
        val nested = "shapes:\n  a:\n    type: circle\n    value:\n      r: 1\n  b: null"
        assertEquals(nested, ktoon.encodeToString(withNull))
        assertEquals(withNull, ktoon.decodeFromString<Drawing>(nested))
    }

    @Serializable data class OpenHolder(val note: @Serializable Note)

    private val openKtoon =
        Ktoon(SerializersModule { polymorphic(Note::class) { subclass(Memo::class) } }) {}

    @Test
    fun `an open polymorphic value keeps its own object`() {
        val value = OpenHolder(Memo("hi"))
        val expected = "note:\n  type: memo\n  value:\n    text: hi"
        assertEquals(expected, openKtoon.encodeToString(value))
        assertEquals(value, openKtoon.decodeFromString<OpenHolder>(expected))
    }

    @Test
    fun `uniform open polymorphic map values use a keyed table`() {
        val serializer = MapSerializer(String.serializer(), PolymorphicSerializer(Note::class))
        val value = mapOf<String, Note>("a" to Memo("hi"), "b" to Memo("bye"))
        val expected = "[2:]{type,value{text}}:\n  a: memo,hi\n  b: memo,bye"
        assertEquals(expected, openKtoon.encodeToString(serializer, value))
        assertEquals(value, openKtoon.decodeFromString(serializer, expected))
    }
}
