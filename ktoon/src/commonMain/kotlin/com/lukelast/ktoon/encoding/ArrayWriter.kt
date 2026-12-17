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
 */
@Suppress("LongParameterList")
internal inline fun <reified P : Any> ToonWriter.writeArray(
    key: String?,
    elements: List<*>,
    listItem: Boolean,
    writePrimitive: (P) -> Unit,
    tryWriteTable: () -> Boolean,
    writeListItem: (Int) -> Unit,
) {
    if (elements.isEmpty()) {
        writeEmptyArray(key, listItem)
    } else if (elements.indices.all { elements[it] is P }) {
        writeArrayHeader(key, elements.size)
        writeSpace()
        for (i in elements.indices) {
            if (i > 0) writeDelimiter()
            writePrimitive(elements[i] as P)
        }
    } else if (listItem || !tryWriteTable()) {
        // §9.4 excludes tabular form directly after a list-item hyphen.
        writeArrayHeader(key, elements.size)
        for (i in elements.indices) writeListItem(i)
    }
}
