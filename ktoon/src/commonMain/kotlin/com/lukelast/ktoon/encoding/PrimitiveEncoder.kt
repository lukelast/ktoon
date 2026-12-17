package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import com.lukelast.ktoon.util.isUnsignedDescriptor
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.modules.SerializersModule

/** Converts Kotlin primitives to TOON tokens for both direct output and capture. */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("TooManyFunctions")
internal abstract class PrimitiveEncoder(
    protected val config: KtoonConfiguration,
    final override val serializersModule: SerializersModule,
) : AbstractEncoder(), ToonNumberSink {

    protected open val valueQuotingContext: QuotingContext
        get() = QuotingContext.CAPTURED_VALUE

    // Only built-in collections can bypass the order and collision checks. Their serializer
    // opens the collection here and then writes its elements through a separate child encoder.
    internal var collectionSerializer: SerializationStrategy<*>? = null
        private set

    override fun <T> encodeSerializableValue(serializer: SerializationStrategy<T>, value: T) {
        if (!serializer.isBuiltInCollection()) {
            serializer.serialize(this, value)
            return
        }
        collectionSerializer = serializer
        try {
            serializer.serialize(this, value)
        } finally {
            collectionSerializer = null
        }
    }

    /**
     * Receives an already encoded value token or, from a map encoder at a key position, a raw key.
     */
    protected abstract fun writePrimitive(value: String)

    override fun encodeNumberLiteral(literal: String) = writePrimitive(literal)

    override fun encodeNull() = writePrimitive("null")

    override fun encodeBoolean(value: Boolean) = writePrimitive(if (value) "true" else "false")

    override fun encodeByte(value: Byte) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeShort(value: Short) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeInt(value: Int) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeLong(value: Long) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeFloat(value: Float) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeDouble(value: Double) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeString(value: String) =
        writePrimitive(
            StringQuoting.quoteIfNeeded(
                value,
                valueQuotingContext,
                StringQuoting.specialTableFor(config.delimiter),
            ),
        )

    final override fun encodeChar(value: Char) = encodeString(value.toString())

    final override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) =
        encodeString(enumDescriptor.getElementName(index))

    final override fun encodeInline(descriptor: SerialDescriptor): Encoder =
        if (isUnsignedDescriptor(descriptor)) {
            UnsignedNumberEncoder(serializersModule) { writePrimitive(it) }
        } else {
            super.encodeInline(descriptor)
        }
}

/**
 * Base for encoders that stream directly into [ToonWriter], formatting numbers and quoted strings
 * straight into the output buffer without allocating intermediate tokens.
 */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("TooManyFunctions")
internal abstract class DirectToonEncoder(
    protected val writer: ToonWriter,
    serializersModule: SerializersModule,
) : PrimitiveEncoder(writer.config, serializersModule) {

    /** Emits any prefix before a primitive value (key+colon+space, delimiter, or space). */
    protected abstract fun prepareDirectValue(): Boolean

    final override fun writePrimitive(value: String) {
        if (prepareDirectValue()) writer.write(value)
    }

    final override fun encodeNull() {
        if (prepareDirectValue()) writer.writeNull()
    }

    final override fun encodeBoolean(value: Boolean) {
        if (prepareDirectValue()) writer.writeBoolean(value)
    }

    final override fun encodeByte(value: Byte) {
        if (prepareDirectValue()) writer.writeInt(value.toInt())
    }

    final override fun encodeShort(value: Short) {
        if (prepareDirectValue()) writer.writeInt(value.toInt())
    }

    final override fun encodeInt(value: Int) {
        if (prepareDirectValue()) writer.writeInt(value)
    }

    final override fun encodeLong(value: Long) {
        if (prepareDirectValue()) writer.writeLong(value)
    }

    final override fun encodeFloat(value: Float) {
        if (prepareDirectValue()) writer.writeFloat(value)
    }

    final override fun encodeDouble(value: Double) {
        if (prepareDirectValue()) writer.writeDouble(value)
    }

    final override fun encodeString(value: String) {
        if (prepareDirectValue()) writer.writeQuotedValue(value, valueQuotingContext)
    }
}
