package com.lukelast.ktoon.encoding

/**
 * Writes a §9.3 tabular array. The optional field key is raw; §7.3 quoting is applied as needed.
 */
internal fun ToonWriter.writeTabularArray(
    key: String?,
    elements: List<Any>,
    plan: TablePlan,
    indentLevel: Int,
) {
    writeArrayHeader(key, elements.size, plan.columns)
    val scratch = if (plan.allAligned) null else arrayOfNulls<Any>(plan.columns.size)
    for (i in elements.indices) {
        writeNewlineAndIndent(indentLevel + 1)
        writeRowCells(elements[i] as CapturedElement.Object, plan, scratch)
    }
}

/**
 * Writes a §9.5 keyed table. Both the optional field key and entry keys are raw; §7.3 quoting is
 * applied as needed.
 */
internal fun ToonWriter.writeKeyedTable(
    key: String?,
    obj: CapturedElement.Object,
    plan: TablePlan,
    indentLevel: Int,
) {
    writeKeyedHeader(key, obj.size, plan.columns)
    val scratch = if (plan.allAligned) null else arrayOfNulls<Any>(plan.columns.size)
    val names = obj.names
    val values = obj.values
    for (i in names.indices) {
        writeNewlineAndIndent(indentLevel + 1)
        writeKeyColonSpace(names[i])
        writeRowCells(values[i] as CapturedElement.Object, plan, scratch)
    }
}

/** Every column contributes at least one cell, including nested groups (§9.3). */
private fun ToonWriter.writeRowCells(
    row: CapturedElement.Object,
    plan: TablePlan,
    scratch: Array<Any?>?,
) {
    val columns = plan.columns
    val rowValues = row.values
    if (plan.allAligned || isRowAligned(row.names, columns)) {
        for (index in columns.indices) {
            if (index > 0) writeDelimiter()
            writeCell(rowValues[index], plan.childPlans?.get(index))
        }
        return
    }
    val rowNames = row.names
    val indexMap = checkNotNull(plan.nameToIndex)
    val ordered = scratch ?: arrayOfNulls(columns.size)
    for (i in rowNames.indices) {
        ordered[indexMap.getValue(rowNames[i])] = rowValues[i]
    }
    for (index in columns.indices) {
        if (index > 0) writeDelimiter()
        writeCell(checkNotNull(ordered[index]), plan.childPlans?.get(index))
    }
}

private fun isRowAligned(names: List<String>, columns: TableSchema): Boolean {
    for (index in columns.indices) {
        if (names[index] != columns[index].name) return false
    }
    return true
}

private fun ToonWriter.writeCell(value: Any, childPlan: TablePlan?) {
    if (childPlan == null) {
        write(value as String)
    } else {
        writeRowCells(value as CapturedElement.Object, childPlan, scratch = null)
    }
}
