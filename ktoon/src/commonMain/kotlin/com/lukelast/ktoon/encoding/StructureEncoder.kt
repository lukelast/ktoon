package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.util.isFieldBasedObjectKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeEncoder

/**
 * Starts a structure at the document root (no [key]) or at a field in an object or map. Capture
 * values when we need to choose a table layout or sort fields. Otherwise stream the fields
 * directly.
 */
internal fun CompositeEncoder.beginToonStructure(
    descriptor: SerialDescriptor,
    writer: ToonWriter,
    nestingDepth: Int,
    key: String? = null,
    indentLevel: Int = 0,
): CompositeEncoder {
    val config = writer.config
    val isRoot = key == null
    val isMap = descriptor.kind == StructureKind.MAP
    return when {
        descriptor.kind == StructureKind.LIST ->
            CapturingEncoder.forArray(config, serializersModule, descriptor, nestingDepth) {
                elements ->
                val position =
                    if (isRoot) CapturedElementWriter.ArrayPosition.ROOT
                    else CapturedElementWriter.ArrayPosition.FIELD
                CapturedElementWriter(writer).writeArray(key, elements, indentLevel, position)
            }
        !isMap && !descriptor.isFieldBasedObjectKind() -> this
        descriptor.shouldSortFields(config) || descriptor.couldFormKeyedTable() ->
            CapturingEncoder.forObject(config, serializersModule, descriptor, nestingDepth) {
                entries ->
                val output = CapturedElementWriter(writer)
                if (key == null) output.writeRootObject(entries)
                else output.writeObjectField(key, entries, indentLevel)
            }
        else -> {
            if (key != null) writer.writeKeyWithColon(key)
            val fieldIndent = if (isRoot) 0 else indentLevel + 1
            if (isMap) {
                ToonMapEncoder(writer, serializersModule, fieldIndent, nestingDepth, isRoot)
            } else {
                ToonObjectEncoder(writer, serializersModule, fieldIndent, nestingDepth, isRoot)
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
private fun SerialDescriptor.couldFormKeyedTable(): Boolean =
    when (kind) {
        // A map descriptor lists the key and value types regardless of the entry count.
        StructureKind.MAP -> elementsCount >= 2 && getElementDescriptor(1).couldEncodeAsObject()
        StructureKind.CLASS,
        StructureKind.OBJECT ->
            (0 until elementsCount).count { getElementDescriptor(it).couldEncodeAsObject() } >=
                MIN_KEYED_ENTRIES
        else -> false
    }

private fun SerialDescriptor.couldEncodeAsObject(): Boolean =
    isFieldBasedObjectKind() || kind == StructureKind.MAP || kind == SerialKind.CONTEXTUAL
