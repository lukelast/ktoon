package com.lukelast.ktoon.encoding

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The JVM delegates to `Math.multiplyHigh`. Every other target uses a hand-written version, which
 * the JVM-only number oracle never reaches.
 */
class MultiplyHighTest {
    /** `a` as unsigned 64 bits, non-negative `b`, and the high 64 bits of their exact product. */
    private val products =
        arrayOf(
            longArrayOf(0L, 0L, 0L),
            longArrayOf(0L, 1L, 0L),
            longArrayOf(0L, 792723338049442008L, 0L),
            longArrayOf(1L, 1L, 0L),
            longArrayOf(1L, 9223372036854775807L, 0L),
            longArrayOf(1L, 1980241222855773941L, 0L),
            longArrayOf(4294967295L, 4294967295L, 0L),
            longArrayOf(4294967295L, 8390539026135319669L, 1953574601L),
            longArrayOf(4294967296L, 4294967296L, 1L),
            longArrayOf(4294967296L, 0L, 0L),
            longArrayOf(4294967296L, 5375270654777870840L, 1251527726L),
            longArrayOf(9223372036854775807L, 9223372036854775807L, 4611686018427387903L),
            longArrayOf(9223372036854775807L, 4294967296L, 2147483647L),
            longArrayOf(9223372036854775807L, 792723338049442008L, 396361669024721003L),
            longArrayOf(Long.MIN_VALUE, 9223372034707292161L, 4611686017353646080L),
            longArrayOf(Long.MIN_VALUE, 5375270654777870840L, 2687635327388935420L),
            longArrayOf(Long.MIN_VALUE, 1980241222855773941L, 990120611427886970L),
            longArrayOf(-1L, 5375270654777870840L, 5375270654777870839L),
            longArrayOf(-1L, 792723338049442008L, 792723338049442007L),
            longArrayOf(-1L, 8390539026135319669L, 8390539026135319668L),
            longArrayOf(-9223372034707292160L, 8390539026135319669L, 4195269514044447135L),
            longArrayOf(-9223372034707292160L, 4294967295L, 2147483647L),
            longArrayOf(-9223372034707292160L, 5375270654777870840L, 2687635328014699283L),
            longArrayOf(-4294967295L, 1980241222855773941L, 1980241222394713102L),
            longArrayOf(-4294967295L, 9223372034707292161L, 9223372032559808513L),
            longArrayOf(-4294967295L, 792723338049442008L, 792723337864871723L),
            longArrayOf(-961714352381578184L, 792723338049442008L, 751394992590552993L),
            longArrayOf(-961714352381578184L, 1980241222855773941L, 1877002060563049939L),
            longArrayOf(7283207964119141687L, 0L, 0L),
            longArrayOf(7283207964119141687L, 1L, 0L),
            longArrayOf(7283207964119141687L, 8390539026135319669L, 3312781942125805820L),
            longArrayOf(890727360438182992L, 1L, 0L),
            longArrayOf(890727360438182992L, 9223372036854775807L, 445363680219091495L),
            longArrayOf(890727360438182992L, 5375270654777870840L, 259552613883491290L),
            longArrayOf(-3296907451188957389L, 4294967295L, 3527346211L),
            longArrayOf(-3296907451188957389L, 8390539026135319669L, 6890933972570199591L),
            longArrayOf(-3296907451188957389L, 792723338049442008L, 651043295788140191L),
            longArrayOf(1736392818365009963L, 4294967296L, 404285457L),
            longArrayOf(1736392818365009963L, 0L, 0L),
            longArrayOf(1736392818365009963L, 1980241222855773941L, 186400192047856061L),
        )

    @Test
    fun `high product bits match exact arithmetic`() {
        for ((a, b, high) in products) {
            assertEquals(high, multiplyHighUnsignedLeft(a, b), "unsigned $a * $b")
            if (a >= 0) assertEquals(high, multiplyHighNonNegative(a, b), "$a * $b")
        }
    }

    @Test
    fun `shortest decimals agree on every target`() {
        val doubles =
            mapOf(
                0.1 to "0.1",
                1.0 / 3 to "0.3333333333333333",
                123456789.12345678 to "123456789.12345678",
                1e21 to "1e+21",
                1e-7 to "1e-7",
                1.2345678901234567e25 to "1.2345678901234566e+25",
                Double.MIN_VALUE to "5e-324",
                2.2250738585072014e-308 to "2.2250738585072014e-308",
                Double.MAX_VALUE to "1.7976931348623157e+308",
            )
        for ((value, expected) in doubles) {
            assertEquals(expected, NumberNormalizer.normalize(value))
            assertEquals("-$expected", NumberNormalizer.normalize(-value))
        }
        val floats =
            mapOf(
                0.1f to "0.1",
                16777217.5f to "16777218",
                Float.MIN_VALUE to "1e-45",
                1.17549435e-38f to "1.1754944e-38",
                Float.MAX_VALUE to "3.4028235e+38",
            )
        for ((value, expected) in floats) assertEquals(expected, NumberNormalizer.normalize(value))
    }
}
