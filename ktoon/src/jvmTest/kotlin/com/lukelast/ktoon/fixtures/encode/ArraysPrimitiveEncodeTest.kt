package com.lukelast.ktoon.fixtures.encode

import com.lukelast.ktoon.fixtures.assertTypedEncode
import com.lukelast.ktoon.fixtures.runFixtureEncodeTest
import kotlin.test.Ignore
import kotlin.test.Test
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Tests from arrays-primitive.json fixture - Primitive array encoding: inline arrays of strings,
 * numbers, booleans.
 */
class ArraysPrimitiveEncodeTest {

    private val fixture = "arrays-primitive"

    @Test
    fun `encodes string arrays inline`() {
        @Serializable data class Tags(val tags: List<String>)

        assertTypedEncode<Tags>("tags[2]: reading,gaming", """{"tags":["reading","gaming"]}""")
    }

    @Test
    fun `encodes number arrays inline`() {
        @Serializable data class Nums(val nums: List<Int>)

        assertTypedEncode<Nums>("nums[3]: 1,2,3", """{"nums":[1,2,3]}""")
    }

    @Test
    @Ignore
    fun `encodes mixed primitive arrays inline`() {
        @Serializable data class Data(val data: List<JsonElement>)

        runFixtureEncodeTest<Data>(fixture)
    }

    @Test
    fun `encodes empty arrays`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }

    @Test
    fun `encodes empty string keys for inline arrays`() {
        @Serializable data class Root(@SerialName("") val empty: List<Int>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes empty string keys for empty arrays`() {
        @Serializable data class Root(@SerialName("") val empty: List<String>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes empty string in single-item array`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }

    @Test
    fun `encodes empty string in multi-item array`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }

    @Test
    fun `encodes whitespace-only strings in arrays`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }

    @Test
    fun `quotes array strings with comma`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }

    @Test
    fun `quotes strings that look like literals or numbers in arrays`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }

    @Test
    fun `quotes strings with structural meanings in arrays`() {
        @Serializable data class Items(val items: List<String>)

        runFixtureEncodeTest<Items>(fixture)
    }
}
