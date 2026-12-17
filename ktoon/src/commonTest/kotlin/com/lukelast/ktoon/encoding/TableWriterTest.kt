package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals

class TableWriterTest {
    @Test
    fun `keyed and array headers quote raw keys and flatten nested cells in header order`() {
        val toon = Ktoon { delimiter = KtoonConfiguration.Delimiter.PIPE }
        val first = """{"id":1,"home address":{"zip code":2,"city":"Oslo"},"active":true}"""
        val second = """{"active":false,"home address":{"city":"Rome","zip code":3},"id":4}"""
        val json = """{"by name":{"a b":$first,"c":$second},"all rows":[$first,$second]}"""
        val expected =
            """
            "by name"[2:|]{id|"home address"{"zip code"|city}|active}:
              "a b": 1|2|Oslo|true
              c: 4|3|Rome|false
            "all rows"[2|]{id|"home address"{"zip code"|city}|active}:
              1|2|Oslo|true
              4|3|Rome|false
            """
                .trimIndent()

        assertEquals(expected, toon.encodeJsonToToon(json))
    }
}
