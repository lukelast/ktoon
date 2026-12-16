package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.Serializable

/**
 * Tests from delimiters.json fixture - Delimiter decoding: tab and pipe delimiter parsing,
 * delimiter-aware value splitting.
 */
class DelimitersDecodeTest {

    private val fixture = "delimiters"

    @Test
    fun `parses primitive arrays with tab delimiter`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Test
    fun `parses primitive arrays with pipe delimiter`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Serializable data class TabularItem(val sku: String, val qty: Int, val price: Double)

    @Serializable data class TabularResult(val items: List<TabularItem>)

    @Test
    fun `parses tabular arrays with tab delimiter`() {
        runFixtureDecodeTest<TabularResult>(fixture)
    }

    @Test
    fun `parses tabular arrays with pipe delimiter`() {
        runFixtureDecodeTest<TabularResult>(fixture)
    }

    @Serializable data class PairsResult(val pairs: List<List<String>>)

    @Test
    fun `parses nested arrays with tab delimiter`() {
        runFixtureDecodeTest<PairsResult>(fixture)
    }

    @Test
    fun `parses nested arrays with pipe delimiter`() {
        runFixtureDecodeTest<PairsResult>(fixture)
    }

    @Serializable data class NestedItem(val tags: List<String>)

    @Serializable data class NestedItemsResult(val items: List<NestedItem>)

    @Test
    fun `parses nested arrays inside list items with default comma delimiter when parent uses tab`() {
        runFixtureDecodeTest<NestedItemsResult>(fixture)
    }

    @Test
    fun `parses nested arrays inside list items with default comma delimiter when parent uses pipe`() {
        assertTypedDecode<NestedItemsResult>(
            "items[1|]:\n  - tags[3]: a,b,c",
            """{"items":[{"tags":["a","b","c"]}]}""",
        )
    }

    @Test
    fun `parses root-level array with tab delimiter`() {
        runFixtureDecodeTest<List<String>>(fixture)
    }

    @Test
    fun `parses root-level array with pipe delimiter`() {
        runFixtureDecodeTest<List<String>>(fixture)
    }

    @Serializable data class Row(val a: Int, val b: Int)

    @Test
    fun `parses root-level array of objects with tab delimiter`() {
        runFixtureDecodeTest<List<Row>>(fixture)
    }

    @Test
    fun `parses root-level array of objects with pipe delimiter`() {
        runFixtureDecodeTest<List<Row>>(fixture)
    }

    @Test
    fun `parses values containing tab delimiter when quoted`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Test
    fun `parses values containing pipe delimiter when quoted`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Test
    fun `does not split on commas when using tab delimiter`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Test
    fun `does not split on commas when using pipe delimiter`() {
        runFixtureDecodeTest<Map<String, List<String>>>(fixture)
    }

    @Serializable data class TabularItemWithNote(val id: Int, val note: String)

    @Serializable data class TabularWithNoteResult(val items: List<TabularItemWithNote>)

    @Test
    fun `parses tabular values containing comma with comma delimiter`() {
        runFixtureDecodeTest<TabularWithNoteResult>(fixture)
    }

    @Test
    fun `does not require quoting commas with tab delimiter`() {
        runFixtureDecodeTest<TabularWithNoteResult>(fixture)
    }

    @Test
    fun `does not require quoting commas in object values`() {
        runFixtureDecodeTest<Map<String, String>>(fixture)
    }

    @Serializable data class ListStatus(val status: String)

    @Serializable data class ListItemResult(val items: List<ListStatus>)

    @Test
    fun `does not split object values on commas inside a tab-delimited scope`() {
        assertTypedDecode<ListItemResult>(
            "items[2\t]:\n  - status: a,b\n  - status: c,d",
            """{"items":[{"status":"a,b"},{"status":"c,d"}]}""",
        )
    }

    @Test
    fun `parses quoted comma in object values`() {
        runFixtureDecodeTest<ListItemResult>(fixture)
    }

    @Test
    fun `parses nested array values containing pipe delimiter`() {
        assertTypedDecode<PairsResult>(
            "pairs[1|]:\n  - [2|]: a|\"b|c\"",
            """{"pairs":[["a","b|c"]]}""",
        )
    }

    @Test
    fun `parses nested array values containing tab delimiter`() {
        assertTypedDecode<PairsResult>(
            "pairs[1\t]:\n  - [2\t]: a\t\"b\\tc\"",
            """{"pairs":[["a","b\tc"]]}""",
        )
    }

    @Test
    fun `preserves quoted ambiguity with pipe delimiter`() {
        assertTypedDecode<Map<String, List<String>>>(
            "items[3|]: \"true\"|\"42\"|\"-3.14\"",
            """{"items":["true","42","-3.14"]}""",
        )
    }

    @Test
    fun `preserves quoted ambiguity with tab delimiter`() {
        assertTypedDecode<Map<String, List<String>>>(
            "items[3\t]: \"true\"\t\"42\"\t\"-3.14\"",
            """{"items":["true","42","-3.14"]}""",
        )
    }

    @Test
    fun `parses structural-looking strings when quoted with pipe delimiter`() {
        assertTypedDecode<Map<String, List<String>>>(
            "items[3|]: \"[5]\"|\"{key}\"|\"- item\"",
            """{"items":["[5]","{key}","- item"]}""",
        )
    }

    @Test
    fun `parses structural-looking strings when quoted with tab delimiter`() {
        assertTypedDecode<Map<String, List<String>>>(
            "items[3\t]: \"[5]\"\t\"{key}\"\t\"- item\"",
            """{"items":["[5]","{key}","- item"]}""",
        )
    }

    @Serializable data class TabularWithSpecialKey(val items: List<Map<String, Int>>)

    @Test
    fun `parses tabular headers with keys containing the active delimiter`() {
        assertTypedDecode<TabularWithSpecialKey>(
            "items[2|]{\"a|b\"}:\n  1\n  2",
            """{"items":[{"a|b":1},{"a|b":2}]}""",
        )
    }
}
