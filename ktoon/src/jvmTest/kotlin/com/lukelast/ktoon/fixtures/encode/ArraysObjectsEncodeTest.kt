package com.lukelast.ktoon.fixtures.encode

import com.lukelast.ktoon.fixtures.assertTypedEncode
import com.lukelast.ktoon.fixtures.runFixtureEncodeTest
import kotlin.test.Ignore
import kotlin.test.Test
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.EncodeDefault.Mode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Tests from arrays-objects.json fixture - Arrays of objects encoding: list format for non-uniform
 * objects and complex structures.
 */
class ArraysObjectsEncodeTest {

    private val fixture = "arrays-objects"

    @Test
    fun `uses list form for objects with different fields`() {
        @Serializable
        data class Item(
            val id: Int,
            val name: String,
            @EncodeDefault(Mode.NEVER) val extra: Boolean? = null,
        )

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `preserves field order in list items - array first`() {
        @Serializable data class Item(val nums: List<Int>, val name: String)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - nums[3]: 1,2,3\n    name: Ada",
            """{"items":[{"nums":[1,2,3],"name":"Ada"}]}""",
        )
    }

    @Test
    fun `preserves field order in list items - primitive first`() {
        @Serializable data class Item(val name: String, val nums: List<Int>)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - name: Ada\n    nums[3]: 1,2,3",
            """{"items":[{"name":"Ada","nums":[1,2,3]}]}""",
        )
    }

    @Test
    fun `uses list form for objects containing arrays of arrays`() {
        @Serializable data class Item(val matrix: List<List<Int>>, val name: String)

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `uses tabular form for nested uniform object arrays`() {
        @Serializable data class User(val id: Int, val name: String)

        @Serializable data class Item(val users: List<User>, val status: String)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - users[2]{id,name}:\n      1,Ada\n      2,Bob\n    status: active",
            """{"items":[{"users":[{"id":1,"name":"Ada"},{"id":2,"name":"Bob"}],"status":"active"}]}""",
        )
    }

    @Test
    fun `uses list form for nested object arrays with mismatched keys`() {
        @Serializable
        data class User(val id: Int, @EncodeDefault(Mode.NEVER) val name: String? = null)

        @Serializable data class Item(val users: List<User>, val status: String)

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `uses list form for objects with multiple array fields`() {
        @Serializable data class Item(val nums: List<Int>, val tags: List<String>, val name: String)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - nums[2]: 1,2\n    tags[2]: a,b\n    name: test",
            """{"items":[{"nums":[1,2],"tags":["a","b"],"name":"test"}]}""",
        )
    }

    @Test
    fun `uses list form for objects with only array fields`() {
        @Serializable data class Item(val nums: List<Int>, val tags: List<String>)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - nums[3]: 1,2,3\n    tags[2]: a,b",
            """{"items":[{"nums":[1,2,3],"tags":["a","b"]}]}""",
        )
    }

    @Test
    fun `encodes objects with empty arrays in list form`() {
        @Serializable data class Item(val name: String, val data: List<String>)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - name: Ada\n    data: []",
            """{"items":[{"name":"Ada","data":[]}]}""",
        )
    }

    @Test
    fun `uses canonical encoding for multi-field list-item objects with tabular arrays`() {
        @Serializable data class User(val id: Int)

        @Serializable data class Item(val users: List<User>, val note: String)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - users[2]{id}:\n      1\n      2\n    note: x",
            """{"items":[{"users":[{"id":1},{"id":2}],"note":"x"}]}""",
        )
    }

    @Test
    fun `uses canonical encoding for single-field list-item tabular arrays`() {
        @Serializable data class User(val id: Int, val name: String)

        @Serializable data class Item(val users: List<User>)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - users[2]{id,name}:\n      1,Ada\n      2,Bob",
            """{"items":[{"users":[{"id":1,"name":"Ada"},{"id":2,"name":"Bob"}]}]}""",
        )
    }

    @Test
    fun `places empty arrays on hyphen line when first`() {
        @Serializable data class Item(val data: List<String>, val name: String)

        @Serializable data class Root(val items: List<Item>)

        assertTypedEncode<Root>(
            "items[1]:\n  - data: []\n    name: x",
            """{"items":[{"data":[],"name":"x"}]}""",
        )
    }

    @Test
    @Ignore
    fun `encodes empty object list items as bare hyphen`() {
        @Serializable data class Root(val items: List<JsonElement>)

        assertTypedEncode<Root>(
            "items[3]:\n  - first\n  - second\n  -",
            """{"items":["first","second",{}]}""",
        )
    }

    @Test
    fun `uses field order from first object for tabular headers`() {
        @Serializable data class Item(val a: Int, val b: Int, val c: Int)

        @Serializable data class Root(val items: List<Item>)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    @Ignore
    fun `uses list form when one object has nested field`() {
        @Serializable data class Root(val items: List<JsonElement>)

        runFixtureEncodeTest<Root>(fixture)
    }
}
