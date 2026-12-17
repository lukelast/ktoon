package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** Encoder for TOON maps (key-value pairs). */
@Suppress("TooManyFunctions")
internal class ToonMapEncoder(
    private val writer: ToonWriter,
    serializersModule: SerializersModule,
    private val indentLevel: Int,
    private val nestingDepth: Int,
    private val isRoot: Boolean,
    trackKeyCollisions: Boolean = true,
) :
    AbstractMapEncoder(
        writer.config,
        serializersModule,
        trackKeyCollisions,
    ) {

    override val valueQuotingContext
        get() = QuotingContext.OBJECT_VALUE

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    override fun beginEntry(keyElementIndex: Int) {
        if (!isRoot || keyElementIndex > 0) {
            writer.writeNewlineAndIndent(indentLevel)
        } else {
            writer.writeIndent(indentLevel)
        }
    }

    override fun writeMapValue(key: String, valueToken: String) =
        writer.writeKeyValue(key, valueToken)

    private fun writePendingKeyPrefix() {
        writer.writeKeyColonSpace(takeKey())
    }

    override fun encodeByte(value: Byte) {
        if (isKey) super.encodeByte(value)
        else {
            writePendingKeyPrefix()
            writer.writeInt(value.toInt())
        }
    }

    override fun encodeShort(value: Short) {
        if (isKey) super.encodeShort(value)
        else {
            writePendingKeyPrefix()
            writer.writeInt(value.toInt())
        }
    }

    override fun encodeInt(value: Int) {
        if (isKey) super.encodeInt(value)
        else {
            writePendingKeyPrefix()
            writer.writeInt(value)
        }
    }

    override fun encodeLong(value: Long) {
        if (isKey) super.encodeLong(value)
        else {
            writePendingKeyPrefix()
            writer.writeLong(value)
        }
    }

    override fun encodeFloat(value: Float) {
        if (isKey) super.encodeFloat(value)
        else {
            writePendingKeyPrefix()
            writer.writeFloat(value)
        }
    }

    override fun encodeDouble(value: Double) {
        if (isKey) super.encodeDouble(value)
        else {
            writePendingKeyPrefix()
            writer.writeDouble(value)
        }
    }

    override fun encodeString(value: String) {
        if (isKey) super.encodeString(value)
        else {
            writePendingKeyPrefix()
            writer.writeQuotedValue(value, valueQuotingContext)
        }
    }

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder =
        beginToonStructure(descriptor, writer, nestingDepth + 1, key, indentLevel)

    override fun beginMapCollection(
        key: String,
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder =
        beginToonCollection(
            descriptor,
            collectionSize,
            writer,
            nestingDepth + 1,
            key,
            indentLevel,
        )
}
