package com.lukelast.ktoon.encoding

/** Writes a §9.3 tabular array. The optional field key is unquoted. */
internal fun ToonWriter.writeTabularArray(
    key: String?,
    elements: List<EncodedElement>,
    columns: TableSchema,
    indentLevel: Int,
) {
    writeTableHeader(key, elements.size, columns, keyed = false)
    elements.forEach { element ->
        writeNewline()
        writeIndent(indentLevel + 1)
        writeRowCells((element as EncodedElement.Structure).entries, columns)
    }
}

/** Writes a §9.5 keyed table. Both the optional field key and entry keys are unquoted. */
internal fun ToonWriter.writeKeyedTable(
    key: String?,
    entries: List<Pair<String, EncodedElement>>,
    columns: TableSchema,
    indentLevel: Int,
) {
    writeTableHeader(key, entries.size, columns, keyed = true)
    entries.forEach { (entryKey, value) ->
        writeNewline()
        writeIndent(indentLevel + 1)
        writeTableKey(entryKey)
        write(':')
        writeSpace()
        writeRowCells((value as EncodedElement.Structure).entries, columns)
    }
}

private fun ToonWriter.writeTableHeader(
    key: String?,
    size: Int,
    columns: TableSchema,
    keyed: Boolean,
) {
    if (key != null) writeTableKey(key)
    write('[')
    write(size)
    if (keyed) write(':')
    if (config.delimiter.char != ',') writeDelimiter()
    write("]{")
    writeTableColumns(columns)
    write("}:")
}

private fun ToonWriter.writeTableKey(key: String) {
    write(StringQuoting.quote(key, StringQuoting.QuotingContext.OBJECT_KEY, config.delimiter.char))
}

private fun ToonWriter.writeTableColumns(columns: TableSchema) {
    columns.forEachIndexed { index, column ->
        if (index > 0) writeDelimiter()
        writeTableKey(column.name)
        if (column.children != null) {
            write('{')
            writeTableColumns(column.children)
            write('}')
        }
    }
}

/** Every column contributes at least one cell, including nested groups (§9.3). */
private fun ToonWriter.writeRowCells(
    entries: List<Pair<String, EncodedElement>>,
    columns: TableSchema,
) {
    // Index once per object so reordered rows stay linear in the number of fields.
    val byName = entries.toMap()
    columns.forEachIndexed { index, column ->
        if (index > 0) writeDelimiter()
        val value = byName.getValue(column.name)
        if (column.children == null) {
            write((value as EncodedElement.Primitive).value)
        } else {
            writeRowCells((value as EncodedElement.Structure).entries, column.children)
        }
    }
}
