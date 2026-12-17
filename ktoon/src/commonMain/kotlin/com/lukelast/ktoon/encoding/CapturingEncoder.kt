package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.util.isFieldBasedObjectKind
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
    private val containerDescriptor: SerialDescriptor,
    private val nestingDepth: Int,
    private val sink: CaptureSink,
) : PrimitiveEncoder(config, serializersModule, StringQuoting.QuotingContext.CAPTURED_VALUE) {

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    companion object {
        /** Maps and objects deliver the same named fields, but maps serialize keys separately. */
        fun forObject(
            config: KtoonConfiguration,
            serializersModule: SerializersModule,
            descriptor: SerialDescriptor,
            nestingDepth: Int,
            onComplete: CaptureSink.Fields,
        ): CompositeEncoder =
            if (descriptor.kind == StructureKind.MAP) {
                CapturingMapEncoder(config, serializersModule, nestingDepth, onComplete)
            } else {
                CapturingEncoder(config, serializersModule, descriptor, nestingDepth, onComplete)
            }

        /** Captures the elements of an array, which have positions rather than names. */
        fun forArray(
            config: KtoonConfiguration,
            serializersModule: SerializersModule,
            descriptor: SerialDescriptor,
            nestingDepth: Int,
            onComplete: CaptureSink.Elements,
        ): CapturingEncoder =
            CapturingEncoder(config, serializersModule, descriptor, nestingDepth, onComplete)
    }

    private val values = ArrayList<CapturedElement>()

    /** Field names, parallel to [values]; left empty when capturing an array. */
    private val names = ArrayList<String>()
    private var currentIndex = -1

    private fun add(value: CapturedElement) {
        if (sink is CaptureSink.Fields) names.add(containerDescriptor.getElementName(currentIndex))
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
        captureChild(descriptor, config, nestingDepth + 1) { add(it) }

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
    private val nestingDepth: Int,
    private val sink: CaptureSink.Fields,
) : AbstractMapEncoder(config, serializersModule, StringQuoting.QuotingContext.CAPTURED_VALUE) {

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    private val entries = mutableListOf<Pair<String, CapturedElement>>()

    override fun writeMapValue(key: String, valueToken: String) {
        entries.add(key to CapturedElement.Primitive(valueToken))
    }

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder =
        captureChild(descriptor, config, nestingDepth + 1) { entries.add(key to it) }

    override fun endStructure(descriptor: SerialDescriptor) {
        sink.complete(entries)
    }
}

/** A captured parent needs all of its children, even those we could otherwise stream. */
private inline fun CompositeEncoder.captureChild(
    descriptor: SerialDescriptor,
    config: KtoonConfiguration,
    nestingDepth: Int,
    crossinline add: (CapturedElement) -> Unit,
): CompositeEncoder =
    when {
        descriptor.kind == StructureKind.LIST ->
            CapturingEncoder.forArray(config, serializersModule, descriptor, nestingDepth) {
                add(CapturedElement.Array(it))
            }
        descriptor.isFieldBasedObjectKind() || descriptor.kind == StructureKind.MAP ->
            CapturingEncoder.forObject(config, serializersModule, descriptor, nestingDepth) {
                add(CapturedElement.Object(it))
            }
        else -> this
    }
