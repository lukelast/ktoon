package com.lukelast.ktoon

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Malformed headers are syntax errors in both modes (§6, §14.2). */
class KtoonArrayHeaderEdgeCasesTest {

    private val strict = Ktoon()
    private val lenient = Ktoon { strictMode = false }

    @Test
    fun `negative length is rejected in both modes`() {
        @Serializable data class Root(@SerialName("foo[-3]") val v: Int)

        assertFailsWith<KtoonException> { strict.decodeFromString<Root>("foo[-3]: 42") }
        assertFailsWith<KtoonException> { lenient.decodeFromString<Root>("foo[-3]: 42") }
    }

    @Test
    fun `empty brackets are rejected in both modes`() {
        @Serializable data class Root(@SerialName("foo[]") val v: String)

        assertFailsWith<KtoonException> { strict.decodeFromString<Root>("foo[]: hello") }
        assertFailsWith<KtoonException> { lenient.decodeFromString<Root>("foo[]: hello") }
    }

    @Test
    fun `positive signed length is rejected in both modes`() {
        @Serializable data class Root(@SerialName("foo[+3]") val v: Int)

        assertFailsWith<KtoonException> { strict.decodeFromString<Root>("foo[+3]: 42") }
        assertFailsWith<KtoonException> { lenient.decodeFromString<Root>("foo[+3]: 42") }
    }

    @Test
    fun `positive signed length with delimiter marker is rejected in both modes`() {
        @Serializable data class Root(@SerialName("foo[+2|]") val v: String)

        assertFailsWith<KtoonException> { strict.decodeFromString<Root>("foo[+2|]: hello") }
        assertFailsWith<KtoonException> { lenient.decodeFromString<Root>("foo[+2|]: hello") }
    }

    @Test
    fun `whitespace between closing bracket and opening brace errors in strict mode`() {
        @Serializable data class Item(val a: Int, val b: String)

        @Serializable data class Root(val items: List<Item>)

        val input = "items[2] {a,b}:\n  1,Ada\n  2,Bob"
        assertFailsWith<KtoonException> { strict.decodeFromString<Root>(input) }
    }

    @Test
    fun `whitespace between closing brace and colon errors in strict mode`() {
        @Serializable data class Item(val a: Int, val b: String)

        @Serializable data class Root(val items: List<Item>)

        val input = "items[2]{a,b} :\n  1,Ada\n  2,Bob"
        assertFailsWith<KtoonException> { strict.decodeFromString<Root>(input) }
    }
}
