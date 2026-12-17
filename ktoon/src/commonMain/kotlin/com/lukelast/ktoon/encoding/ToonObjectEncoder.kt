package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** Streams object fields in serialization order. */
internal class ToonObjectEncoder(
    private val writer: ToonWriter,
    serializersModule: SerializersModule,
    private val indentLevel: Int,
    private val depth: Int,
    private val isRoot: Boolean,
) :
    PrimitiveEncoder(
        writer.config,
        serializersModule,
        QuotingContext.OBJECT_VALUE,
    ) {

    init {
        config.checkEncoderNesting(depth)
    }

    private var currentKey: String? = null

    /**
     * Whether a field has been written yet. A separating newline goes before every field but the
     * first *written* one — the descriptor index is not the same thing, because a field can be
     * skipped (a default, or `@EncodeDefault(NEVER)`) and would then leave the document starting
     * with a blank line.
     */
    private var wroteAnyField = false

    @OptIn(ExperimentalSerializationApi::class)
    override fun shouldEncodeElementDefault(descriptor: SerialDescriptor, index: Int) =
        config.encodeDefaults

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        if (!isRoot || wroteAnyField) writer.writeNewline()
        wroteAnyField = true
        currentKey = descriptor.getElementName(index)
        writer.writeIndent(indentLevel)
        return true
    }

    override fun writePrimitive(value: String) {
        val key = currentKey ?: return
        writer.writeKeyValue(
            StringQuoting.quote(key, QuotingContext.OBJECT_KEY, config.delimiter.char),
            value,
        )
    }

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        val key = currentKey ?: error("Current key is null for structure start")
        return beginToonStructure(descriptor, writer, depth + 1, key, indentLevel)
    }
}
