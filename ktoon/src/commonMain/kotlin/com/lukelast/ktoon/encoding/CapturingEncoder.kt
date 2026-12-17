package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.util.isObjectKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/**
 * Where a finished capture is delivered. The two shapes differ in what a caller can use: an
 * object's fields carry names, while an array's elements carry only their position.
 */
internal sealed interface CaptureSink {
    fun interface Fields : CaptureSink {
        fun complete(entries: List<Pair<String, CapturedElement>>)
    }

    fun interface Elements : CaptureSink {
        fun complete(values: List<CapturedElement>)
    }
}

/** Collects [CapturedElement] values for field sorting and table detection. */
internal class CapturingEncoder
private constructor(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    private val descriptor: SerialDescriptor,
    private val depth: Int,
    private val sink: CaptureSink,
) : PrimitiveEncoder(config, serializersModule, StringQuoting.QuotingContext.ARRAY_ELEMENT) {

    init {
        config.checkEncoderNesting(depth)
    }

    companion object {
        /** Maps and objects deliver the same named fields, but maps serialize keys separately. */
        fun forObject(
            config: KtoonConfiguration,
            serializersModule: SerializersModule,
            descriptor: SerialDescriptor,
            depth: Int,
            onComplete: CaptureSink.Fields,
        ): CompositeEncoder =
            if (descriptor.kind == StructureKind.MAP) {
                CapturingMapEncoder(config, serializersModule, depth, onComplete)
            } else {
                CapturingEncoder(config, serializersModule, descriptor, depth, onComplete)
            }

        /** Captures the elements of an array, which have positions rather than names. */
        fun forArray(
            config: KtoonConfiguration,
            serializersModule: SerializersModule,
            descriptor: SerialDescriptor,
            depth: Int,
            onComplete: CaptureSink.Elements,
        ): CapturingEncoder =
            CapturingEncoder(config, serializersModule, descriptor, depth, onComplete)
    }

    private val values = ArrayList<CapturedElement>()

    /** Field names, parallel to [values]; left empty when capturing an array. */
    private val names = ArrayList<String>()
    private var currentIndex = -1

    private fun add(value: CapturedElement) {
        if (sink is CaptureSink.Fields) names.add(descriptor.getElementName(currentIndex))
        values.add(value)
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun shouldEncodeElementDefault(descriptor: SerialDescriptor, index: Int) =
        config.encodeDefaults

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        currentIndex = index
        return true
    }

    override fun writePrimitive(value: String) = add(CapturedElement.Primitive(value))

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        captureChild(descriptor, config, depth + 1) { add(it) }

    override fun endStructure(descriptor: SerialDescriptor) {
        when (sink) {
            is CaptureSink.Elements -> sink.complete(values)
            is CaptureSink.Fields -> {
                val entries = names.mapIndexed { i, name -> name to values[i] }
                sink.complete(
                    if (descriptor.shouldSortFields(config)) entries.sortedBy { it.first }
                    else entries,
                )
            }
        }
    }
}

/** Captures map entries in encounter order, leaving key quoting to [ToonWriter]. */
private class CapturingMapEncoder(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    private val depth: Int,
    private val onComplete: CaptureSink.Fields,
) : MapPrimitiveEncoder(config, serializersModule, StringQuoting.QuotingContext.ARRAY_ELEMENT) {

    init {
        config.checkEncoderNesting(depth)
    }

    private val entries = mutableListOf<Pair<String, CapturedElement>>()

    override fun writeMapValue(key: String, value: String) {
        entries.add(key to CapturedElement.Primitive(value))
    }

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder =
        captureChild(descriptor, config, depth + 1) { entries.add(key to it) }

    override fun endStructure(descriptor: SerialDescriptor) {
        onComplete.complete(entries)
    }
}

/** A captured parent needs all of its children, even those we could otherwise stream. */
private inline fun CompositeEncoder.captureChild(
    descriptor: SerialDescriptor,
    config: KtoonConfiguration,
    depth: Int,
    crossinline add: (CapturedElement) -> Unit,
): CompositeEncoder =
    when {
        descriptor.kind == StructureKind.LIST ->
            CapturingEncoder.forArray(config, serializersModule, descriptor, depth) {
                add(CapturedElement.Array(it))
            }
        descriptor.isObjectKind() || descriptor.kind == StructureKind.MAP ->
            CapturingEncoder.forObject(config, serializersModule, descriptor, depth) {
                add(CapturedElement.Object(it))
            }
        else -> this
    }
