package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonEncodingException
import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/**
 * Map serializers alternate keys and values. Keep keys raw until the writer knows their position.
 */
internal abstract class AbstractMapEncoder(
    config: KtoonConfiguration,
    serializersModule: SerializersModule,
    valueQuotingContext: QuotingContext,
) : PrimitiveEncoder(config, serializersModule, valueQuotingContext) {
    private val keyNames = MapKeyNames()
    private var isKey = true
    private var currentKey: String? = null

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

    final override fun writePrimitive(value: String) {
        if (isKey) currentKey = keyNames.claim(value) else writeMapValue(takeKey(), value)
    }

    final override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        require(!isKey) { "TOON does not support complex keys in maps" }
        return beginMapValue(takeKey(), descriptor)
    }

    private fun takeKey(): String {
        val key = currentKey ?: error("Map value encoded without preceding key")
        currentKey = null
        return key
    }

    final override fun encodeNull() {
        // A null key would collide with the string key "null".
        if (isKey) throw KtoonEncodingException("TOON does not support null keys in maps")
        super.encodeNull()
    }

    final override fun encodeString(value: String) {
        if (isKey) writePrimitive(value) else super.encodeString(value)
    }

    final override fun encodeFloat(value: Float) {
        if (isKey) writePrimitive(keyNames.format(value)) else super.encodeFloat(value)
    }

    final override fun encodeDouble(value: Double) {
        if (isKey) writePrimitive(keyNames.format(value)) else super.encodeDouble(value)
    }
}
