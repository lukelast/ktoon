package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test

/**
 * Tests from primitives.json fixture - Primitive value decoding: strings, numbers, booleans, null,
 * unescaping.
 */
class PrimitivesDecodeTest {

    private val fixture = "primitives"

    @Test
    fun `parses safe unquoted string`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses unquoted string with underscore and numbers`() {
        assertTypedDecode<String>("Ada_99", "\"Ada_99\"")
    }

    @Test
    fun `parses empty quoted string`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses quoted string with newline escape`() {
        assertTypedDecode<String>("\"line1\\nline2\"", "\"line1\\nline2\"")
    }

    @Test
    fun `parses quoted string with tab escape`() {
        assertTypedDecode<String>("\"tab\\there\"", "\"tab\\there\"")
    }

    @Test
    fun `parses quoted string with carriage return escape`() {
        assertTypedDecode<String>("\"return\\rcarriage\"", "\"return\\rcarriage\"")
    }

    @Test
    fun `parses quoted string with backslash escape`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses quoted string with escaped quotes`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses Unicode string`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses Chinese characters`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses emoji`() {
        assertTypedDecode<String>("🚀", "\"🚀\"")
    }

    @Test
    fun `parses string with emoji and spaces`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `parses positive integer`() {
        runFixtureDecodeTest<Int>(fixture)
    }

    @Test
    fun `parses decimal number`() {
        runFixtureDecodeTest<Double>(fixture)
    }

    @Test
    fun `parses negative integer`() {
        runFixtureDecodeTest<Int>(fixture)
    }

    @Test
    fun `parses true`() {
        runFixtureDecodeTest<Boolean>(fixture)
    }

    @Test
    fun `parses false`() {
        runFixtureDecodeTest<Boolean>(fixture)
    }

    @Test
    fun `parses null`() {
        runFixtureDecodeTest<String?>(fixture)
    }

    @Test
    fun `respects ambiguity quoting for true`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `respects ambiguity quoting for false`() {
        assertTypedDecode<String>("\"false\"", "\"false\"")
    }

    @Test
    fun `respects ambiguity quoting for null`() {
        assertTypedDecode<String>("\"null\"", "\"null\"")
    }

    @Test
    fun `respects ambiguity quoting for integer`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `respects ambiguity quoting for negative decimal`() {
        assertTypedDecode<String>("\"-3.14\"", "\"-3.14\"")
    }

    @Test
    fun `respects ambiguity quoting for scientific notation`() {
        assertTypedDecode<String>("\"1e-6\"", "\"1e-6\"")
    }

    @Test
    fun `respects ambiguity quoting for leading-zero`() {
        assertTypedDecode<String>("\"05\"", "\"05\"")
    }
}
