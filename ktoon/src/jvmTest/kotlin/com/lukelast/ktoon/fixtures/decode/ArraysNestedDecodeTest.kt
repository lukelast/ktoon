package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Ignore
import kotlin.test.Test
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Tests from arrays-nested.json fixture - Nested and mixed array decoding: list format, arrays of
 * arrays, root arrays, mixed types.
 */
class ArraysNestedDecodeTest {

    private val fixture = "arrays-nested"

    @Serializable data class NestedItem(val id: Int, val name: String, val extra: Boolean? = null)

    @Serializable data class ItemsResult(val items: List<NestedItem>)

    @Test
    fun `parses list arrays for non-uniform objects`() {
        runFixtureDecodeTest<ItemsResult>(fixture)
    }

    @Test
    @Ignore("JSON list mixes strings with {}")
    fun `parses list arrays with empty items`() {
        runFixtureDecodeTest<Map<String, List<String?>>>(fixture)
    }

    @Test
    fun `parses list arrays with deeply nested objects`() {
        @Serializable data class Type(val type: String)
        @Serializable data class DeepProperties(val state: Type)
        @Serializable data class Item(val id: Int? = null, val properties: DeepProperties? = null)
        @Serializable data class Root(val items: List<Item>)
        runFixtureDecodeTest<Root>(fixture)
    }

    @Test
    fun `parses list arrays containing objects with nested properties`() {
        @Serializable data class NestedProp(val x: Int)
        @Serializable data class ItemWithNested(val id: Int, val nested: NestedProp)
        @Serializable data class ItemWithNestedResult(val items: List<ItemWithNested>)
        runFixtureDecodeTest<ItemWithNestedResult>(fixture)
    }

    @Serializable data class User(val id: Int, val name: String)

    @Serializable data class ItemWithUsers(val users: List<User>, val status: String? = null)

    @Serializable data class ItemsWithUsersResult(val items: List<ItemWithUsers>)

    @Test
    fun `parses list items whose first field is a tabular array`() {
        assertTypedDecode<ItemsWithUsersResult>(
            "items[1]:\n  - users[2]{id,name}:\n      1,Ada\n      2,Bob\n    status: active",
            """{"items":[{"users":[{"id":1,"name":"Ada"},{"id":2,"name":"Bob"}],"status":"active"}]}""",
        )
    }

    @Test
    fun `parses single-field list-item object with tabular array`() {
        assertTypedDecode<ItemsWithUsersResult>(
            "items[1]:\n  - users[2]{id,name}:\n      1,Ada\n      2,Bob",
            """{"items":[{"users":[{"id":1,"name":"Ada"},{"id":2,"name":"Bob"}]}]}""",
        )
    }

    @Test
    fun `parses objects containing arrays (including empty arrays) in list form`() {
        @Serializable data class ItemWithData(val name: String, val data: List<String>)
        @Serializable data class ItemsWithDataResult(val items: List<ItemWithData>)
        runFixtureDecodeTest<ItemsWithDataResult>(
            fixture,
            "parses a legacy [0] header as a later field of a list-item object",
        )
    }

    @Test
    fun `parses a list-form array as the first field of a list-item object`() {
        @Serializable data class MatrixItem(val matrix: List<List<Int>>, val name: String)
        @Serializable data class MatrixResult(val items: List<MatrixItem>)
        runFixtureDecodeTest<MatrixResult>(fixture)
    }

    @Serializable data class PairsResult(val pairs: List<List<String>>)

    @Test
    fun `parses nested arrays of primitives`() {
        assertTypedDecode<PairsResult>(
            "pairs[2]:\n  - [2]: a,b\n  - [2]: c,d",
            """{"pairs":[["a","b"],["c","d"]]}""",
        )
    }

    @Test
    fun `parses quoted strings and mixed lengths in nested arrays`() {
        runFixtureDecodeTest<PairsResult>(fixture)
    }

    @Test
    fun `parses empty inner arrays`() {
        @Serializable data class EmptyInnerResult(val pairs: List<List<String>>)
        runFixtureDecodeTest<EmptyInnerResult>(fixture)
    }

    @Test
    fun `parses mixed-length inner arrays`() {
        @Serializable data class MixedLengthResult(val pairs: List<List<Int>>)
        assertTypedDecode<MixedLengthResult>(
            "pairs[2]:\n  - [1]: 1\n  - [2]: 2,3",
            """{"pairs":[[1],[2,3]]}""",
        )
    }

    @Test
    @Ignore("List of different primitive types")
    fun `parses root-level primitive array inline`() {
        runFixtureDecodeTest<List<JsonElement>>(fixture)
    }

    @Test
    fun `parses root-level array of uniform objects in tabular form`() {
        @Serializable data class IdOnly(val id: Int)
        runFixtureDecodeTest<List<IdOnly>>(fixture)
    }

    @Serializable data class RootId(val id: Int, val name: String? = null)

    @Test
    fun `parses root-level array of non-uniform objects in list form`() {
        runFixtureDecodeTest<List<RootId>>(fixture)
    }

    @Test
    @Ignore("List of different types")
    fun `parses root-level array mixing primitive, object, and array of objects in list form`() {
        runFixtureDecodeTest<List<String>>(fixture)
    }

    @Test
    fun `parses root-level array of arrays`() {
        runFixtureDecodeTest<List<List<Int>>>(fixture)
    }

    @Test
    fun `parses empty root-level array`() {
        runFixtureDecodeTest<List<String>>(fixture)
    }

    @Serializable
    data class ComplexUser(
        val id: Int,
        val name: String,
        val tags: List<String>,
        val active: Boolean,
        val prefs: List<String>,
    )

    @Serializable data class ComplexResult(val user: ComplexUser)

    @Test
    fun `parses complex mixed object with arrays and nested objects`() {
        runFixtureDecodeTest<ComplexResult>(fixture)
    }

    @Test
    @Ignore("list of different types")
    fun `parses arrays mixing primitives, objects, and strings in list form`() {
        runFixtureDecodeTest<Map<String, List<JsonElement>>>(fixture)
    }

    @Test
    @Ignore("Mixing objects and arrays")
    fun `parses arrays mixing objects and arrays`() {
        assertTypedDecode<Map<String, List<JsonElement>>>(
            "items[2]:\n  - a: 1\n  - [2]: 1,2",
            """{"items":[{"a":1},[1,2]]}""",
        )
    }

    @Test
    fun `parses quoted key with list-form array`() {
        // The key shape under test is exactly what the rule objects to.
        @Suppress("ConstructorParameterNaming")
        @Serializable
        data class CustomItems(val `x-items`: List<RootId>)
        assertTypedDecode<CustomItems>(
            "\"x-items\"[2]:\n  - id: 1\n  - id: 2",
            """{"x-items":[{"id":1},{"id":2}]}""",
        )
    }
}
