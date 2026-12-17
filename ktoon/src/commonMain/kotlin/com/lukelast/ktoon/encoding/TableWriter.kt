package com.lukelast.ktoon.encoding

/**
 * Writes a §9.3 tabular array. The optional field key is raw; §7.3 quoting is applied as needed.
 */
internal fun ToonWriter.writeTabularArray(
    key: String?,
    elements: List<CapturedElement>,
    columns: TableSchema,
    indentLevel: Int,
) {
    writeArrayHeader(key, elements.size, columns)
    elements.forEach { element ->
        writeNewline()
        writeIndent(indentLevel + 1)
        writeRowCells((element as CapturedElement.Object).entries, columns)
    }
}

/**
 * Writes a §9.5 keyed table. Both the optional field key and entry keys are raw; §7.3 quoting is
 * applied as needed.
 */
internal fun ToonWriter.writeKeyedTable(
    key: String?,
    entries: List<Pair<String, CapturedElement>>,
    columns: TableSchema,
    indentLevel: Int,
) {
    writeKeyedHeader(key, entries.size, columns)
    entries.forEach { (entryKey, value) ->
        writeNewline()
        writeIndent(indentLevel + 1)
        writeKeyWithColon(entryKey)
        writeSpace()
        writeRowCells((value as CapturedElement.Object).entries, columns)
    }
}

/** Every column contributes at least one cell, including nested groups (§9.3). */
private fun ToonWriter.writeRowCells(
    entries: List<Pair<String, CapturedElement>>,
    columns: TableSchema,
) {
    // Index once per object so reordered rows stay linear in the number of fields.
    val byName = entries.toMap()
    columns.forEachIndexed { index, column ->
        if (index > 0) writeDelimiter()
        val value = byName.getValue(column.name)
        if (column.children == null) {
            write((value as CapturedElement.Primitive).token)
        } else {
            writeRowCells((value as CapturedElement.Object).entries, column.children)
        }
    }
}
