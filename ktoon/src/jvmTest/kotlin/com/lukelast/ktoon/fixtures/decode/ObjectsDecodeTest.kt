package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.assertTypedDecodeError
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Tests from objects.json fixture - Object decoding: simple objects, nested objects, key parsing,
 * quoted values.
 */
class ObjectsDecodeTest {
    private val fixture = "objects"

    @Serializable data class WithText(val text: String)

    @Serializable data class WithStringValue(val v: String)

    @Test
    fun `parses objects with primitive values`() {
        @Serializable
        data class SimpleObject(
            val id: Int,
            val name: String,
            val active: Boolean,
            val value: String?,
        )
        runFixtureDecodeTest<SimpleObject>(fixture)
    }

    @Test
    fun `parses null values in objects`() {
        @Serializable data class WithNull(val id: Int, val value: String?)
        assertTypedDecode<WithNull>("id: 123\nvalue: null", """{"id":123,"value":null}""")
    }

    @Test
    fun `parses empty nested object header`() {
        @Serializable data class WithUser(val user: Map<String, String>)
        runFixtureDecodeTest<WithUser>(
            fixture,
            "decodes a bare key: as an empty object, not an empty array",
        )
    }

    @Serializable data class WithNote(val note: String)

    @Test
    fun `parses quoted object value with colon`() {
        runFixtureDecodeTest<WithNote>(fixture)
    }

    @Test
    fun `parses quoted object value with comma`() {
        runFixtureDecodeTest<WithNote>(fixture)
    }

    @Test
    fun `parses quoted object value with newline escape`() {
        runFixtureDecodeTest<WithText>(fixture)
    }

    @Test
    fun `parses quoted object value with escaped quotes`() {
        runFixtureDecodeTest<WithText>(fixture)
    }

    @Test
    fun `parses quoted object value with leading and trailing spaces`() {
        // JVM method names cannot contain '/', so the fixture case name is passed explicitly.
        runFixtureDecodeTest<WithText>(
            fixture,
            "parses quoted object value with leading/trailing spaces",
        )
    }

    @Test
    fun `parses quoted object value with only spaces`() {
        assertTypedDecode<WithText>("text: \"  \"", """{"text":"  "}""")
    }

    @Test
    fun `parses quoted string value that looks like true`() {
        assertTypedDecode<WithStringValue>("v: \"true\"", """{"v":"true"}""")
    }

    @Test
    fun `parses quoted string value that looks like integer`() {
        assertTypedDecode<WithStringValue>("v: \"42\"", """{"v":"42"}""")
    }

    @Test
    fun `parses quoted string value that looks like negative decimal`() {
        assertTypedDecode<WithStringValue>("v: \"-7.5\"", """{"v":"-7.5"}""")
    }

    @Serializable data class WithQuotedKey(@SerialName("order:id") val orderId: Int)

    @Test
    fun `parses quoted key with colon`() {
        runFixtureDecodeTest<WithQuotedKey>(fixture)
    }

    @Test
    fun `parses quoted key with brackets`() {
        @Serializable data class WithBracketKey(@SerialName("[index]") val index: Int)
        assertTypedDecode<WithBracketKey>("\"[index]\": 5", """{"[index]":5}""")
    }

    @Test
    fun `rejects extra brackets after valid array segment (non-strict)`() {
        @Serializable data class WithKey(@SerialName("foo[1][bar]") val v: Int)
        assertTypedDecodeError<WithKey>("foo[1][bar]: 10", strict = false)
    }

    @Test
    fun `rejects non-integer bracket content (non-strict)`() {
        @Serializable data class WithKey(@SerialName("foo[bar][1]") val v: Int)
        assertTypedDecodeError<WithKey>("foo[bar][1]: 20", strict = false)
    }

    @Test
    fun `rejects text between bracket segment and colon (non-strict)`() {
        @Serializable data class WithKey(@SerialName("foo[2]extra") val v: String)
        assertTypedDecodeError<WithKey>("foo[2]extra: a,b", strict = false)
    }

    @Test
    fun `parses quoted key with braces`() {
        @Serializable data class WithBraceKey(@SerialName("{key}") val key: Int)
        assertTypedDecode<WithBraceKey>("\"{key}\": 5", """{"{key}":5}""")
    }

    @Test
    fun `parses quoted key with comma`() {
        @Serializable data class WithCommaKey(@SerialName("a,b") val ab: Int)
        runFixtureDecodeTest<WithCommaKey>(fixture)
    }

    @Test
    fun `parses quoted key with spaces`() {
        @Serializable data class WithSpaceKey(@SerialName("full name") val fullName: String)
        assertTypedDecode<WithSpaceKey>("\"full name\": Ada", """{"full name":"Ada"}""")
    }

    @Serializable data class WithHyphenKey(@SerialName("-lead") val lead: Int)

    @Test
    fun `parses quoted key with leading hyphen`() {
        runFixtureDecodeTest<WithHyphenKey>(fixture)
    }

    @Serializable data class WithPaddedKey(@SerialName(" a ") val a: Int)

    @Test
    fun `parses quoted key with leading and trailing spaces`() {
        assertTypedDecode<WithPaddedKey>("\" a \": 1", """{" a ":1}""")
    }

    @Serializable data class WithNumericKey(@SerialName("123") val num: String)

    @Test
    fun `parses quoted numeric key`() {
        runFixtureDecodeTest<WithNumericKey>(fixture)
    }

    @Serializable data class WithEmptyKey(@SerialName("") val empty: Int)

    @Test
    fun `parses quoted empty string key`() {
        runFixtureDecodeTest<WithEmptyKey>(fixture)
    }

    @Test
    fun `parses dotted keys as identifiers`() {
        runFixtureDecodeTest<Map<String, String>>(fixture)
    }

    // The key shape under test is exactly what the rule objects to.
    @Suppress("ConstructorParameterNaming")
    @Serializable
    data class WithUnderscore(val _private: Int)

    @Test
    fun `parses underscore-prefixed keys`() {
        assertTypedDecode<WithUnderscore>("_private: 1", """{"_private":1}""")
    }

    @Test
    fun `parses underscore-containing keys`() {
        // The key shape under test is exactly what the rule objects to.
        @Suppress("ConstructorParameterNaming")
        @Serializable
        data class WithUnderscoreContain(val user_name: Int)
        assertTypedDecode<WithUnderscoreContain>("user_name: 1", """{"user_name":1}""")
    }

    @Test
    fun `unescapes newline in key`() {
        assertTypedDecode<Map<String, Int>>("\"line\\nbreak\": 1", """{"line\nbreak":1}""")
    }

    @Test
    fun `unescapes tab in key`() {
        assertTypedDecode<Map<String, Int>>("\"tab\\there\": 2", """{"tab\there":2}""")
    }

    @Test
    fun `unescapes quotes in key`() {
        assertTypedDecode<Map<String, Int>>("\"he said \\\"hi\\\"\": 1", """{"he said \"hi\"":1}""")
    }

    @Test
    fun `parses deeply nested objects with indentation`() {
        @Serializable data class NestedC(val c: String)
        @Serializable data class NestedB(val b: NestedC)
        @Serializable data class NestedDeep(val a: NestedB)
        runFixtureDecodeTest<NestedDeep>(fixture)
    }
}
