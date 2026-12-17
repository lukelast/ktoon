package com.lukelast.ktoon.encoding

/** Arrays have a field list only in tabular form (§9.3). */
internal fun ToonWriter.writeArrayHeader(key: String?, size: Int, columns: TableSchema? = null) =
    writeHeader(key, size, columns, keyed = false)

/** A keyed table always declares its fields, even at the document root (§9.5). */
internal fun ToonWriter.writeKeyedHeader(key: String?, size: Int, columns: TableSchema) =
    writeHeader(key, size, columns, keyed = true)

/** §6 places the keyed marker immediately after the count, before the optional delimiter. */
private fun ToonWriter.writeHeader(key: String?, size: Int, columns: TableSchema?, keyed: Boolean) {
    if (key != null) writeKeyToken(key)
    write('[')
    write(size)
    if (keyed) write(':')
    if (config.delimiter.char != ',') writeDelimiter()
    write(']')
    if (columns != null) writeFieldList(columns)
    write(':')
}

private fun ToonWriter.writeFieldList(columns: TableSchema) {
    write('{')
    columns.forEachIndexed { index, column ->
        if (index > 0) writeDelimiter()
        writeKeyToken(column.name)
        if (column.children != null) writeFieldList(column.children)
    }
    write('}')
}
