@file:OptIn(kotlinx.serialization.InternalSerializationApi::class)

package com.lukelast.ktoon.encoding

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.internal.AbstractCollectionSerializer
import kotlinx.serialization.internal.GeneratedSerializer
import kotlinx.serialization.internal.MapLikeSerializer

// Descriptors describe the wire shape, but custom serializers can reuse a built-in descriptor
// while changing key text or field order.
internal fun SerializationStrategy<*>.isBuiltInCollection(): Boolean =
    this is AbstractCollectionSerializer<*, *, *>

// The returned strategy is only used with values from the map it was supplied for.
@Suppress("UNCHECKED_CAST")
internal fun SerializationStrategy<*>?.stringMapValueSerializer(): SerializationStrategy<Any?>? =
    if (this is MapLikeSerializer<*, *, *, *> && keySerializer === String.serializer()) {
        valueSerializer as SerializationStrategy<Any?>
    } else null

internal fun PrimitiveEncoder.hasDistinctStringKeys(): Boolean =
    collectionSerializer.stringMapValueSerializer() != null

/** Only built-in collections always write the size they declare. Returns -1 for any other. */
internal fun PrimitiveEncoder.trustedSize(collectionSize: Int): Int =
    if (collectionSerializer != null) collectionSize else -1

internal fun PrimitiveEncoder.canStreamMapRows(columns: TableSchema): Boolean {
    val map = collectionSerializer as? MapLikeSerializer<*, *, *, *> ?: return false
    return columns.canStreamRows(map.valueSerializer)
}

/** Only generated serializers guarantee declaration order, including within nested groups. */
internal fun TableSchema.canStreamRows(serializer: SerializationStrategy<*>): Boolean {
    if (serializer !is GeneratedSerializer<*>) return false
    var children: Array<KSerializer<*>>? = null
    return indices.all { index ->
        val group = this[index].children ?: return@all true
        val fields = children ?: serializer.childSerializers().also { children = it }
        group.canStreamRows(fields[index])
    }
}
