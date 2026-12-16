package com.lukelast.ktoon.fixtures.encode

import com.lukelast.ktoon.fixtures.assertTypedEncode
import com.lukelast.ktoon.fixtures.runFixtureEncodeTest
import kotlin.test.Test
import kotlinx.serialization.Serializable

/**
 * Tests from primitives.json fixture - Primitive value encoding: strings, numbers, booleans, null.
 */
class PrimitivesEncodeTest {

    private val fixture = "primitives"

    @Test
    fun `encodes safe strings without quotes`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `encodes safe string with underscore and numbers`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes empty string`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string that looks like true`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string that looks like false`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string that looks like null`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string that looks like integer`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string that looks like negative decimal`() {
        assertTypedEncode<String>("\"-3.14\"", "\"-3.14\"")
    }

    @Test
    fun `quotes string that looks like scientific notation`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string with leading zero`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `escapes newline in string`() {
        assertTypedEncode<String>("\"line1\\nline2\"", "\"line1\\nline2\"")
    }

    @Test
    fun `escapes tab in string`() {
        assertTypedEncode<String>("\"tab\\there\"", "\"tab\\there\"")
    }

    @Test
    fun `escapes carriage return in string`() {
        assertTypedEncode<String>("\"return\\rcarriage\"", "\"return\\rcarriage\"")
    }

    @Test
    fun `escapes backslash in string`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string with array-like syntax`() {
        assertTypedEncode<String>("\"[3]: x,y\"", "\"[3]: x,y\"")
    }

    @Test
    fun `quotes string starting with hyphen-space`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes single hyphen as object value`() {
        @Serializable data class Marker(val marker: String)

        assertTypedEncode<Marker>("marker: \"-\"", """{"marker":"-"}""")
    }

    @Test
    fun `quotes string starting with hyphen as object value`() {
        @Serializable data class Note(val note: String)

        assertTypedEncode<Note>("note: \"- item\"", """{"note":"- item"}""")
    }

    @Test
    fun `quotes single hyphen in array`() {
        @Serializable data class Items(val items: List<String>)

        assertTypedEncode<Items>("items[1]: \"-\"", """{"items":["-"]}""")
    }

    @Test
    fun `quotes leading-hyphen string in array`() {
        @Serializable data class Tags(val tags: List<String>)

        assertTypedEncode<Tags>("tags[3]: a,\"- item\",b", """{"tags":["a","- item","b"]}""")
    }

    @Test
    fun `quotes string with bracket notation`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `quotes string with brace notation`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `encodes Unicode string without quotes`() {
        runFixtureEncodeTest<String>(fixture)
    }

    @Test
    fun `encodes Chinese characters without quotes`() {
        assertTypedEncode<String>("你好", "\"你好\"")
    }

    @Test
    fun `encodes emoji without quotes`() {
        assertTypedEncode<String>("🚀", "\"🚀\"")
    }

    @Test
    fun `encodes string with emoji and spaces`() {
        runFixtureEncodeTest<String>(fixture)
    }

    // Number encoding tests

    @Test
    fun `encodes positive integer`() {
        runFixtureEncodeTest<Int>(fixture)
    }

    @Test
    fun `encodes decimal number`() {
        runFixtureEncodeTest<Double>(fixture)
    }

    @Test
    fun `encodes negative integer`() {
        runFixtureEncodeTest<Int>(fixture)
    }

    @Test
    fun `encodes zero`() {
        runFixtureEncodeTest<Int>(fixture)
    }

    @Test
    fun `encodes negative zero as zero`() {
        runFixtureEncodeTest<Double>(fixture)
    }

    @Test
    fun `encodes large integer without exponent notation`() {
        runFixtureEncodeTest<Int>(fixture)
    }

    @Test
    fun `encodes small decimal without exponent notation`() {
        runFixtureEncodeTest<Double>(fixture)
    }

    @Test
    fun `encodes large number`() {
        runFixtureEncodeTest<Double>(fixture)
    }

    @Test
    fun `encodes MAX_SAFE_INTEGER`() {
        runFixtureEncodeTest<Long>(fixture)
    }

    @Test
    fun `encodes repeating decimal with full precision`() {
        assertTypedEncode<Double>("0.3333333333333333", "0.3333333333333333")
    }

    // Boolean and null encoding tests

    @Test
    fun `encodes true`() {
        runFixtureEncodeTest<Boolean>(fixture)
    }

    @Test
    fun `encodes false`() {
        runFixtureEncodeTest<Boolean>(fixture)
    }

    @Test
    fun `encodes null`() {
        runFixtureEncodeTest<String?>(fixture)
    }
}
