package com.lukelast.ktoon

import br.com.vexpera.ktoon.Toon
import com.cedarsoftware.io.JsonIo
import dev.toonformat.jtoon.JToon
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.instancio.Instancio
import org.instancio.settings.Keys

// Shape of the generated benchmark payload: fixed so runs are comparable.
private const val COLLECTION_SIZE = 200
private const val MIN_STRING_LENGTH = 25
private const val MAX_STRING_LENGTH = 50
private const val MIN_LONG_VALUE = 100L

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MICROSECONDS)
open class ComparisonBenchmark {
    private lateinit var data: BenchmarkData
    private lateinit var mapData: Map<String, Any>
    private val ktoon = Ktoon.Default
    private val json = Json.Default

    @Setup
    fun setup() {
        data =
            Instancio.of(BenchmarkData::class.java)
                .withSeed(0)
                .withSetting(Keys.COLLECTION_MIN_SIZE, COLLECTION_SIZE)
                .withSetting(Keys.COLLECTION_MAX_SIZE, COLLECTION_SIZE)
                .withSetting(Keys.STRING_MIN_LENGTH, MIN_STRING_LENGTH)
                .withSetting(Keys.STRING_MAX_LENGTH, MAX_STRING_LENGTH)
                .withSetting(Keys.LONG_MIN, MIN_LONG_VALUE)
                .withSetting(Keys.LONG_MAX, Int.MAX_VALUE.toLong())
                .create()

        // Kotlin-TOON treats data classes as strings. Prepare its map input outside the timed code.
        mapData = data.asMap()
        check(ktoon.decodeFromString<BenchmarkData>(benchmarkKtoon()) == data)
        check(ktoon.decodeFromString<BenchmarkData>(benchmarkJtoon()) == data)
        check(ktoon.decodeFromString<BenchmarkData>(benchmarkToonKotlin()) == data)
        check(ktoon.decodeFromString<BenchmarkData>(benchmarkJsonIo()) == data)
        check(json.decodeFromString<BenchmarkData>(benchmarkKotlinxJson()) == data)
    }

    @Benchmark
    fun benchmarkKtoon(): String {
        return ktoon.encodeToString(data)
    }

    @Benchmark
    fun benchmarkJtoon(): String {
        return JToon.encode(data)
    }

    @Benchmark
    fun benchmarkToonKotlin(): String {
        return Toon.encode(mapData)
    }

    @Benchmark
    fun benchmarkJsonIo(): String {
        return JsonIo.toToon(data)
    }

    @Benchmark
    fun benchmarkKotlinxJson(): String {
        return json.encodeToString(data)
    }
}

private fun BenchmarkData.asMap(): Map<String, Any> =
    mapOf(
        "name" to name,
        "id" to id,
        "items" to items,
        "nested" to
            mapOf(
                "description" to nested.description,
                "active" to nested.active,
                "score" to nested.score,
            ),
        "moreItems" to moreItems,
        "rows" to
            rows.map {
                mapOf("id" to it.id, "active" to it.active, "name" to it.name, "value" to it.value)
            },
    )

@Serializable
data class BenchmarkData(
    val name: String,
    val id: Long,
    val items: List<String>,
    val nested: NestedData,
    val moreItems: List<Long>,
    val rows: List<Row>,
)

@Serializable data class Row(val id: Long, val active: Boolean, val name: String, val value: String)

@Serializable data class NestedData(val description: String, val active: Boolean, val score: Double)
