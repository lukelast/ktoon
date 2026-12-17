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
        fun complete(entries: List<Pair<String, EncodedElement>>)
    }

    fun interface Elements : CaptureSink {
        fun complete(values: List<EncodedElement>)
    }
}

/**
 * Captures the values of one object or array during encoding, so that the form the value MUST take
 * under §9 can be selected once every value is known.
 *
 * Build one with [forObject] or [forArray]; the sink is the single record of which was captured.
 */
internal class ElementCapturer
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
                MapElementCapturer(config, serializersModule, depth, onComplete)
            } else {
                ElementCapturer(config, serializersModule, descriptor, depth, onComplete)
            }

        /** Captures the elements of an array, which have positions rather than names. */
        fun forArray(
            config: KtoonConfiguration,
            serializersModule: SerializersModule,
            descriptor: SerialDescriptor,
            depth: Int,
            onComplete: CaptureSink.Elements,
        ): ElementCapturer =
            ElementCapturer(config, serializersModule, descriptor, depth, onComplete)
    }

    private val values = ArrayList<EncodedElement>()

    /** Field names, parallel to [values]; left empty when capturing an array. */
    private val names = ArrayList<String>()
    private var currentIndex = -1

    private fun add(value: EncodedElement) {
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

    override fun writePrimitive(value: String) = add(EncodedElement.Primitive(value))

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        captureChild(descriptor, config, depth + 1) { add(it) }

    override fun endStructure(descriptor: SerialDescriptor) {
        when (sink) {
            is CaptureSink.Elements -> sink.complete(values)
            is CaptureSink.Fields -> {
                // The sortFields option orders an object's declared fields alphabetically. Array
                // elements and map entries keep their encounter order, so only class/object
                // captures are sorted.
                val entries = names.mapIndexed { i, name -> name to values[i] }
                val sortable =
                    config.sortFields &&
                        (descriptor.kind == StructureKind.CLASS ||
                            descriptor.kind == StructureKind.OBJECT)
                sink.complete(if (sortable) entries.sortedBy { it.first } else entries)
            }
        }
    }
}

/**
 * Captures map entries during encoding. Keys are captured raw (unquoted) so the writer can apply
 * key quoting; values are captured like [ElementCapturer] elements.
 */
private class MapElementCapturer(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    private val depth: Int,
    private val onComplete: CaptureSink.Fields,
) : MapPrimitiveEncoder(config, serializersModule, StringQuoting.QuotingContext.ARRAY_ELEMENT) {

    init {
        config.checkEncoderNesting(depth)
    }

    private val entries = mutableListOf<Pair<String, EncodedElement>>()

    override fun writeMapValue(key: String, value: String) {
        entries.add(key to EncodedElement.Primitive(value))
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
    crossinline add: (EncodedElement) -> Unit,
): CompositeEncoder =
    when {
        descriptor.kind == StructureKind.LIST ->
            ElementCapturer.forArray(config, serializersModule, descriptor, depth) {
                add(EncodedElement.NestedArray(it))
            }
        descriptor.isObjectKind() || descriptor.kind == StructureKind.MAP ->
            ElementCapturer.forObject(config, serializersModule, descriptor, depth) {
                add(EncodedElement.Structure(it))
            }
        else -> this
    }
