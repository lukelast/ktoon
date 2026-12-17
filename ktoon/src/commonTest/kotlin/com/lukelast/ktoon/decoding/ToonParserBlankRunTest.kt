package com.lukelast.ktoon.decoding

import com.lukelast.ktoon.KtoonConfiguration
import kotlin.test.Test
import kotlin.test.assertTrue

/** Regression test for the blank-run scanning issue reported in `.workflow/issues`. */
class ToonParserBlankRunTest {

    /** A list of prepared lines that counts indexed reads, so scanning growth can be measured. */
    private class CountingLines(private val delegate: List<PreparedLine>) :
        AbstractList<PreparedLine>() {
        var reads = 0
            private set

        override val size: Int
            get() = delegate.size

        override fun get(index: Int): PreparedLine {
            reads++
            return delegate[index]
        }
    }

    private fun lineReadsForBlanks(blanks: Int): Int {
        val input = "a: 1" + "\n".repeat(blanks + 1) + "b: 2"
        val lines =
            CountingLines(ToonLinePreprocessor(input, KtoonConfiguration.Default).prepareLines())
        ToonParser(lines, KtoonConfiguration.Default).readRoot()
        return lines.reads
    }

    @Test
    fun `a blank run between fields is scanned once rather than once per blank`() {
        // Looking ahead over the whole run and then consuming a single blank made the work grow
        // with the square of the run's length.
        val small = lineReadsForBlanks(500)
        val large = lineReadsForBlanks(1_000)
        assertTrue(
            large < small * 3,
            "twice the blanks should not cost far more than twice the reads: $small then $large",
        )
    }
}
