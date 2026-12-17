package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.KtoonConfiguration
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Use the same field order for headers, object fields and keyed entries. */
internal inline fun JsonObject.forEachField(sort: Boolean, action: (String, JsonElement) -> Unit) {
    if (sort && size > 1) {
        for (key in keys.sorted()) action(key, getValue(key))
    } else {
        for ((key, value) in this) action(key, value)
    }
}

internal fun KtoonConfiguration.detectTabularPlan(array: JsonArray, rowDepth: Int): TablePlan? =
    array.tableRowsOrNull<JsonObject>()?.let { detectColumnsPlan(it, rowDepth) }

@Suppress("ReturnCount")
internal fun KtoonConfiguration.detectKeyedPlan(obj: JsonObject, entryDepth: Int): TablePlan? {
    if (obj.size < MIN_KEYED_ENTRIES) return null
    val rows = ArrayList<JsonObject>(obj.size)
    for ((_, value) in obj) {
        val child = value as? JsonObject ?: return null
        rows.add(child)
    }
    return detectColumnsPlan(rows, entryDepth)
}

/** Rows may come straight from a caller's `JsonArray`, where only iteration is sure to be cheap. */
private inline fun <T> List<T>.forEachAfterFirst(action: (T) -> Unit) {
    val iterator = iterator()
    iterator.next()
    while (iterator.hasNext()) action(iterator.next())
}

@Suppress("ReturnCount", "CyclomaticComplexMethod", "LongMethod")
private fun KtoonConfiguration.detectColumnsPlan(rows: List<JsonObject>, depth: Int): TablePlan? {
    val first = rows[0]
    val colCount = first.size
    if (colCount == 0) return null

    rows.forEachAfterFirst { row -> if (row.size != colCount) return null }

    val colNames = ArrayList<String>(colCount)
    val isPrimitiveCol = BooleanArray(colCount)
    first.forEachField(sortFields) { name, value ->
        when {
            value is JsonPrimitive -> isPrimitiveCol[colNames.size] = true
            value !is JsonObject || value.isEmpty() -> return null
        }
        colNames.add(name)
    }

    checkEncoderNesting(depth)
    var allAligned = !sortFields || colCount == 1
    rows.forEachAfterFirst { row ->
        if (allAligned) {
            var c = 0
            for ((k, v) in row) {
                if (k != colNames[c]) {
                    allAligned = false
                    break
                }
                if (!matchesJsonColumnKind(isPrimitiveCol[c], v)) return null
                c++
            }
        }
        if (!allAligned) {
            for (c in 0 until colCount) {
                val v = row[colNames[c]] ?: return null
                if (!matchesJsonColumnKind(isPrimitiveCol[c], v)) return null
            }
        }
    }

    return buildTablePlan(colNames, allAligned, isGroup = { !isPrimitiveCol[it] }) { column ->
        val name = colNames[column]
        val children = rows.map { it.getValue(name) as JsonObject }
        detectColumnsPlan(children, depth + 1)
    }
}

private fun matchesJsonColumnKind(expectPrimitive: Boolean, candidate: JsonElement): Boolean =
    if (expectPrimitive) {
        candidate is JsonPrimitive
    } else {
        candidate is JsonObject && candidate.isNotEmpty()
    }
