package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.util.isFieldBasedObjectKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/**
 * Where a finished capture is delivered. Objects deliver a [CapturedElement.Object] (parallel names
 * and values), while arrays deliver their element list directly.
 */
internal sealed interface CaptureSink {
    fun interface Fields : CaptureSink {
        fun complete(obj: CapturedElement.Object)
    }

    fun interface Elements : CaptureSink {
        fun complete(values: List<Any>)
    }
}

/** Factory for encoders that collect [CapturedElement] trees for layout selection or sorting. */
internal object CapturingEncoder {

    /** Maps and objects deliver the same named fields, but maps serialize keys separately. */
    fun forObject(
        config: KtoonConfiguration,
        serializersModule: SerializersModule,
        descriptor: SerialDescriptor,
        nestingDepth: Int,
        onComplete: CaptureSink.Fields,
    ): CompositeEncoder =
        if (descriptor.kind == StructureKind.MAP) {
            forMap(config, serializersModule, true, nestingDepth, -1, onComplete)
        } else {
            CapturingObjectEncoder(
                config,
                serializersModule,
                descriptor,
                nestingDepth,
                null,
                onComplete,
            )
        }

    /** Captures a map with a known entry count when available from `beginCollection`. */
    @Suppress("LongParameterList")
    fun forMap(
        config: KtoonConfiguration,
        serializersModule: SerializersModule,
        trackCollisions: Boolean,
        nestingDepth: Int,
        initialCapacity: Int,
        onComplete: CaptureSink.Fields,
    ): CompositeEncoder =
        CapturingMapEncoder(
            config,
            serializersModule,
            nestingDepth,
            initialCapacity,
            trackCollisions,
            onComplete,
        )

    /** Captures the elements of an array, which have positions rather than names. */
    fun forArray(
        config: KtoonConfiguration,
        serializersModule: SerializersModule,
        nestingDepth: Int,
        initialCapacity: Int = -1,
        onComplete: CaptureSink.Elements,
    ): CompositeEncoder =
        CapturingArrayEncoder(
            config,
            serializersModule,
            nestingDepth,
            initialCapacity,
            onComplete,
        )
}

/**
 * Collects an array's elements into a pre-sized list, reusing field-name lists across equal rows.
 */
private class CapturingArrayEncoder(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    private val nestingDepth: Int,
    initialCapacity: Int,
    private val sink: CaptureSink.Elements,
) : PrimitiveEncoder(config, serializersModule) {

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    private val values = if (initialCapacity >= 0) ArrayList<Any>(initialCapacity) else ArrayList()
    private var lastChildDescriptor: SerialDescriptor? = null
    private var lastChildNames: List<String>? = null

    override fun <T> encodeSerializableValue(serializer: SerializationStrategy<T>, value: T) {
        val entrySerializer = serializer.stringMapValueSerializer()
        if (entrySerializer != null && value is Map<*, *>) {
            captureStringMap(value, entrySerializer)
        } else {
            super.encodeSerializableValue(serializer, value)
        }
    }

    // A built-in String-keyed map already supplies the row's names. Only its values need encoding.
    private fun captureStringMap(map: Map<*, *>, serializer: SerializationStrategy<Any?>) {
        if (map.isEmpty()) {
            config.checkEncoderNesting(nestingDepth + 1)
            values.add(EMPTY_MAP)
            return
        }
        val names = ArrayList<String>(map.size)
        val row = CapturingArrayEncoder(config, serializersModule, nestingDepth + 1, map.size) {}
        for ((key, value) in map) {
            names.add(key as String)
            row.encodeSerializableValue(serializer, value)
        }
        values.add(CapturedElement.Object(names, row.values, uniqueNames = true))
    }

    override fun writePrimitive(value: String) {
        values.add(value)
    }

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        captureElement(descriptor, initialCapacity = -1)

    override fun beginCollection(
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder = captureElement(descriptor, initialCapacity = trustedSize(collectionSize))

    private fun captureElement(
        descriptor: SerialDescriptor,
        initialCapacity: Int,
    ): CompositeEncoder =
        when {
            descriptor.kind == StructureKind.LIST ->
                CapturingEncoder.forArray(
                    config,
                    serializersModule,
                    nestingDepth + 1,
                    initialCapacity,
                ) {
                    values.add(CapturedElement.Array(it))
                }
            descriptor.kind == StructureKind.MAP ->
                CapturingEncoder.forMap(
                    config,
                    serializersModule,
                    !hasDistinctStringKeys(),
                    nestingDepth + 1,
                    initialCapacity,
                ) {
                    values.add(it)
                }
            descriptor.isFieldBasedObjectKind() -> {
                val cachedNames =
                    if (
                        descriptor === lastChildDescriptor && !descriptor.shouldSortFields(config)
                    ) {
                        lastChildNames
                    } else {
                        null
                    }
                CapturingObjectEncoder(
                    config,
                    serializersModule,
                    descriptor,
                    nestingDepth + 1,
                    cachedNames,
                ) { obj ->
                    if (
                        cachedNames == null &&
                            !descriptor.shouldSortFields(config) &&
                            matchesDescriptorNames(descriptor, obj.names)
                    ) {
                        lastChildDescriptor = descriptor
                        lastChildNames = obj.names
                    }
                    values.add(obj)
                }
            }
            else -> rejectStructureKind(descriptor)
        }

    override fun endStructure(descriptor: SerialDescriptor) {
        sink.complete(values)
    }

    private companion object {
        val EMPTY_MAP = CapturedElement.Object(emptyList(), emptyList(), uniqueNames = true)
    }
}

/** Collects an object's fields into parallel name/value lists without per-field `Pair` wrappers. */
@Suppress("LongParameterList")
private class CapturingObjectEncoder(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    private val containerDescriptor: SerialDescriptor,
    private val nestingDepth: Int,
    private val sharedNames: List<String>?,
    private val sink: CaptureSink.Fields,
) : PrimitiveEncoder(config, serializersModule) {

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    private val expectedCapacity = containerDescriptor.elementsCount.coerceAtLeast(0)
    private val values = ArrayList<Any>(expectedCapacity)
    @Suppress("DoubleMutabilityForCollection")
    private var ownNames = if (sharedNames == null) ArrayList<String>(expectedCapacity) else null
    private var currentIndex = -1

    private fun recordValue(value: Any) {
        // Reuse the previous row's names until a field is omitted or emitted out of order.
        if (ownNames == null && currentIndex != values.size) {
            ownNames = checkNotNull(sharedNames).copyPrefix(values.size)
        }
        ownNames?.add(containerDescriptor.getElementName(currentIndex))
        values.add(value)
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun shouldEncodeElementDefault(descriptor: SerialDescriptor, index: Int) =
        config.encodeDefaults

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        currentIndex = index
        return true
    }

    override fun writePrimitive(value: String) = recordValue(value)

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        captureChild(descriptor, config, nestingDepth + 1, initialCapacity = -1) { recordValue(it) }

    override fun beginCollection(
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder =
        captureChild(
            descriptor,
            config,
            nestingDepth + 1,
            initialCapacity = trustedSize(collectionSize),
        ) {
            recordValue(it)
        }

    override fun endStructure(descriptor: SerialDescriptor) {
        val names =
            ownNames
                ?: checkNotNull(sharedNames).let {
                    if (it.size == values.size) it else it.copyPrefix(values.size)
                }
        sink.complete(captureFields(names, values, sort = descriptor.shouldSortFields(config)))
    }
}

/**
 * Captures map entries in encounter order into parallel lists, leaving key quoting to [ToonWriter].
 */
@Suppress("LongParameterList")
private class CapturingMapEncoder(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    private val nestingDepth: Int,
    initialCapacity: Int,
    trackKeyCollisions: Boolean,
    private val sink: CaptureSink.Fields,
) :
    AbstractMapEncoder(
        config,
        serializersModule,
        trackKeyCollisions,
    ) {

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    private val names =
        if (initialCapacity >= 0) ArrayList<String>(initialCapacity) else ArrayList()
    private val values = if (initialCapacity >= 0) ArrayList<Any>(initialCapacity) else ArrayList()

    override fun writeMapValue(key: String, valueToken: String) {
        names.add(key)
        values.add(valueToken)
    }

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder =
        captureChild(descriptor, config, nestingDepth + 1, initialCapacity = -1) {
            names.add(key)
            values.add(it)
        }

    override fun beginMapCollection(
        key: String,
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder =
        captureChild(
            descriptor,
            config,
            nestingDepth + 1,
            initialCapacity = trustedSize(collectionSize),
        ) {
            names.add(key)
            values.add(it)
        }

    override fun endStructure(descriptor: SerialDescriptor) {
        sink.complete(CapturedElement.Object(names, values, uniqueNames = true))
    }
}

/** A captured parent needs all of its children, even those we could otherwise stream. */
private inline fun PrimitiveEncoder.captureChild(
    descriptor: SerialDescriptor,
    config: KtoonConfiguration,
    nestingDepth: Int,
    initialCapacity: Int,
    crossinline add: (CapturedElement) -> Unit,
): CompositeEncoder =
    when {
        descriptor.kind == StructureKind.LIST ->
            CapturingEncoder.forArray(config, serializersModule, nestingDepth, initialCapacity) {
                add(CapturedElement.Array(it))
            }
        descriptor.kind == StructureKind.MAP ->
            CapturingEncoder.forMap(
                config,
                serializersModule,
                !hasDistinctStringKeys(),
                nestingDepth,
                initialCapacity,
            ) {
                add(it)
            }
        descriptor.isFieldBasedObjectKind() ->
            CapturingEncoder.forObject(config, serializersModule, descriptor, nestingDepth) {
                add(it)
            }
        else -> rejectStructureKind(descriptor)
    }

private fun matchesDescriptorNames(descriptor: SerialDescriptor, names: List<String>): Boolean {
    val count = descriptor.elementsCount
    var matches = names.size == count
    var i = 0
    while (matches && i < count) {
        matches = names[i] == descriptor.getElementName(i)
        i++
    }
    return matches
}
