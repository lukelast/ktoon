package com.lukelast.ktoon.fixtures.decode

import com.lukelast.ktoon.fixtures.assertTypedDecode
import com.lukelast.ktoon.fixtures.runFixtureDecodeTest
import kotlin.test.Test
import kotlinx.serialization.Serializable

/**
 * Tests from whitespace.json fixture - Whitespace tolerance in decoding: surrounding spaces around
 * delimiters and values.
 */
class WhitespaceDecodeTest {

    private val fixture = "whitespace"

    @Serializable data class TagsResult(val tags: List<String>)

    @Serializable data class ItemsResult(val items: List<String>)

    @Test
    fun `tolerates spaces around commas in inline arrays`() {
        assertTypedDecode<TagsResult>("tags[3]: a , b , c", """{"tags":["a","b","c"]}""")
    }

    @Test
    fun `tolerates spaces around pipes in inline arrays`() {
        assertTypedDecode<TagsResult>("tags[3|]: a | b | c", """{"tags":["a","b","c"]}""")
    }

    @Test
    fun `tolerates spaces around tabs in inline arrays`() {
        assertTypedDecode<TagsResult>("tags[3\t]: a \t b \t c", """{"tags":["a","b","c"]}""")
    }

    @Test
    fun `tolerates leading and trailing spaces in tabular row values`() {
        @Serializable data class TabularItem(val id: Int, val name: String)
        @Serializable data class TabularResult(val items: List<TabularItem>)

        runFixtureDecodeTest<TabularResult>(fixture)
    }

    @Test
    fun `tolerates spaces around delimiters with quoted values`() {
        runFixtureDecodeTest<ItemsResult>(fixture)
    }

    @Test
    fun `parses empty tokens as empty string`() {
        runFixtureDecodeTest<ItemsResult>(fixture)
    }
}
