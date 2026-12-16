package com.lukelast.ktoon

import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Exercise tabular detection when maps differ in key order or width. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MICROSECONDS)
open class MapBenchmark {
    @Param("128", "2048") var width: Int = 0

    private val serializer = ListSerializer(MapSerializer(String.serializer(), Int.serializer()))
    private lateinit var ordered: List<Map<String, Int>>
    private lateinit var reordered: List<Map<String, Int>>
    private lateinit var uneven: List<Map<String, Int>>

    @Setup
    fun setup() {
        val columns = 0 until width
        val first = columns.associate { "k$it" to it }
        val second = columns.associate { "k$it" to (width + it) }
        ordered = listOf(first, second)
        reordered = listOf(first, columns.reversed().associate { "k$it" to (width + it) })

        // A wide first row followed by empty objects must fall back to list form. Both dimensions
        // grow with width, but the number of actual fields grows only linearly.
        uneven = listOf(first) + List(width - 1) { emptyMap<String, Int>() }

        val table = encodeOrderedMaps()
        check(table.startsWith("[2]{"))
        check(encodeReorderedMaps() == table)
        check(encodeUnevenMaps().startsWith("[$width]:\n  - "))
    }

    @Benchmark fun encodeOrderedMaps(): String = Ktoon.Default.encodeToString(serializer, ordered)

    @Benchmark
    fun encodeReorderedMaps(): String = Ktoon.Default.encodeToString(serializer, reordered)

    @Benchmark fun encodeUnevenMaps(): String = Ktoon.Default.encodeToString(serializer, uneven)
}
