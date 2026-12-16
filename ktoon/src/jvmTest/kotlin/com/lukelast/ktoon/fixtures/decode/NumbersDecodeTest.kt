package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.Serializable

/**
 * Tests from numbers.json fixture - Number decoding edge cases: trailing zeros, exponent forms,
 * negative zero.
 */
class NumbersDecodeTest {

    private val fixture = "numbers"

    @Test
    fun `parses number with trailing zeros in fractional part`() {
        @Serializable data class Value(val value: Double)
        runFixtureDecodeTest<Value>(fixture)
    }

    @Test
    fun `parses negative number with positive exponent`() {
        @Serializable data class Value(val value: Int)
        assertTypedDecode<Value>("value: -1E+03", """{"value":-1000}""")
    }

    @Test
    fun `parses lowercase exponent`() {
        @Serializable data class Value(val value: Int)
        assertTypedDecode<Value>("value: 2.5e2", """{"value":250}""")
    }

    @Test
    fun `parses uppercase exponent with negative sign`() {
        @Serializable data class Value(val value: Double)
        assertTypedDecode<Value>("value: 3E-02", """{"value":0.03}""")
    }

    @Test
    fun `parses negative zero as zero`() {
        @Serializable data class Value(val a: Int, val b: Int)
        runFixtureDecodeTest<Value>(fixture)
    }

    @Test
    fun `parses negative zero with fractional part`() {
        @Serializable data class Value(val value: Int)
        assertTypedDecode<Value>("value: -0.0", """{"value":0}""")
    }

    @Test
    fun `parses array with mixed numeric forms`() {
        // Note: all numbers are getting parsed to doubles.
        @Serializable data class Nums(val nums: List<Double>)
        runFixtureDecodeTest<Nums>(fixture)
    }

    @Test
    fun `treats leading zero as string not number`() {
        @Serializable data class Value(val value: String)
        runFixtureDecodeTest<Value>(fixture)
    }

    @Test
    fun `parses very small exponent`() {
        @Serializable data class Value(val value: Double)
        assertTypedDecode<Value>("value: 1e-10", """{"value":1e-10}""")
    }

    @Test
    fun `parses integer with positive exponent`() {
        @Serializable data class Value(val value: Int)
        assertTypedDecode<Value>("value: 5E+00", """{"value":5}""")
    }

    @Test
    fun `parses exponent notation`() {
        runFixtureDecodeTest<Int>(fixture)
    }

    @Test
    fun `parses exponent notation with uppercase E`() {
        assertTypedDecode<Int>("1E+6", "1000000")
    }

    @Test
    fun `parses negative exponent notation`() {
        assertTypedDecode<Double>("-1e-3", "-0.001")
    }

    @Test
    fun `treats unquoted leading-zero number as string`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `treats unquoted multi-leading-zero as string`() {
        assertTypedDecode<String>("007", "\"007\"")
    }

    @Test
    fun `treats unquoted octal-like as string`() {
        assertTypedDecode<String>("0123", "\"0123\"")
    }

    @Test
    fun `treats leading-zeros in array as strings`() {
        @Serializable data class Nums(val nums: List<String>)
        runFixtureDecodeTest<Nums>(fixture)
    }

    @Test
    fun `parses zero with exponent as number`() {
        @Serializable data class Value(val value: Int)
        runFixtureDecodeTest<Value>(fixture)
    }

    @Test
    fun `parses negative zero with exponent as number`() {
        @Serializable data class Value(val value: Int)
        assertTypedDecode<Value>("value: -0e1", """{"value":0}""")
    }

    @Test
    fun `treats unquoted negative leading-zero number as string`() {
        runFixtureDecodeTest<String>(fixture)
    }

    @Test
    fun `treats negative leading-zeros in array as strings`() {
        @Serializable data class Nums(val nums: List<String>)
        assertTypedDecode<Nums>("nums[2]: -05,-007", """{"nums":["-05","-007"]}""")
    }
}
