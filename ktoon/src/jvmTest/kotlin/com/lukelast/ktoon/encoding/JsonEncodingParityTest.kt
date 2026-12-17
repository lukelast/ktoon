package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.Ktoon
import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.serializers.KtoonJsonElementSerializer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Fixture expectations anchor the tree writer. Compare both other paths under every layout. */
internal fun assertJsonEncodingParity(input: JsonElement, config: KtoonConfiguration) {
    val text = input.toString()
    for (delimiter in KtoonConfiguration.Delimiter.entries) {
        for (sort in listOf(false, true)) {
            val toon = Ktoon(config.copy(delimiter = delimiter, sortFields = sort))
            val expected = toon.encodeJsonToToon(input)
            val context = "delimiter=$delimiter sortFields=$sort input=$text"
            assertEquals(expected, toon.encodeJsonToToon(text), "JSON text: $context")
            assertEquals(
                expected,
                toon.encodeToString(KtoonJsonElementSerializer, input),
                "Serializer: $context",
            )
        }
    }
}

class JsonEncodingParityTest {
    private val strings =
        listOf(
            "",
            " ",
            "a",
            "0",
            "+1.2e3",
            "1e+",
            "-x",
            "#",
            "true",
            "null",
            "false",
            "a,b",
            "a|b",
            "a\tb",
            "a: b",
            "[x]",
            "a\"",
            "\\",
            "\n",
            "\u0000",
            "\uFEFFx",
            "🚀",
        )
    private val literals =
        Json.parseToJsonElement(
            "[null,true,false,0,-0,1.00,0.000001,0.0000001,1e20,1e21,1.2e-300,123456789012345678901234567890]",
        ) as JsonArray

    @Test
    fun `generated documents agree across JSON paths`() {
        val random = Random(421)
        repeat(300) {
            assertJsonEncodingParity(random.document(4), KtoonConfiguration.Default)
        }
    }

    private fun Random.document(depth: Int): JsonElement {
        if (depth == 0) return scalar()
        return when (nextInt(5)) {
            0 -> JsonArray(List(nextInt(5)) { document(depth - 1) })
            1 ->
                JsonObject(
                    strings.shuffled(this).take(nextInt(5)).associateWith { document(depth - 1) },
                )
            2,
            3 -> table()
            else -> scalar()
        }
    }

    private fun Random.table(): JsonElement {
        // Vary order at both levels while keeping a common nested schema.
        val names = strings.shuffled(this).take(nextInt(2, 12))
        val rows =
            List(nextInt(1, 5)) {
                JsonObject(
                    names.shuffled(this).associateWith { name ->
                        if (name == names.first())
                            JsonObject(listOf("y", "x").shuffled(this).associateWith { scalar() })
                        else scalar()
                    },
                )
            }
        return if (nextBoolean()) JsonArray(rows)
        else JsonObject(rows.indices.associate { "k $it" to rows[it] })
    }

    private fun Random.scalar(): JsonElement =
        if (nextBoolean()) JsonPrimitive(strings.random(this)) else literals.random(this)
}
