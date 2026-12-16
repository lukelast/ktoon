package com.lukelast.ktoon.fixtures.encode

import com.lukelast.ktoon.fixtures.assertTypedEncode
import com.lukelast.ktoon.fixtures.runFixtureEncodeTest
import kotlin.test.Test
import kotlinx.serialization.Serializable

/**
 * Tests from delimiters.json fixture - Delimiter options: tab and pipe delimiters, delimiter-aware
 * quoting.
 */
class DelimitersEncodeTest {

    private val fixture = "delimiters"

    @Test
    fun `encodes primitive arrays with tab delimiter`() {
        @Serializable data class Root(val tags: List<String>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes primitive arrays with pipe delimiter`() {
        @Serializable data class Root(val tags: List<String>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes primitive arrays with comma delimiter`() {
        @Serializable data class Root(val tags: List<String>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes tabular arrays with tab delimiter`() {
        @Serializable data class Item(val sku: String, val qty: Int, val price: Double)

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes tabular arrays with pipe delimiter`() {
        @Serializable data class Item(val sku: String, val qty: Int, val price: Double)

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes nested arrays with tab delimiter`() {
        @Serializable data class Root(val pairs: List<List<String>>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes nested arrays with pipe delimiter`() {
        @Serializable data class Root(val pairs: List<List<String>>)

        assertTypedEncode<Root>(
            "pairs[2|]:\n  - [2|]: a|b\n  - [2|]: c|d",
            """{"pairs":[["a","b"],["c","d"]]}""",
            delimiter = "|",
        )
    }

    @Test
    fun `encodes root-level array with tab delimiter`() {
        runFixtureEncodeTest<List<String>>(fixture)
    }

    @Test
    fun `encodes root-level array with pipe delimiter`() {
        runFixtureEncodeTest<List<String>>(fixture)
    }

    @Test
    fun `encodes root-level array of objects with tab delimiter`() {
        @Serializable data class Item(val id: Int)

        runFixtureEncodeTest<List<Item>>(fixture)
    }

    @Test
    fun `encodes root-level array of objects with pipe delimiter`() {
        @Serializable data class Item(val id: Int)

        runFixtureEncodeTest<List<Item>>(fixture)
    }

    @Test
    fun `quotes strings containing tab delimiter`() {
        @Serializable data class Root(val items: List<String>)

        assertTypedEncode<Root>(
            "items[3\t]: a\t\"b\\tc\"\td",
            """{"items":["a","b\tc","d"]}""",
            delimiter = "\t",
        )
    }

    @Test
    fun `quotes strings containing pipe delimiter`() {
        @Serializable data class Root(val items: List<String>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `does not quote commas with tab delimiter`() {
        @Serializable data class Root(val items: List<String>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `does not quote commas with pipe delimiter`() {
        @Serializable data class Root(val items: List<String>)

        assertTypedEncode<Root>(
            "items[2|]: a,b|c,d",
            """{"items":["a,b","c,d"]}""",
            delimiter = "|",
        )
    }

    @Test
    fun `quotes tabular values containing comma delimiter`() {
        @Serializable data class Item(val id: Int, val note: String)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[2]{id,note}:\n  1,\"a,b\"\n  2,\"c,d\"",
            """{"items":[{"id":1,"note":"a,b"},{"id":2,"note":"c,d"}]}""",
            delimiter = ",",
        )
    }

    @Test
    fun `does not quote commas in tabular values with tab delimiter`() {
        @Serializable data class Item(val id: Int, val note: String)

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `does not quote commas in object values with pipe delimiter`() {
        @Serializable data class Root(val note: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `does not quote commas in object values with tab delimiter`() {
        @Serializable data class Root(val note: String)

        assertTypedEncode<Root>("note: a,b", """{"note":"a,b"}""", delimiter = "\t")
    }

    @Test
    fun `quotes nested array values containing pipe delimiter`() {
        @Serializable data class Root(val pairs: List<List<String>>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes nested array values containing tab delimiter`() {
        @Serializable data class Root(val pairs: List<List<String>>)

        assertTypedEncode<Root>(
            "pairs[1\t]:\n  - [2\t]: a\t\"b\\tc\"",
            """{"pairs":[["a","b\tc"]]}""",
            delimiter = "\t",
        )
    }

    @Test
    fun `preserves ambiguity quoting regardless of delimiter`() {
        @Serializable data class Root(val items: List<String>)

        assertTypedEncode<Root>(
            "items[3|]: \"true\"|\"42\"|\"-3.14\"",
            """{"items":["true","42","-3.14"]}""",
            delimiter = "|",
        )
    }
}
