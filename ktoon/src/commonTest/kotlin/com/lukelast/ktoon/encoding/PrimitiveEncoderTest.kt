package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonEncodingException
import kotlin.jvm.JvmInline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

class PrimitiveEncoderTest {
    private val toon = Ktoon.Default

    @Serializable private data class Field<T>(val value: T)

    @Serializable
    private enum class Label {
        @SerialName("true") YES,
        @SerialName("a b") TWO_WORDS,
    }

    @Serializable @JvmInline private value class Tag(val text: String)

    private inline fun <reified T> checkPositions(value: T, token: String) {
        val entry = mapOf("value" to value)
        assertEquals(token, toon.encodeToString(value))
        assertEquals("value: $token", toon.encodeToString(Field(value)))
        assertEquals("value: $token", toon.encodeToString(entry))
        assertEquals("[1]: $token", toon.encodeToString(listOf(value)))
        assertEquals("[1]{value}:\n  $token", toon.encodeToString(listOf(Field(value))))
        assertEquals("[1]{value}:\n  $token", toon.encodeToString(listOf(entry)))
    }

    @Test
    fun `primitive values keep the same spelling in direct and captured positions`() {
        checkPositions(true, "true")
        checkPositions(12.toByte(), "12")
        checkPositions((-23).toShort(), "-23")
        checkPositions(42, "42")
        checkPositions(Long.MIN_VALUE, "-9223372036854775808")
        checkPositions(0.1f, "0.1")
        checkPositions(-0.0, "0")
        checkPositions(Double.NaN, "null")
        checkPositions<String?>(null, "null")
        checkPositions("null", "\"null\"")
        checkPositions(',', "\",\"")
    }

    @Test
    fun `enum names and inline strings follow key and value quoting rules`() {
        checkPositions(Label.YES, "\"true\"")
        checkPositions(Tag("1,2"), "\"1,2\"")
        val labels = linkedMapOf(Label.YES to Label.YES, Label.TWO_WORDS to Label.TWO_WORDS)
        assertEquals("true: \"true\"\n\"a b\": a b", toon.encodeToString(labels))
        assertEquals("[1]{true,\"a b\"}:\n  \"true\",a b", toon.encodeToString(listOf(labels)))
    }

    @Test
    fun `character keys and values use the configured delimiter`() {
        val pipe = Ktoon { delimiter = KtoonConfiguration.Delimiter.PIPE }
        val chars = linkedMapOf('|' to '|', ',' to ',')
        assertEquals("\"|\": \"|\"\n\",\": ,", pipe.encodeToString(chars))
        assertEquals("[1|]{\"|\"|\",\"}:\n  \"|\"|,", pipe.encodeToString(listOf(chars)))
    }

    @Test
    fun `floating keys retain their spellings even when values normalize`() {
        val doubles = linkedMapOf(-0.0 to -0.0, Double.NaN to Double.NaN)
        assertEquals("\"-0.0\": 0\nNaN: null", toon.encodeToString(doubles))
        assertEquals("[1]{\"-0.0\",NaN}:\n  0,null", toon.encodeToString(listOf(doubles)))

        val floats = mapOf(Float.NEGATIVE_INFINITY to Float.POSITIVE_INFINITY)
        assertEquals("[1]{\"-Infinity\"}:\n  null", toon.encodeToString(listOf(floats)))
    }

    @Test
    fun `unsigned map keys and values keep their full range in captured rows`() {
        val row = mapOf(UInt.MAX_VALUE to ULong.MAX_VALUE)
        assertEquals(
            "[1]{\"4294967295\"}:\n  18446744073709551615",
            toon.encodeToString(listOf(row)),
        )
    }

    @Test
    fun `direct and captured maps reject structured keys`() {
        val map = mapOf(Field(1) to "one")
        assertFailsWith<KtoonEncodingException> { toon.encodeToString(map) }
        assertFailsWith<KtoonEncodingException> { toon.encodeToString(listOf(map)) }
    }

    @Test
    fun `raw map keys still undergo Unicode validation when written`() {
        val map = mapOf(Char(0xD800).toString() to 1)
        assertFailsWith<KtoonEncodingException> { toon.encodeToString(map) }
        assertFailsWith<KtoonEncodingException> { toon.encodeToString(listOf(map)) }
    }
}
