package com.lukelast.ktoon.encoding

/** §9.1: a list item still uses the zero-length header, including its delimiter marker. */
internal fun ToonWriter.writeEmptyArray(key: String?, listItem: Boolean = false) {
    when {
        listItem -> writeArrayHeader(null, 0)
        key != null -> writeKeyValue(key, "[]")
        else -> write("[]")
    }
}

/**
 * §9: select the layout before writing anything. Inline so both representations keep typed loops.
 * Iterate instead of indexing: a caller's `JsonArray` may wrap a list with linear-time access.
 */
@Suppress("LongParameterList")
internal inline fun <reified P : Any> ToonWriter.writeArray(
    key: String?,
    elements: List<*>,
    listItem: Boolean,
    writePrimitive: (P) -> Unit,
    tryWriteTable: () -> Boolean,
    writeListItems: () -> Unit,
) {
    if (elements.isEmpty()) {
        writeEmptyArray(key, listItem)
    } else if (elements.all { it is P }) {
        writeArrayHeader(key, elements.size)
        writeSpace()
        elements.forEachIndexed { i, element ->
            if (i > 0) writeDelimiter()
            writePrimitive(element as P)
        }
    } else if (listItem || !tryWriteTable()) {
        // §9.4 excludes tabular form directly after a list-item hyphen.
        writeArrayHeader(key, elements.size)
        writeListItems()
    }
}
