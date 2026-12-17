package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import com.lukelast.ktoon.util.isUnsignedDescriptor
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind

/** True when every value encoded for [this] descriptor is guaranteed to be a single TOON token. */
@OptIn(ExperimentalSerializationApi::class)
internal fun SerialDescriptor.isGuaranteedPrimitive(): Boolean =
    kind is PrimitiveKind || kind == SerialKind.ENUM || isUnsignedDescriptor(this)

/**
 * Returns a statically guaranteed §9.3 column schema for a non-nullable class descriptor whose
 * fields are always emitted in fixed order, or `null` when dynamic capture is required.
 */
@OptIn(ExperimentalSerializationApi::class)
@Suppress("ReturnCount", "CyclomaticComplexMethod")
internal fun extractStaticTableSchema(
    descriptor: SerialDescriptor,
    config: KtoonConfiguration,
    rowDepth: Int,
): TableSchema? {
    if (config.sortFields || rowDepth > config.maxNestingDepth) return null
    if (descriptor.kind != StructureKind.CLASS || descriptor.isNullable || descriptor.isInline) {
        return null
    }
    val colCount = descriptor.elementsCount
    if (colCount <= 0) return null

    if (colCount <= SMALL_COLUMN_COUNT) {
        for (c in 1 until colCount) {
            val name = descriptor.getElementName(c)
            for (j in 0 until c) {
                if (descriptor.getElementName(j) == name) return null
            }
        }
    } else {
        val seen = HashSet<String>(hashMapCapacity(colCount))
        for (c in 0 until colCount) {
            if (!seen.add(descriptor.getElementName(c))) return null
        }
    }

    val columns = ArrayList<TableColumn>(colCount)
    for (c in 0 until colCount) {
        // Optional fields may be omitted by config.encodeDefaults=false or @EncodeDefault(NEVER),
        // which the compiler plugin emits directly in write$Self without a descriptor annotation.
        if (descriptor.isElementOptional(c)) return null
        val fieldDesc = descriptor.getElementDescriptor(c)
        val name = descriptor.getElementName(c)
        when {
            fieldDesc.isGuaranteedPrimitive() -> columns.add(TableColumn(name))
            fieldDesc.kind == StructureKind.CLASS &&
                !fieldDesc.isNullable &&
                !fieldDesc.isInline -> {
                val children =
                    extractStaticTableSchema(fieldDesc, config, rowDepth + 1) ?: return null
                columns.add(TableColumn(name, children))
            }
            else -> return null
        }
    }
    return columns
}
