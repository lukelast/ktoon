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
    private val depth: Int,
    private val isRoot: Boolean,
) :
    MapPrimitiveEncoder(
        writer.config,
        serializersModule,
        QuotingContext.OBJECT_VALUE,
    ) {

    init {
        config.checkEncoderNesting(depth)
    }

    override fun beginEntry(index: Int) {
        if (!isRoot || index > 0) writer.writeNewline()
        writer.writeIndent(indentLevel)
    }

    override fun writeMapValue(key: String, value: String) {
        writer.writeKeyValue(
            StringQuoting.quote(key, QuotingContext.OBJECT_KEY, config.delimiter.char),
            value,
        )
    }

    override fun beginMapValue(key: String, descriptor: SerialDescriptor): CompositeEncoder =
        beginToonStructure(descriptor, writer, depth + 1, key, indentLevel)
}
