package com.lukelast.ktoon

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Small floats and subnormal edge cases (§2). */
class SmallFloatsTest {

    private val ktoon = Ktoon()

    // Check the spelling independently of the target's decimal parser. In particular a
    // Wasm parser can round a wrong spelling back to the input.
    private val doubleCases =
        listOf(
            0x3f3d1766d77f2fa0L to "0.00044389973436120313",
            0x3ecffe71ad9478ebL to "0.0000038139727222128532",
            0x000000000000003cL to "2.96e-322",
            0x439017ad22fae87dL to "289896448705306430",
            0x43dae7d20b3e4d92L to "7754996441352129000",
            0x3e60000000000000L to "2.9802322387695312e-8",
            0x44b52d02c7e14af6L to "1e+23",
            0x000fffffffffffffL to "2.225073858507201e-308",
            0x0010000000000000L to "2.2250738585072014e-308",
            0x7fefffffffffffffL to "1.7976931348623157e+308",
        )

    @Test
    fun `doubles use the closest shortest decimal on every target`() {
        for ((bits, expected) in doubleCases) {
            val value = Double.fromBits(bits)
            assertEquals(expected, ktoon.encodeToString(value))
            assertEquals("-$expected", ktoon.encodeToString(-value))
        }
    }

    @Test
    fun `canonical decimal strings decode to the original double bits`() {
        for ((bits, text) in doubleCases) {
            assertEquals(bits, ktoon.decodeFromString<Double>(text).toBits(), text)
        }
    }

    @Test
    fun `floats round ties to even at their own precision`() {
        // 2^-12 is exactly halfway between the two shortest decimal representations.
        assertEquals("0.00024414062", ktoon.encodeToString(Float.fromBits(0x39800000)))
        assertEquals("1.1754944e-38", ktoon.encodeToString(Float.fromBits(0x00800000)))
        assertEquals("3.4028235e+38", ktoon.encodeToString(Float.MAX_VALUE))
    }

    @Serializable
    data class SmallFloats(
        val tinyFloat: Double,
        val subnormal: Double,
        val almostZero: Double,
        val precisionTest: Double,
        val microValue: Double,
        val nanoValue: Double,
        val standardSmall: Double,
        val repeatingDecimal: Double,
    )

    private val data =
        SmallFloats(
            tinyFloat = 0.000001, // 1e-6, the smallest magnitude with mandatory plain form
            subnormal = Double.MIN_VALUE, // 4.9e-324, smallest positive subnormal
            almostZero = 1e-308, // near the smallest normal
            precisionTest = 0.3333333333333333,
            microValue = 1e-9,
            nanoValue = 1e-12,
            standardSmall = 0.0001,
            repeatingDecimal = 1.0 / 3.0,
        )

    /** Verbatim output of `npx @toon-format/cli@4.1.1` for [data] (the old Test24 golden). */
    private val cliToon =
        """
        tinyFloat: 0.000001
        subnormal: 5e-324
        almostZero: 1e-308
        precisionTest: 0.3333333333333333
        microValue: 1e-9
        nanoValue: 1e-12
        standardSmall: 0.0001
        repeatingDecimal: 0.3333333333333333
        """
            .trimIndent()

    @Test
    fun `the reference CLI spelling of small floats decodes to the same values`() {
        assertEquals(data, ktoon.decodeFromString(cliToon))
    }

    @Test
    fun `small floats round-trip through typed encoding`() {
        assertEquals(cliToon, ktoon.encodeToString(data))
        assertEquals("1e-45", ktoon.encodeToString(Float.MIN_VALUE))
        assertEquals(data, ktoon.decodeFromString(ktoon.encodeToString(data)))
    }

    @Test
    fun `small floats round-trip through json encoding`() {
        val json = Json.encodeToString(data)
        assertEquals(data, ktoon.decodeFromString(ktoon.encodeJsonToToon(json)))
    }
}
