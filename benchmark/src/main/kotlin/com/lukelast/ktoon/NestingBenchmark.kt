package com.lukelast.ktoon

import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.State
import kotlinx.serialization.Serializable

private const val NESTING_DEPTH = 50

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MICROSECONDS)
open class NestingBenchmark {
    private val serializer = Node.serializer()
    private val nodeChain = buildNodeChain(NESTING_DEPTH)

    @Benchmark fun encodeDeepNesting(): String = Ktoon.Default.encodeToString(serializer, nodeChain)
}

@Serializable private data class Node(val name: String, val depth: Int, val child: Node?)

private val NODE_NAMES =
    listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel")

private fun buildNodeChain(depth: Int): Node {
    var node = Node(NODE_NAMES[0], depth, null)
    for (level in depth - 1 downTo 1) {
        node = Node(NODE_NAMES[level % NODE_NAMES.size], level, node)
    }
    return node
}
