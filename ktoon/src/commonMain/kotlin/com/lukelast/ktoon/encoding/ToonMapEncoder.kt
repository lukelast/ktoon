package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** Encoder for TOON maps (key-value pairs). */
internal class ToonMapEncoder(
    private val writer: ToonWriter,
    serializersModule: SerializersModule,
    private val indentLevel: Int,
    private val nestingDepth: Int,
    private val isRoot: Boolean,
) :
    AbstractMapEncoder(
        writer.config,
        serializersModule,
        QuotingContext.OBJECT_VALUE,
    ) {

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    override fun beginEntry(keyElementIndex: Int) {
        if (!isRoot || keyElementIndex > 0) writer.writeNewline()
        writer.writeIndent(indentLevel)
    }

    override fun writeMapValue(key: String, valueToken: String) =
        writer.writeKeyValue(key, valueToken)

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder =
        beginToonStructure(descriptor, writer, nestingDepth + 1, key, indentLevel)
}
