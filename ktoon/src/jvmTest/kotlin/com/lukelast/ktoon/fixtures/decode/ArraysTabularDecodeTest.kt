package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Tests from arrays-tabular.json fixture - Tabular array decoding: parsing arrays of uniform
 * objects with headers.
 */
class ArraysTabularDecodeTest {

    private val fixture = "arrays-tabular"

    @Serializable data class TabularItem(val sku: String, val qty: Int, val price: Double)

    @Serializable data class IdValue(val id: Int, val value: String?)

    @Serializable data class IdNote(val id: Int, val note: String)

    @Serializable
    data class OrderKey(
        @SerialName("order:id") val orderId: Int,
        @SerialName("full name") val fullName: String,
    )

    @Serializable data class TabularResult(val items: List<TabularItem>)

    @Serializable data class IdValueResult(val items: List<IdValue>)

    @Serializable data class IdNoteResult(val items: List<IdNote>)

    @Serializable data class OrderKeyResult(val items: List<OrderKey>)

    @Test
    fun `parses tabular arrays of uniform objects`() {
        runFixtureDecodeTest<TabularResult>(fixture)
    }

    @Test
    fun `parses nulls and quoted values in tabular rows`() {
        runFixtureDecodeTest<IdValueResult>(fixture)
    }

    @Test
    fun `parses quoted colon in tabular row as data`() {
        assertTypedDecode<IdNoteResult>(
            "items[2]{id,note}:\n  1,\"a:b\"\n  2,\"c:d\"",
            """{"items":[{"id":1,"note":"a:b"},{"id":2,"note":"c:d"}]}""",
        )
    }

    @Test
    fun `parses quoted header keys in tabular arrays`() {
        runFixtureDecodeTest<OrderKeyResult>(fixture)
    }

    @Serializable data class CustomItem(val id: Int, val name: String)

    @Test
    fun `parses quoted key with tabular array`() {
        // The key shape under test is exactly what the rule objects to.
        @Suppress("ConstructorParameterNaming")
        @Serializable
        data class CustomItemResult(val `x-items`: List<CustomItem>)
        runFixtureDecodeTest<CustomItemResult>(fixture)
    }

    @Test
    fun `parses quoted empty string key with tabular array`() {
        @Serializable data class EmptyKeyResult(@SerialName("") val empty: List<CustomItem>)
        runFixtureDecodeTest<EmptyKeyResult>(fixture)
    }

    @Test
    fun `terminates a tabular scope at a dedented key-value line`() {
        @Serializable data class CountResult(val items: List<CustomItem>, val count: Int)
        runFixtureDecodeTest<CountResult>(fixture)
    }
}
