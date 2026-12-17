@file:Suppress("MagicNumber") // Fixed values make runs reproducible.

package com.lukelast.ktoon

import kotlin.time.Instant
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json

private const val TABLE_ROWS = 200
private const val SERIES_POINTS = 500

internal class KtoonBenchmarkData {
    val server = ServerConfig("edge.internal.example", 8443, 32, true, "us west")
    val logRows =
        List(TABLE_ROWS) { i ->
            val row = LOG_ROW_SEED[i % LOG_ROW_SEED.size]
            row.copy(id = LOG_ROW_SEED.first().id + i, durationMs = row.durationMs + i)
        }
    val customLogRows = logRows.map {
        CustomLogRow(
            RequestId(it.id),
            it.level,
            ServiceName(it.service),
            it.message,
            it.durationMs,
            it.ok,
        )
    }
    val events = logRows.mapIndexed { i, row -> TimedEvent(row.id, instantAt(i), row.message) }
    val readings =
        List(TABLE_ROWS) { i ->
            val reading = READING_SEED[i % READING_SEED.size]
            reading.copy(sensor = "${reading.sensor} $i", celsius = reading.celsius + i % 5)
        }
    val orders =
        List(TABLE_ROWS) { i ->
            val order = ORDER_SEED[i % ORDER_SEED.size]
            order.copy(id = ORDER_SEED.first().id + i, total = order.total + i)
        }
    val services =
        (1..TABLE_ROWS).associate { i ->
            "service$i" to Metrics(i + 0.5, i + 22.25, i + 64.75, (i % 11).toLong())
        }

    // Mix bare and quoted keys in a flat map, which the encoder streams directly.
    val labels =
        (1..TABLE_ROWS).associate { i ->
            val key = if (i % 4 == 0) "display name $i" else "host$i"
            key to "edge-$i.example"
        }

    val series =
        Series(
            name = "cpu utilization",
            ticks = List(SERIES_POINTS) { 1700000000L + it * 60 },
            values = List(SERIES_POINTS) { (it * 37 % 800) / 8.0 },
            labels = List(SERIES_POINTS) { LABEL_SEED[it % LABEL_SEED.size] },
        )

    // Each string has the same UTF-16 length as its counterparts in the other two lists.
    val plainStrings = messages("worker", "server", "client", "router")
    val quotedStrings = messages("\"node\"", "us,nyc", "a\tb\nc!", "c:\\tmp")
    val unicodeStrings = messages("東京支店🚀", "서울지점🌏", "日本語の文字", "über新宿")

    val requestIds = List(SERIES_POINTS) { RequestId(90001L + it * 7) }
    val instants = List(SERIES_POINTS) { instantAt(it) }

    val numbers = List(SERIES_POINTS) { (it - 250) / 8.0 }
    // Both extremes require exponent expansion, even after checking for whole numbers.
    val scientificNumbers =
        List(SERIES_POINTS) { i -> if (i % 2 == 0) (i + 1) * 1e-10 else (i + 1) * 1e21 }

    // Two different nested objects trigger capture followed by ordinary object output.
    val report =
        ServiceReport(
            server = server,
            summary = Metrics(12.5, 48.25, 96.75, 3),
            tags = listOf("production", "edge", "us west"),
            events = logRows,
            nextPage = null,
        )
    val jsonElement = Json.encodeToJsonElement(ServiceReport.serializer(), report)
    val jsonString = jsonElement.toString()
}

private fun messages(vararg sources: String): List<String> =
    List(SERIES_POINTS) { i -> "request $i from ${sources[i % sources.size]}" }

private fun instantAt(index: Int): Instant = Instant.fromEpochSeconds(1700000000L + index * 61)

@Serializable
internal data class ServerConfig(
    val host: String,
    val port: Int,
    val workers: Int,
    val tls: Boolean,
    val region: String,
)

@Serializable
internal data class ServiceReport(
    val server: ServerConfig,
    val summary: Metrics,
    val tags: List<String>,
    val events: List<LogRow>,
    val nextPage: String?,
)

// ----- tabular -----

@Serializable
internal data class LogRow(
    val id: Long,
    val level: String,
    val service: String,
    val message: String,
    val durationMs: Int,
    val ok: Boolean,
)

private val LOG_ROW_SEED =
    listOf(
        LogRow(90001, "INFO", "auth", "session established", 12, true),
        LogRow(90002, "WARN", "billing", "retrying charge attempt", 148, true),
        LogRow(90003, "ERROR", "search", "index shard unavailable", 2044, false),
        LogRow(90004, "INFO", "cart", "item added to cart", 7, true),
        LogRow(90005, "DEBUG", "inventory", "stock level refreshed", 33, true),
        LogRow(90006, "INFO", "checkout", "payment authorized", 219, true),
        LogRow(90007, "ERROR", "shipping", "carrier rejected label", 870, false),
        LogRow(90008, "INFO", "reviews", "review published", 41, true),
        LogRow(90009, "WARN", "auth", "password nearing expiry", 18, true),
        LogRow(90010, "INFO", "billing", "invoice generated", 96, true),
    )

// ----- tabular with custom primitive serializers -----

// Both serializers do no formatting of their own, so timings show the encoder's overhead.

internal data class RequestId(val value: Long)

internal object RequestIdSerializer : KSerializer<RequestId> {
    override val descriptor = PrimitiveSerialDescriptor("RequestId", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: RequestId) = encoder.encodeLong(value.value)

    override fun deserialize(decoder: Decoder) = RequestId(decoder.decodeLong())
}

internal data class ServiceName(val value: String)

internal object ServiceNameSerializer : KSerializer<ServiceName> {
    override val descriptor = PrimitiveSerialDescriptor("ServiceName", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ServiceName) = encoder.encodeString(value.value)

    override fun deserialize(decoder: Decoder) = ServiceName(decoder.decodeString())
}

/** Mirrors [LogRow] with custom types in two columns. */
@Serializable
internal data class CustomLogRow(
    @Serializable(with = RequestIdSerializer::class) val id: RequestId,
    val level: String,
    @Serializable(with = ServiceNameSerializer::class) val service: ServiceName,
    val message: String,
    val durationMs: Int,
    val ok: Boolean,
)

@Serializable internal data class TimedEvent(val id: Long, val at: Instant, val message: String)

// ----- tabular with a nested-uniform column -----

@Serializable internal data class GeoPoint(val lat: Double, val lon: Double)

@Serializable internal data class Reading(val sensor: String, val celsius: Double, val at: GeoPoint)

private val READING_SEED =
    listOf(
        Reading("probe north", 21.5, GeoPoint(47.6062, -122.3321)),
        Reading("probe south", 18.25, GeoPoint(29.7604, -95.3698)),
        Reading("probe east", 24.75, GeoPoint(40.7128, -74.006)),
        Reading("probe west", 16.125, GeoPoint(37.7749, -122.4194)),
        Reading("probe central", 22.875, GeoPoint(41.8781, -87.6298)),
        Reading("probe alpine", 4.5, GeoPoint(39.7392, -104.9903)),
        Reading("probe coastal", 19.375, GeoPoint(25.7617, -80.1918)),
        Reading("probe desert", 33.625, GeoPoint(33.4484, -112.074)),
    )

// ----- tabular rejected, list fallback -----

@Serializable
internal data class Order(
    val id: Long,
    val customer: String,
    val total: Double,
    val tags: List<String>,
)

private val ORDER_SEED =
    listOf(
        Order(5001, "acme industries", 1299.5, listOf("priority", "gift wrap")),
        Order(5002, "globex", 84.25, listOf("standard")),
        Order(5003, "initech", 4310.75, listOf("priority", "insured", "signature")),
        Order(5004, "umbrella supply", 219.0, listOf("standard", "fragile")),
        Order(5005, "stark logistics", 15750.25, listOf("priority", "insured")),
        Order(5006, "wayne exports", 640.5, listOf("standard")),
        Order(5007, "tyrell produce", 92.125, listOf("perishable", "expedited")),
        Order(5008, "soylent foods", 1180.0, listOf("standard", "bulk")),
    )

// ----- keyed tabular -----

@Serializable
internal data class Metrics(val p50: Double, val p95: Double, val p99: Double, val errors: Long)

// ----- inline primitive arrays -----

@Serializable
internal data class Series(
    val name: String,
    val ticks: List<Long>,
    val values: List<Double>,
    val labels: List<String>,
)

private val LABEL_SEED = listOf("idle", "warm", "busy", "peak", "cooling", "steady")
