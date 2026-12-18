package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonEncodingException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** The header is already written, so flattening the structure would silently corrupt the output. */
private fun rejectStructure(descriptor: SerialDescriptor): Nothing =
    throw KtoonEncodingException(
        "Cannot write '${descriptor.serialName}' here: " +
            "its serializer's descriptor declares a primitive value",
    )

/** The header already promises objects, so a bare value would not parse as one of them. */
private fun rejectPrimitive(): Nothing =
    throw KtoonEncodingException(
        "Cannot write a primitive value here: its serializer's descriptor declares an object",
    )

/**
 * Streams a known-size inline primitive array directly into [ToonWriter] after its header has been
 * emitted, avoiding any intermediate capture list or wrapper objects.
 */
internal class StreamingInlineArrayEncoder(
    writer: ToonWriter,
    serializersModule: SerializersModule,
) : DirectToonEncoder(writer, serializersModule) {

    private var wroteAny = false

    override fun prepareDirectValue(): Boolean {
        if (wroteAny) {
            writer.writeDelimiter()
        } else {
            writer.writeSpace()
            wroteAny = true
        }
        return true
    }

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        rejectStructure(descriptor)
}

/**
 * Streams a single tabular row — including any statically nested uniform object groups — directly
 * into [ToonWriter]. Reused across every row of a [StreamingTabularArrayEncoder] or
 * [StreamingKeyedTableEncoder] so rows allocate zero encoder objects.
 */
internal class StreamingTableRowEncoder(
    writer: ToonWriter,
    serializersModule: SerializersModule,
) : DirectToonEncoder(writer, serializersModule) {

    private var wroteAnyCell = false

    /** True at the row itself and at nested group columns, the only places a structure fits. */
    private var expectsStructure = true

    fun reset(): StreamingTableRowEncoder {
        wroteAnyCell = false
        expectsStructure = true
        return this
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun shouldEncodeElementDefault(descriptor: SerialDescriptor, index: Int) =
        config.encodeDefaults

    override fun prepareDirectValue(): Boolean {
        if (wroteAnyCell) {
            writer.writeDelimiter()
        } else {
            wroteAnyCell = true
        }
        return true
    }

    // Generated rows write built-in primitives directly, so only other columns pay for this check.
    override fun <T> encodeSerializableElement(
        descriptor: SerialDescriptor,
        index: Int,
        serializer: SerializationStrategy<T>,
        value: T,
    ) {
        // Unsigned numbers are inline classes but occupy a single cell.
        val field = descriptor.getElementDescriptor(index)
        expectsStructure = field.kind == StructureKind.CLASS && !field.isInline
        super.encodeSerializableElement(descriptor, index, serializer, value)
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun <T : Any> encodeNullableSerializableElement(
        descriptor: SerialDescriptor,
        index: Int,
        serializer: SerializationStrategy<T>,
        value: T?,
    ) {
        expectsStructure = false // Nullable objects never form a static group.
        super.encodeNullableSerializableElement(descriptor, index, serializer, value)
    }

    // Nested uniform object columns flatten their cells directly onto the same delimited row
    // (§9.3).
    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        if (expectsStructure) this else rejectStructure(descriptor)
}

/**
 * Built-in collections reuse one element serializer, first exposed on element zero. Wait until then
 * to commit the header so custom serializers can use the normal encounter-order path.
 */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("LongParameterList")
internal class StreamingTabularArrayEncoder(
    private val writer: ToonWriter,
    override val serializersModule: SerializersModule,
    private val key: String?,
    private val size: Int,
    private val columns: TableSchema,
    private val indentLevel: Int,
    private val nestingDepth: Int,
) : AbstractEncoder() {

    private val rowEncoder = StreamingTableRowEncoder(writer, serializersModule)
    private var capture: CompositeEncoder? = null

    override fun <T> encodeSerializableElement(
        descriptor: SerialDescriptor,
        index: Int,
        serializer: SerializationStrategy<T>,
        value: T,
    ) {
        if (index == 0) {
            if (columns.canStreamRows(serializer)) {
                writer.writeArrayHeader(key, size, columns)
            } else {
                capture = captureToonArray(writer, nestingDepth, key, indentLevel, size)
            }
        }
        val fallback = capture
        if (fallback == null) {
            writer.writeNewlineAndIndent(indentLevel + 1)
            serializer.serialize(rowEncoder.reset(), value)
        } else {
            fallback.encodeSerializableElement(descriptor, index, serializer, value)
        }
    }

    override fun endStructure(descriptor: SerialDescriptor) {
        capture?.endStructure(descriptor)
    }
}

/**
 * Streams a §9.5 keyed table directly into [ToonWriter] using one reused
 * [StreamingTableRowEncoder].
 */
internal class StreamingKeyedTableEncoder(
    private val writer: ToonWriter,
    serializersModule: SerializersModule,
    private val rowIndentLevel: Int,
    trackKeyCollisions: Boolean,
) :
    AbstractMapEncoder(
        writer.config,
        serializersModule,
        trackKeyCollisions,
    ) {

    private val rowEncoder = StreamingTableRowEncoder(writer, serializersModule)

    override fun writeMapValue(key: String, valueToken: String) = rejectPrimitive()

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder {
        writer.writeNewlineAndIndent(rowIndentLevel)
        writer.writeKeyColonSpace(key)
        return rowEncoder.reset()
    }
}

/**
 * Streams a §9.4 list-form array of non-tabular objects directly into [ToonWriter], avoiding
 * capturing every object and its nested collections in memory.
 */
internal class StreamingListArrayEncoder(
    private val writer: ToonWriter,
    serializersModule: SerializersModule,
    private val itemIndentLevel: Int,
    nestingDepth: Int,
) : PrimitiveEncoder(writer.config, serializersModule) {

    private val itemEncoder =
        ToonObjectEncoder(
            writer,
            serializersModule,
            indentLevel = itemIndentLevel + 1,
            nestingDepth = nestingDepth + 1,
            isRoot = false,
            firstFieldInline = true,
        )

    override fun writePrimitive(value: String) = rejectPrimitive()

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        writer.writeNewlineAndIndent(itemIndentLevel)
        writer.writeDashSpace()
        return itemEncoder.reset()
    }
}
