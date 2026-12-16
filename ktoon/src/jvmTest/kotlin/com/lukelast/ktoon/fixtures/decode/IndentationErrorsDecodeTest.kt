package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.assertTypedDecodeError
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Tests from indentation-errors.json fixture - Strict mode indentation validation: non-multiple
 * indentation, tab characters, custom indent sizes.
 */
class IndentationErrorsDecodeTest {
    private val fixture = "indentation-errors"

    @Serializable data class NestedB(val b: Int)

    @Serializable data class NestedA(val a: NestedB)

    @Test
    fun `throws on object field with non-multiple indentation (3 spaces with indentSize 2)`() {
        runFixtureDecodeTest<NestedA>(fixture)
    }

    @Test
    fun `throws on list item with non-multiple indentation (3 spaces with indentSize 2)`() {
        @Serializable data class ListItem(val id: Int)
        @Serializable data class ListResult(val items: List<ListItem>)
        runFixtureDecodeTest<ListResult>(fixture)
    }

    @Test
    fun `throws on non-multiple indentation with custom indentSize 4 (3 spaces)`() {
        assertTypedDecodeError<NestedA>("a:\n   b: 1", indentSize = 4)
    }

    @Test
    fun `accepts correct indentation with custom indentSize (4 spaces with indentSize 4)`() {
        assertTypedDecode<NestedA>("a:\n    b: 1", """{"a":{"b":1}}""", indentSize = 4)
    }

    @Test
    fun `throws on tab character used in indentation`() {
        runFixtureDecodeTest<NestedA>(fixture)
    }

    @Test
    fun `throws on mixed tabs and spaces in indentation`() {
        runFixtureDecodeTest<NestedA>(fixture)
    }

    @Test
    fun `throws on tab at start of line`() {
        runFixtureDecodeTest<Map<String, Int>>(fixture)
    }

    @Test
    fun `accepts tabs in quoted string values`() {
        @Serializable data class WithText(val text: String)
        runFixtureDecodeTest<WithText>(fixture)
    }

    @Test
    fun `accepts tabs in quoted keys`() {
        @Serializable data class WithKeyTab(@SerialName("key\ttab") val keyTab: String)
        runFixtureDecodeTest<WithKeyTab>(fixture)
    }

    @Test
    fun `accepts tabs in quoted array elements`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Test
    fun `accepts non-multiple indentation when strict=false`() {
        assertTypedDecode<NestedA>(
            "a:\n   b: 1",
            """{"a":{"b":1}}""",
            indentSize = 2,
            strict = false,
        )
    }

    @Test
    fun `accepts deeply nested non-multiples when strict=false`() {
        @Serializable data class DeepNestedC(val c: Int)
        @Serializable data class DeepNestedB(val b: DeepNestedC)
        @Serializable data class DeepNestedA(val a: DeepNestedB)
        assertTypedDecode<DeepNestedA>(
            "a:\n   b:\n     c: 1",
            """{"a":{"b":{"c":1}}}""",
            indentSize = 2,
            strict = false,
        )
    }
}
