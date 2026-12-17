package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.util.isObjectKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeEncoder

/** §9.5: a keyed tabular object has at least two entries. */
private const val MIN_KEYED_ENTRIES = 2

/**
 * Starts a structure at the document root (no [key]) or at a field in an object or map. Capture
 * values when we need to choose a table layout or sort fields. Otherwise stream the fields
 * directly.
 */
internal fun CompositeEncoder.beginToonStructure(
    descriptor: SerialDescriptor,
    writer: ToonWriter,
    depth: Int,
    key: String? = null,
    indentLevel: Int = 0,
): CompositeEncoder {
    val config = writer.config
    val isRoot = key == null
    val isMap = descriptor.kind == StructureKind.MAP
    return when {
        descriptor.kind == StructureKind.LIST ->
            ElementCapturer.forArray(config, serializersModule, descriptor, depth) { elements ->
                val position =
                    if (isRoot) ElementWriter.ArrayPosition.ROOT
                    else ElementWriter.ArrayPosition.FIELD
                ElementWriter(writer).writeArray(key, elements, indentLevel, position)
            }
        !isMap && !descriptor.isObjectKind() -> this
        descriptor.shouldSortFields(config) || descriptor.couldBeKeyed() ->
            ElementCapturer.forObject(config, serializersModule, descriptor, depth) { entries ->
                val output = ElementWriter(writer)
                if (key == null) output.writeRootObject(entries)
                else output.writeObjectField(key, entries, indentLevel)
            }
        else -> {
            if (key != null) {
                val quotedKey =
                    StringQuoting.quote(
                        key,
                        StringQuoting.QuotingContext.OBJECT_KEY,
                        config.delimiter.char,
                    )
                writer.writeKey(quotedKey)
            }
            val fieldIndent = if (isRoot) 0 else indentLevel + 1
            if (isMap) {
                ToonMapEncoder(writer, serializersModule, fieldIndent, depth, isRoot)
            } else {
                ToonObjectEncoder(writer, serializersModule, fieldIndent, depth, isRoot)
            }
        }
    }
}

/** Only declared fields are sortable. Map entries and polymorphic wrappers keep their order. */
internal fun SerialDescriptor.shouldSortFields(config: KtoonConfiguration): Boolean =
    config.sortFields &&
        (kind == StructureKind.CLASS || kind == StructureKind.OBJECT) &&
        elementsCount > 1

/**
 * Only rule out objects that cannot form a keyed table. A non-object field might be omitted during
 * serialization, so the captured entries make the final decision (§9.5).
 */
private fun SerialDescriptor.couldBeKeyed(): Boolean =
    when (kind) {
        StructureKind.MAP -> elementsCount >= 2 && getElementDescriptor(1).isObjectLike()
        StructureKind.CLASS,
        StructureKind.OBJECT ->
            (0 until elementsCount).count { getElementDescriptor(it).isObjectLike() } >=
                MIN_KEYED_ENTRIES
        else -> false
    }

private fun SerialDescriptor.isObjectLike(): Boolean =
    isObjectKind() || kind == StructureKind.MAP || kind == SerialKind.CONTEXTUAL
