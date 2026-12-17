package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import com.lukelast.ktoon.util.isUnsignedDescriptor
import kotlinx.serialization.ExperimentalSerializationApi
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
    private val valueQuotingContext: QuotingContext,
) : AbstractEncoder(), ToonNumberSink {

    /**
     * Receives an already encoded value token or, from a map encoder at a key position, a raw key.
     */
    protected abstract fun writePrimitive(value: String)

    final override fun encodeNumberLiteral(literal: String) =
        writePrimitive(NumberNormalizer.normalizeLiteral(literal))

    override fun encodeNull() = writePrimitive("null")

    final override fun encodeBoolean(value: Boolean) =
        writePrimitive(if (value) "true" else "false")

    final override fun encodeByte(value: Byte) = writePrimitive(NumberNormalizer.normalize(value))

    final override fun encodeShort(value: Short) = writePrimitive(NumberNormalizer.normalize(value))

    final override fun encodeInt(value: Int) = writePrimitive(NumberNormalizer.normalize(value))

    final override fun encodeLong(value: Long) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeFloat(value: Float) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeDouble(value: Double) = writePrimitive(NumberNormalizer.normalize(value))

    override fun encodeString(value: String) =
        writePrimitive(
            StringQuoting.quoteIfNeeded(value, valueQuotingContext, config.delimiter.char),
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
