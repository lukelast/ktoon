package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.KtoonEncodingException
import com.lukelast.ktoon.util.isFieldBasedObjectKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.CompositeEncoder

/**
 * Starts a collection at the document root (no [key]) or at a field in an object or map. For
 * built-in serializers, streams empty arrays, primitive inline arrays, static-schema tabular
 * arrays, and static-schema keyed tables directly into [writer]; falls back to [beginToonStructure]
 * otherwise.
 */
@Suppress("LongParameterList")
internal fun PrimitiveEncoder.beginToonCollection(
    descriptor: SerialDescriptor,
    collectionSize: Int,
    writer: ToonWriter,
    nestingDepth: Int,
    key: String? = null,
    indentLevel: Int = 0,
): CompositeEncoder {
    // A custom serializer can declare a size that differs from what it writes, so count instead.
    if (collectionSerializer == null) {
        return beginToonStructure(descriptor, writer, nestingDepth, key, indentLevel)
    }
    return when (descriptor.kind) {
        StructureKind.LIST ->
            beginToonListCollection(
                descriptor,
                collectionSize,
                writer,
                nestingDepth,
                key,
                indentLevel,
            )
        StructureKind.MAP ->
            beginToonMapCollection(
                descriptor,
                collectionSize,
                writer,
                nestingDepth,
                key,
                indentLevel,
            )
        else -> beginToonStructure(descriptor, writer, nestingDepth, key, indentLevel)
    }
}

@Suppress("ReturnCount", "LongParameterList")
private fun PrimitiveEncoder.beginToonListCollection(
    descriptor: SerialDescriptor,
    collectionSize: Int,
    writer: ToonWriter,
    nestingDepth: Int,
    key: String?,
    indentLevel: Int,
): CompositeEncoder {
    val config = writer.config
    if (collectionSize == 0) {
        config.checkEncoderNesting(nestingDepth)
        writer.writeEmptyArray(key)
        return this
    }
    if (collectionSize > 0 && descriptor.elementsCount == 1) {
        val elemDesc = descriptor.getElementDescriptor(0)
        if (elemDesc.isGuaranteedPrimitive()) {
            config.checkEncoderNesting(nestingDepth)
            writer.writeArrayHeader(key, collectionSize)
            return StreamingInlineArrayEncoder(writer, serializersModule)
        }
        val staticSchema = extractStaticTableSchema(elemDesc, config, nestingDepth + 1)
        if (staticSchema != null) {
            config.checkEncoderNesting(nestingDepth)
            return StreamingTabularArrayEncoder(
                writer,
                serializersModule,
                key,
                collectionSize,
                staticSchema,
                indentLevel,
                nestingDepth,
            )
        }
        if (elemDesc.isGuaranteedListForm(config)) {
            config.checkEncoderNesting(nestingDepth)
            writer.writeArrayHeader(key, collectionSize)
            return StreamingListArrayEncoder(
                writer,
                serializersModule,
                indentLevel + 1,
                nestingDepth,
            )
        }
    }
    return captureToonArray(writer, nestingDepth, key, indentLevel, collectionSize)
}

internal fun CompositeEncoder.captureToonArray(
    writer: ToonWriter,
    nestingDepth: Int,
    key: String?,
    indentLevel: Int,
    collectionSize: Int = -1,
): CompositeEncoder =
    CapturingEncoder.forArray(writer.config, serializersModule, nestingDepth, collectionSize) {
        elements ->
        CapturedElementWriter(writer).writeArray(key, elements, indentLevel)
    }

@Suppress("ReturnCount", "LongParameterList")
private fun PrimitiveEncoder.beginToonMapCollection(
    descriptor: SerialDescriptor,
    collectionSize: Int,
    writer: ToonWriter,
    nestingDepth: Int,
    key: String?,
    indentLevel: Int,
): CompositeEncoder {
    val config = writer.config
    val isRoot = key == null
    val trackCollisions = !hasDistinctStringKeys()
    if (collectionSize >= MIN_KEYED_ENTRIES && descriptor.elementsCount >= 2) {
        val valueDesc = descriptor.getElementDescriptor(1)
        val staticSchema = extractStaticTableSchema(valueDesc, config, nestingDepth + 1)
        if (staticSchema != null && canStreamMapRows(staticSchema)) {
            config.checkEncoderNesting(nestingDepth)
            writer.writeKeyedHeader(key, collectionSize, staticSchema)
            return StreamingKeyedTableEncoder(
                writer,
                serializersModule,
                indentLevel + 1,
                trackCollisions,
            )
        }
        if (valueDesc.couldEncodeAsObject()) {
            return CapturingEncoder.forMap(
                config,
                serializersModule,
                trackCollisions,
                nestingDepth,
                collectionSize,
            ) { obj ->
                CapturedElementWriter(writer).writeObject(key, obj, indentLevel)
            }
        }
    }
    if (key != null) writer.writeKeyWithColon(key)
    val fieldIndent = if (isRoot) 0 else indentLevel + 1
    return ToonMapEncoder(
        writer,
        serializersModule,
        fieldIndent,
        nestingDepth,
        isRoot,
        trackCollisions,
    )
}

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
            captureToonArray(writer, nestingDepth, key, indentLevel)
        !isMap && !descriptor.isFieldBasedObjectKind() -> rejectStructureKind(descriptor)
        descriptor.shouldSortFields(config) || descriptor.couldFormKeyedTable() ->
            CapturingEncoder.forObject(config, serializersModule, descriptor, nestingDepth) { obj ->
                CapturedElementWriter(writer).writeObject(key, obj, indentLevel)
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

/** Reusing the parent encoder instead would let the child's `endStructure` finish the parent. */
internal fun rejectStructureKind(descriptor: SerialDescriptor): Nothing =
    throw KtoonEncodingException(
        "Cannot write '${descriptor.serialName}' as a structure: " +
            "its descriptor has kind ${descriptor.kind}",
    )

/** Only declared fields are sortable. Map entries and polymorphic wrappers keep their order. */
internal fun SerialDescriptor.shouldSortFields(config: KtoonConfiguration): Boolean =
    config.sortFields &&
        (kind == StructureKind.CLASS || kind == StructureKind.OBJECT) &&
        elementsCount > 1

/**
 * True when an array of [this] descriptor is statically guaranteed to require §9.4 list form (never
 * inline primitive and never §9.3 tabular) and can stream items directly without capture.
 */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("ReturnCount")
private fun SerialDescriptor.isGuaranteedListForm(config: KtoonConfiguration): Boolean {
    if (config.sortFields) return false
    if (kind != StructureKind.CLASS || isNullable || isInline) return false
    for (c in 0 until elementsCount) {
        if (!isElementOptional(c)) {
            val fieldDesc = getElementDescriptor(c)
            if (fieldDesc.kind == StructureKind.LIST && !fieldDesc.isNullable) {
                return true
            }
        }
    }
    return false
}

/**
 * Only rule out objects that cannot form a keyed table. Any non-optional field that can never
 * encode as an object immediately disqualifies keyed-table form (§9.5), allowing the parent object
 * to stream its fields directly without capturing its entire subtree.
 */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("ReturnCount")
private fun SerialDescriptor.couldFormKeyedTable(): Boolean =
    when (kind) {
        // A map descriptor lists the key and value types regardless of the entry count.
        StructureKind.MAP -> elementsCount >= 2 && getElementDescriptor(1).couldEncodeAsObject()
        StructureKind.CLASS,
        StructureKind.OBJECT -> {
            var objectCandidates = 0
            for (i in 0 until elementsCount) {
                if (getElementDescriptor(i).couldEncodeAsObject()) {
                    objectCandidates++
                } else if (!isElementOptional(i)) {
                    return false
                }
            }
            objectCandidates >= MIN_KEYED_ENTRIES
        }
        else -> false
    }

private fun SerialDescriptor.couldEncodeAsObject(): Boolean =
    isFieldBasedObjectKind() || kind == StructureKind.MAP || kind == SerialKind.CONTEXTUAL
