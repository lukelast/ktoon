package com.lukelast.ktoon.encoding

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.CompositeEncoder
import kotlinx.serialization.modules.SerializersModule

/** Root encoder for TOON format. */
internal class ToonRootEncoder(
    private val writer: ToonWriter,
    serializersModule: SerializersModule,
) : PrimitiveEncoder(writer.config, serializersModule, StringQuoting.QuotingContext.ROOT_VALUE) {
    override fun writePrimitive(value: String) = writer.write(value)

    override fun beginStructure(descriptor: SerialDescriptor): CompositeEncoder =
        beginToonStructure(descriptor, writer, nestingDepth = 1)
}
