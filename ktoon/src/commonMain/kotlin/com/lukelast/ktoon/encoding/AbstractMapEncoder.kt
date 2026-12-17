package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonEncodingException
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/**
 * Map serializers alternate keys and values. Keep keys raw until the writer knows their position.
 */
@Suppress("TooManyFunctions")
internal abstract class AbstractMapEncoder(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    trackKeyCollisions: Boolean = true,
) : PrimitiveEncoder(config, serializersModule) {
    private val keyNames = if (trackKeyCollisions) MapKeyNames() else null
    protected var isKey = true
        private set

    private var currentKey: String? = null

    final override fun <T> encodeSerializableElement(
        descriptor: SerialDescriptor,
        index: Int,
        serializer: SerializationStrategy<T>,
        value: T,
    ) {
        if (keyNames == null) {
            // The built-in map serializer alternates unmodified String keys and values.
            if (index % 2 == 0) {
                beginEntry(index)
                currentKey = value as String
                return
            }
            isKey = false
        } else {
            encodeElement(descriptor, index)
        }
        encodeSerializableValue(serializer, value)
    }

    final override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        isKey = index % 2 == 0
        if (isKey) beginEntry(index)
        return true
    }

    protected open fun beginEntry(keyElementIndex: Int) = Unit

    protected abstract fun writeMapValue(key: String, valueToken: String)

    protected abstract fun beginMapValue(
        key: String,
        descriptor: SerialDescriptor,
    ): CompositeEncoder

    protected open fun beginMapCollection(
        key: String,
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder = beginMapValue(key, descriptor)

    final override fun writePrimitive(value: String) {
        if (isKey) {
            currentKey = keyNames?.claim(value) ?: value
        } else {
            writeMapValue(takeKey(), value)
        }
    }

    final override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        require(!isKey) { "TOON does not support complex keys in maps" }
        return beginMapValue(takeKey(), descriptor)
    }

    final override fun beginCollection(
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder {
        require(!isKey) { "TOON does not support complex keys in maps" }
        return beginMapCollection(takeKey(), descriptor, collectionSize)
    }

    protected fun takeKey(): String {
        val key = currentKey ?: error("Map value encoded without preceding key")
        currentKey = null
        return key
    }

    override fun encodeNull() {
        // A null key would collide with the string key "null".
        if (isKey) throw KtoonEncodingException("TOON does not support null keys in maps")
        super.encodeNull()
    }

    override fun encodeString(value: String) {
        if (isKey) writePrimitive(value) else super.encodeString(value)
    }

    override fun encodeFloat(value: Float) {
        if (isKey) writePrimitive(MapKeyNames.format(value)) else super.encodeFloat(value)
    }

    override fun encodeDouble(value: Double) {
        if (isKey) writePrimitive(MapKeyNames.format(value)) else super.encodeDouble(value)
    }
}
