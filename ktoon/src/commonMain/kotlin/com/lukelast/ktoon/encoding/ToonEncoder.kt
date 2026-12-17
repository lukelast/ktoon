package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.util.isUnsignedDescriptor
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.modules.SerializersModule

/** Root encoder for TOON format. */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("TooManyFunctions")
internal class ToonEncoder(
    private val writer: ToonWriter,
    override val serializersModule: SerializersModule,
) : AbstractEncoder(), ToonNumberSink {
    private val config = writer.config

    override fun encodeNumberLiteral(literal: String) =
        writer.write(NumberNormalizer.normalizeLiteral(literal))

    override fun encodeNull() = writer.write("null")

    override fun encodeBoolean(value: Boolean) = writer.write(if (value) "true" else "false")

    override fun encodeByte(value: Byte) = writer.write(NumberNormalizer.normalize(value))

    override fun encodeShort(value: Short) = writer.write(NumberNormalizer.normalize(value))

    override fun encodeInt(value: Int) = writer.write(NumberNormalizer.normalize(value))

    override fun encodeLong(value: Long) = writer.write(NumberNormalizer.normalize(value))

    override fun encodeFloat(value: Float) = writer.write(NumberNormalizer.normalize(value))

    override fun encodeDouble(value: Double) = writer.write(NumberNormalizer.normalize(value))

    override fun encodeChar(value: Char) = writeRootText(value.toString())

    override fun encodeString(value: String) = writeRootText(value)

    override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) =
        writeRootText(enumDescriptor.getElementName(index))

    /** Writes a primitive that is the whole document, where root-only quoting rules apply. */
    private fun writeRootText(value: String) =
        writer.write(
            StringQuoting.quote(
                value,
                StringQuoting.QuotingContext.ROOT_VALUE,
                config.delimiter.char,
            ),
        )

    override fun encodeInline(descriptor: SerialDescriptor): Encoder =
        if (isUnsignedDescriptor(descriptor)) {
            UnsignedNumberEncoder(serializersModule) { writer.write(it) }
        } else {
            super.encodeInline(descriptor)
        }

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        beginToonStructure(descriptor, writer, depth = 1)

    override fun endStructure(descriptor: SerialDescriptor) = Unit
}
