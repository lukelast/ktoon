package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** Streams object fields in serialization order. */
internal class ToonObjectEncoder(
    writer: ToonWriter,
    serializersModule: SerializersModule,
    private val indentLevel: Int,
    private val nestingDepth: Int,
    private val isRoot: Boolean,
    private val firstFieldInline: Boolean = false,
) : DirectToonEncoder(writer, serializersModule) {

    override val valueQuotingContext
        get() = QuotingContext.OBJECT_VALUE

    init {
        config.checkEncoderNesting(nestingDepth)
    }

    private var currentKey: String? = null

    /**
     * Whether a field has been written yet. A separating newline goes before every field but the
     * first *written* one — the descriptor index is not the same thing, because a field can be
     * skipped (a default, or `@EncodeDefault(NEVER)`) and would then leave the document starting
     * with a blank line.
     */
    private var wroteAnyField = false

    fun reset(): ToonObjectEncoder {
        currentKey = null
        wroteAnyField = false
        return this
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun shouldEncodeElementDefault(descriptor: SerialDescriptor, index: Int) =
        config.encodeDefaults

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        if (wroteAnyField || (!isRoot && !firstFieldInline)) {
            writer.writeNewlineAndIndent(indentLevel)
        } else if (!firstFieldInline) {
            writer.writeIndent(indentLevel)
        }
        wroteAnyField = true
        currentKey = descriptor.getElementName(index)
        return true
    }

    override fun prepareDirectValue(): Boolean {
        val key = currentKey ?: return false
        writer.writeKeyColonSpace(key)
        return true
    }

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder {
        val key = currentKey ?: error("Current key is null for structure start")
        return beginToonStructure(descriptor, writer, nestingDepth + 1, key, indentLevel)
    }

    override fun beginCollection(
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder {
        val key = currentKey ?: error("Current key is null for collection start")
        return beginToonCollection(
            descriptor,
            collectionSize,
            writer,
            nestingDepth + 1,
            key,
            indentLevel,
        )
    }
}
