package com.lukelast.ktoon.encoding

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** Root encoder for TOON format. */
internal class ToonRootEncoder(
    writer: ToonWriter,
    serializersModule: SerializersModule,
) : DirectToonEncoder(writer, serializersModule) {
    override val valueQuotingContext
        get() = StringQuoting.QuotingContext.ROOT_VALUE

    override fun prepareDirectValue(): Boolean = true

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        beginToonStructure(descriptor, writer, nestingDepth = 1)

    override fun beginCollection(
        descriptor: SerialDescriptor,
        collectionSize: Int,
    ): CompositeEncoder = beginToonCollection(descriptor, collectionSize, writer, nestingDepth = 1)
}
