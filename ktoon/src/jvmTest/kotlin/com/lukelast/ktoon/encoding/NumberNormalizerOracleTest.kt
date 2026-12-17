package com.lukelast.ktoon.encoding

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies [ShortestDecimal] and [NumberNormalizer] against JDK's own Schubfach-backed
 * `Double.toString` / `Float.toString` (reformatted to TOON §2 via
 * [DecimalLiteral.normalizeOrNull]) across boundary, subnormal, power-of-two, power-of-ten, and
 * 1,000,000 random bit patterns.
 */
@Suppress("MagicNumber")
class NumberNormalizerOracleTest {

    private fun jdkToonDouble(d: Double): String =
        when {
            !d.isFinite() -> "null"
            d == 0.0 -> "0"
            else -> checkNotNull(DecimalLiteral.normalizeOrNull(d.toString()))
        }

    private fun jdkToonFloat(f: Float): String =
        when {
            !f.isFinite() -> "null"
            f == 0.0f -> "0"
            else -> checkNotNull(DecimalLiteral.normalizeOrNull(f.toString()))
        }

    private fun checkDouble(d: Double) {
        val actual = NumberNormalizer.normalize(d)
        val expected = jdkToonDouble(d)
        if (d.isFinite()) {
            val parsed = actual.toDouble()
            assertEquals(if (d == 0.0) 0.0 else d, parsed, "Round-trip failed for $d -> $actual")
        }
        if (actual != expected) {
            // JDK's Double.toString intentionally pads a few tiny subnormals to 2 digits
            // (e.g., 4.9E-324, 9.9E-324) where TOON §2 emits the 1-digit shortest form
            // (5e-324, 1e-323).
            assertTrue(
                d.isFinite() &&
                    abs(d) < java.lang.Double.MIN_NORMAL &&
                    actual.length < expected.length,
                "Mismatch for Double bits=0x${d.toRawBits().toString(16)} ($d): expected=$expected actual=$actual",
            )
        }
    }

    private fun checkFloat(f: Float) {
        val actual = NumberNormalizer.normalize(f)
        val expected = jdkToonFloat(f)
        if (f.isFinite()) {
            val parsed = actual.toFloat()
            assertEquals(if (f == 0.0f) 0.0f else f, parsed, "Round-trip failed for $f -> $actual")
        }
        if (actual != expected) {
            // JDK's Float.toString intentionally pads the smallest subnormal (1.4E-45) to 2 digits
            // where TOON §2 emits the 1-digit shortest form (1e-45).
            assertTrue(
                f.isFinite() &&
                    abs(f) < java.lang.Float.MIN_NORMAL &&
                    actual.length < expected.length,
                "Mismatch for Float bits=0x${f.toRawBits().toString(16)} ($f): expected=$expected actual=$actual",
            )
        }
    }

    @Test
    fun `double edge cases and boundaries match oracle`() {
        val specials =
            listOf(
                0.0,
                -0.0,
                Double.NaN,
                Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY,
                Double.MIN_VALUE,
                -Double.MIN_VALUE,
                java.lang.Double.MIN_NORMAL,
                -java.lang.Double.MIN_NORMAL,
                Double.MAX_VALUE,
                -Double.MAX_VALUE,
                1e-6,
                1e-7,
                9.999999999999999e-7,
                1e20,
                1e21,
                9.999999999999999e20,
                9007199254740991.0,
                9007199254740992.0,
                9007199254740994.0,
                9223372036854775808.0,
                -9223372036854775808.0,
            )
        for (d in specials) {
            checkDouble(d)
            if (d.isFinite()) {
                val bits = d.toRawBits()
                checkDouble(Double.fromBits(bits + 1L))
                if (bits > 0L) checkDouble(Double.fromBits(bits - 1L))
            }
        }
        // First 2,000 subnormals and around Double.MIN_NORMAL
        for (i in 1L..2_000L) {
            checkDouble(Double.fromBits(i))
            checkDouble(Double.fromBits(i or Long.MIN_VALUE))
        }
        val minNormalBits = java.lang.Double.MIN_NORMAL.toRawBits()
        for (delta in -200L..200L) {
            checkDouble(Double.fromBits(minNormalBits + delta))
        }
        // All powers of two and ±1 ulp
        for (exp in 1..2046) {
            val base = exp.toLong() shl 52
            checkDouble(Double.fromBits(base))
            checkDouble(Double.fromBits(base + 1L))
            checkDouble(Double.fromBits(base - 1L))
            checkDouble(Double.fromBits(base or Long.MIN_VALUE))
        }
        // All integer powers of 10 and ±1 ulp
        for (p in -323..308) {
            val d = "1e$p".toDouble()
            checkDouble(d)
            checkDouble(-d)
            val b = d.toRawBits()
            checkDouble(Double.fromBits(b + 1L))
            if (b > 0L) checkDouble(Double.fromBits(b - 1L))
        }
    }

    @Test
    fun `float edge cases and boundaries match oracle`() {
        val specials =
            listOf(
                0.0f,
                -0.0f,
                Float.NaN,
                Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY,
                Float.MIN_VALUE,
                -Float.MIN_VALUE,
                java.lang.Float.MIN_NORMAL,
                -java.lang.Float.MIN_NORMAL,
                Float.MAX_VALUE,
                -Float.MAX_VALUE,
                1e-6f,
                1e-7f,
                1e20f,
                1e21f,
                16777215.0f,
                16777216.0f,
                16777218.0f,
            )
        for (f in specials) checkFloat(f)
        for (i in 1..2_000) {
            checkFloat(Float.fromBits(i))
            checkFloat(Float.fromBits(i or Int.MIN_VALUE))
        }
        for (exp in 1..254) {
            val base = exp shl 23
            checkFloat(Float.fromBits(base))
            checkFloat(Float.fromBits(base + 1))
            checkFloat(Float.fromBits(base - 1))
        }
    }

    @Test
    fun `500k random doubles and 500k random floats match oracle`() {
        val rng = Random(42)
        repeat(500_000) {
            checkDouble(Double.fromBits(rng.nextLong()))
            checkFloat(Float.fromBits(rng.nextInt()))
        }
        assertTrue(true)
    }

    @Test
    fun `int and long direct buffer formatting matches toString`() {
        val buf = CharArray(MAX_LONG_CHARS)
        val ints =
            listOf(
                Int.MIN_VALUE,
                Int.MIN_VALUE + 1,
                -1_000_000_000,
                -100,
                -99,
                -10,
                -9,
                -1,
                0,
                1,
                9,
                10,
                99,
                100,
                999,
                1_000_000_000,
                Int.MAX_VALUE,
            )
        for (v in ints) {
            val len = NumberNormalizer.writeIntInto(buf, 0, v)
            assertEquals(v.toString(), buf.concatToString(0, len))
        }
        val longs =
            listOf(
                Long.MIN_VALUE,
                Long.MIN_VALUE + 1L,
                Int.MIN_VALUE.toLong() - 1L,
                -1L,
                0L,
                1L,
                Int.MAX_VALUE.toLong(),
                Int.MAX_VALUE.toLong() + 1L,
                Long.MAX_VALUE,
            )
        for (v in longs) {
            val len = NumberNormalizer.writeLongInto(buf, 0, v)
            assertEquals(v.toString(), buf.concatToString(0, len))
        }
    }
}
