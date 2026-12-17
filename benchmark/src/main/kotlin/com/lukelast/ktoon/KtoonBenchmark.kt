package com.lukelast.ktoon

import kotlin.time.Instant
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Build inputs and resolve serializers before timing the public encoding methods. */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MICROSECONDS)
@Suppress("TooManyFunctions") // Each workload needs its own JMH result.
open class KtoonBenchmark {
    private val ktoon = Ktoon.Default
    private val data = KtoonBenchmarkData()

    private val configSerializer = ServerConfig.serializer()
    private val reportSerializer = ServiceReport.serializer()
    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())
    private val logRowSerializer = ListSerializer(LogRow.serializer())
    private val customLogRowSerializer = ListSerializer(CustomLogRow.serializer())
    private val timedEventSerializer = ListSerializer(TimedEvent.serializer())
    private val readingSerializer = ListSerializer(Reading.serializer())
    private val metricsSerializer = MapSerializer(String.serializer(), Metrics.serializer())
    private val orderSerializer = ListSerializer(Order.serializer())
    private val seriesSerializer = Series.serializer()
    private val stringListSerializer = ListSerializer(String.serializer())
    private val numberListSerializer = ListSerializer(Double.serializer())
    private val requestIdListSerializer = ListSerializer(RequestIdSerializer)
    private val instantListSerializer = ListSerializer(Instant.serializer())

    /** Fail the smoke run if a fixture silently switches to a different output form. */
    @Setup
    fun verifyFixtures() {
        check(
            encodeTabular()
                .startsWith("[${data.logRows.size}]{id,level,service,message,durationMs,ok}:"),
        )
        check(encodeTabularCustom() == encodeTabular())
        check(encodeTabularInstant().startsWith("[${data.events.size}]{id,at,message}:"))
        check(encodeCustomValues().startsWith("[${data.requestIds.size}]: "))
        check(encodeInstants().startsWith("[${data.instants.size}]: "))
        check(
            encodeTabularNested()
                .startsWith("[${data.readings.size}]{sensor,celsius,at{lat,lon}}:"),
        )
        check(encodeKeyedTabular().startsWith("[${data.services.size}:]{p50,p95,p99,errors}:"))
        check(encodeListFallback().startsWith("[${data.orders.size}]:\n  - "))
        val report = encodeMixedDocument()
        check(encodeJsonString() == report)
        check(encodeJsonElement() == report)
    }

    @Benchmark fun encodeSmallObject(): String = ktoon.encodeToString(configSerializer, data.server)

    @Benchmark
    fun encodeMixedDocument(): String = ktoon.encodeToString(reportSerializer, data.report)

    @Benchmark fun encodeMap(): String = ktoon.encodeToString(mapSerializer, data.labels)

    @Benchmark fun encodeTabular(): String = ktoon.encodeToString(logRowSerializer, data.logRows)

    /** Writes the same output as [encodeTabular], so the difference is the custom columns. */
    @Benchmark
    fun encodeTabularCustom(): String =
        ktoon.encodeToString(customLogRowSerializer, data.customLogRows)

    @Benchmark
    fun encodeTabularInstant(): String = ktoon.encodeToString(timedEventSerializer, data.events)

    @Benchmark
    fun encodeTabularNested(): String = ktoon.encodeToString(readingSerializer, data.readings)

    @Benchmark
    fun encodeKeyedTabular(): String = ktoon.encodeToString(metricsSerializer, data.services)

    /** An array in the last column forces a fallback to list form. */
    @Benchmark fun encodeListFallback(): String = ktoon.encodeToString(orderSerializer, data.orders)

    @Benchmark
    fun encodeInlineArrays(): String = ktoon.encodeToString(seriesSerializer, data.series)

    @Benchmark
    fun encodePlainStrings(): String = ktoon.encodeToString(stringListSerializer, data.plainStrings)

    @Benchmark
    fun encodeQuotedStrings(): String =
        ktoon.encodeToString(stringListSerializer, data.quotedStrings)

    @Benchmark
    fun encodeUnicodeStrings(): String =
        ktoon.encodeToString(stringListSerializer, data.unicodeStrings)

    @Benchmark
    fun encodeNumbers(): String = ktoon.encodeToString(numberListSerializer, data.numbers)

    @Benchmark
    fun encodeScientificNumbers(): String =
        ktoon.encodeToString(numberListSerializer, data.scientificNumbers)

    @Benchmark
    fun encodeCustomValues(): String =
        ktoon.encodeToString(requestIdListSerializer, data.requestIds)

    @Benchmark
    fun encodeInstants(): String = ktoon.encodeToString(instantListSerializer, data.instants)

    @Benchmark fun encodeJsonString(): String = ktoon.encodeJsonToToon(data.jsonString)

    @Benchmark fun encodeJsonElement(): String = ktoon.encodeJsonToToon(data.jsonElement)
}
