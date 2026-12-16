package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.assertTypedDecodeError
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.Serializable

/**
 * Tests from blank-lines.json fixture - Blank line handling: strict mode errors on blank lines
 * inside arrays, accepts blank lines outside arrays.
 */
class BlankLinesDecodeTest {

    private val fixture = "blank-lines"

    @Test
    fun `throws on blank line inside list array`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Serializable data class TabularItem(val id: Int)

    @Serializable data class TabularResult(val items: List<TabularItem>)

    @Test
    fun `throws on blank line inside tabular array`() {
        runFixtureDecodeTest<TabularResult>(fixture)
    }

    @Test
    fun `throws on multiple blank lines inside array`() {
        assertTypedDecodeError<Map<String, List<String>>>("items[2]:\n  - a\n\n\n  - b")
    }

    @Test
    fun `throws on blank line with spaces inside array`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Serializable data class NestedItem(val inner: List<String>)

    @Serializable data class OuterResult(val outer: List<NestedItem>)

    @Test
    fun `throws on blank line in nested list array`() {
        runFixtureDecodeTest<OuterResult>(fixture)
    }

    @Serializable data class TwoFields(val a: Int, val b: Int)

    @Test
    fun `accepts blank line between root-level fields`() {
        runFixtureDecodeTest<TwoFields>(fixture)
    }

    @Serializable data class SingleField(val a: Int)

    @Test
    fun `accepts trailing newline at end of file`() {
        @Serializable data class Root(val a: Int, val items: List<Map<String, Int>>)
        runFixtureDecodeTest<Root>(fixture)
    }

    @Test
    fun `accepts multiple trailing newlines`() {
        runFixtureDecodeTest<SingleField>(fixture)
    }

    @Serializable data class WithArray(val items: List<String>, val b: Int)

    @Test
    fun `accepts blank line after array ends`() {
        assertTypedDecode<WithArray>("items[1]:\n  - a\n\nb: 2", """{"items":["a"],"b":2}""")
    }

    @Serializable data class NestedWithBlank(val a: NestedB)

    @Serializable data class NestedB(val b: Int, val c: Int)

    @Test
    fun `accepts blank line between nested object fields`() {
        assertTypedDecode<NestedWithBlank>("a:\n  b: 1\n\n  c: 2", """{"a":{"b":1,"c":2}}""")
    }

    @Test
    fun `ignores blank lines inside list array when strict=false`() {
        assertTypedDecode<Map<String, List<String>>>(
            "items[3]:\n  - a\n\n  - b\n  - c",
            """{"items":["a","b","c"]}""",
            strict = false,
        )
    }

    @Serializable data class TabularWithBlank(val id: Int, val name: String)

    @Serializable data class TabularBlankResult(val items: List<TabularWithBlank>)

    @Test
    fun `ignores blank lines inside tabular array when strict=false`() {
        assertTypedDecode<TabularBlankResult>(
            "items[2]{id,name}:\n  1,Ada\n\n  2,Bob",
            """{"items":[{"id":1,"name":"Ada"},{"id":2,"name":"Bob"}]}""",
            strict = false,
        )
    }

    @Test
    fun `ignores multiple blank lines in arrays when strict=false`() {
        assertTypedDecode<Map<String, List<String>>>(
            "items[2]:\n  - a\n\n\n  - b",
            """{"items":["a","b"]}""",
            strict = false,
        )
    }
}
