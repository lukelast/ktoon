package com.lukelast.ktoon.fixtures.encode

import com.lukelast.ktoon.fixtures.assertTypedEncode
import com.lukelast.ktoon.fixtures.runFixtureEncodeTest
import kotlin.test.Test
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Tests from objects.json fixture - Object encoding: simple objects, nested objects, key encoding.
 */
class ObjectsEncodeTest {

    private val fixture = "objects"

    @Test
    fun `preserves key order in objects`() {
        @Serializable data class Root(val id: Int, val name: String, val active: Boolean)

        assertTypedEncode<Root>(
            "id: 123\nname: Ada\nactive: true",
            """{"id":123,"name":"Ada","active":true}""",
        )
    }

    @Test
    fun `encodes null values in objects`() {
        @Serializable data class Root(val id: Int, val value: String?)

        assertTypedEncode<Root>("id: 123\nvalue: null", """{"id":123,"value":null}""")
    }

    @Test
    fun `encodes an empty root object as an empty document`() {
        @Serializable class Root

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value with colon`() {
        @Serializable data class Root(val note: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value with comma`() {
        @Serializable data class Root(val note: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value with newline`() {
        @Serializable data class Root(val text: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value with embedded quotes`() {
        @Serializable data class Root(val text: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value with leading space`() {
        @Serializable data class Root(val text: String)

        assertTypedEncode<Root>("text: \" padded \"", """{"text":" padded "}""")
    }

    @Test
    fun `quotes string value with only spaces`() {
        @Serializable data class Root(val text: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value that looks like true`() {
        @Serializable data class Root(val v: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value that looks like number`() {
        @Serializable data class Root(val v: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes string value that looks like negative decimal`() {
        @Serializable data class Root(val v: String)

        assertTypedEncode<Root>("v: \"-7.5\"", """{"v":"-7.5"}""")
    }

    @Test
    fun `quotes key with colon`() {
        @Serializable data class Root(@SerialName("order:id") val orderId: Int)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes key with brackets`() {
        @Serializable data class Root(@SerialName("[index]") val index: Int)

        assertTypedEncode<Root>("\"[index]\": 5", """{"[index]":5}""")
    }

    @Test
    fun `quotes key with braces`() {
        @Serializable data class Root(@SerialName("{key}") val key: Int)

        assertTypedEncode<Root>("\"{key}\": 5", """{"{key}":5}""")
    }

    @Test
    fun `quotes key with comma`() {
        @Serializable data class Root(@SerialName("a,b") val ab: Int)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes key with spaces`() {
        @Serializable data class Root(@SerialName("full name") val fullName: String)

        assertTypedEncode<Root>("\"full name\": Ada", """{"full name":"Ada"}""")
    }

    @Test
    fun `quotes key with leading hyphen`() {
        @Serializable data class Root(@SerialName("-lead") val lead: Int)

        assertTypedEncode<Root>("\"-lead\": 1", """{"-lead":1}""")
    }

    @Test
    fun `quotes key with leading and trailing spaces`() {
        @Serializable data class Root(@SerialName(" a ") val a: Int)

        assertTypedEncode<Root>("\" a \": 1", """{" a ":1}""")
    }

    @Test
    fun `quotes numeric key`() {
        @Serializable data class Root(@SerialName("123") val key123: String)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `quotes empty string key`() {
        @Serializable data class Root(@SerialName("") val emptyKey: Int)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `escapes newline in key`() {
        @Serializable data class Root(@SerialName("line\nbreak") val lineBreak: Int)

        assertTypedEncode<Root>("\"line\\nbreak\": 1", """{"line\nbreak":1}""")
    }

    @Test
    fun `escapes tab in key`() {
        @Serializable data class Root(@SerialName("tab\there") val tabHere: Int)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `escapes quotes in key`() {
        @Serializable data class Root(@SerialName("he said \"hi\"") val quote: Int)

        assertTypedEncode<Root>("\"he said \\\"hi\\\"\": 1", """{"he said \"hi\"":1}""")
    }

    @Test
    fun `encodes deeply nested objects`() {
        @Serializable data class C(val c: String)

        @Serializable data class B(val b: C)

        @Serializable data class Root(val a: B)

        runFixtureEncodeTest<Root>(fixture)
    }

    @Test
    fun `encodes empty nested object`() {
        @Serializable class User

        @Serializable data class Root(val user: User)

        runFixtureEncodeTest<Root>(fixture)
    }
}
