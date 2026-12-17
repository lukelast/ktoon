package com.lukelast.ktoon.encoding

/** §9.3: return a validated table plan in first-row order, or null if ineligible. */
internal fun detectTabularPlan(elements: List<Any>): TablePlan? =
    elements.tableRowsOrNull<CapturedElement.Object>()?.let { detectColumnsPlan(it) }

/** §9.5: keyed table entries must share the same non-empty schema as tabular rows. */
internal fun detectKeyedPlan(obj: CapturedElement.Object): TablePlan? =
    if (obj.size < MIN_KEYED_ENTRIES) null else detectTabularPlan(obj.values)

@Suppress("ReturnCount", "CyclomaticComplexMethod", "LongMethod")
private fun detectColumnsPlan(objects: List<CapturedElement.Object>): TablePlan? {
    val first = objects[0]
    val firstNames = first.names
    val firstValues = first.values
    val colCount = firstNames.size
    if (colCount == 0) return null // empty objects are excluded (§9.3)

    // Reject uneven row lengths before doing any key hashing or type inspection.
    for (r in 1 until objects.size) {
        if (objects[r].size != colCount) return null
    }

    // Fail fast on disqualifying values in the first row (arrays or empty objects).
    var hasNestedColumns = false
    for (c in 0 until colCount) {
        val value = firstValues[c]
        when {
            value is String -> {}
            value is CapturedElement.Object && value.isNotEmpty() -> hasNestedColumns = true
            else -> return null
        }
    }

    // Verify first row has unique keys unless the source (e.g. a Map) already guarantees
    // uniqueness. Avoid HashMap allocation for small column counts unless a later row is reordered.
    var nameToIndex: Map<String, Int>? = null
    if (!first.uniqueNames) {
        if (colCount <= SMALL_COLUMN_COUNT) {
            if (hasDuplicateNames(firstNames)) return null
        } else {
            nameToIndex = buildNameIndex(firstNames) ?: return null
        }
    }

    var allAligned = true
    var seenRowStamp: IntArray? = null
    for (r in 1 until objects.size) {
        val row = objects[r]
        val rowNames = row.names
        val rowValues = row.values
        if (rowNames === firstNames) {
            for (c in 0 until colCount) {
                if (!matchesColumnKind(firstValues[c], rowValues[c])) return null
            }
            continue
        }
        var rowAligned = true
        for (c in 0 until colCount) {
            if (rowNames[c] != firstNames[c]) {
                rowAligned = false
                break
            }
            if (!matchesColumnKind(firstValues[c], rowValues[c])) return null
        }
        if (!rowAligned) {
            allAligned = false
            val indexMap =
                nameToIndex ?: (buildNameIndex(firstNames) ?: return null).also { nameToIndex = it }
            val stamp = seenRowStamp ?: IntArray(colCount).also { seenRowStamp = it }
            for (c in 0 until colCount) {
                val colIdx = indexMap[rowNames[c]] ?: return null
                if (stamp[colIdx] == r) return null
                stamp[colIdx] = r
                if (!matchesColumnKind(firstValues[colIdx], rowValues[c])) return null
            }
        }
    }

    // Bucket reordered child objects once to keep wide nested tables linear in the cell count.
    val nestedBuckets: Array<ArrayList<CapturedElement.Object>?>? =
        if (!hasNestedColumns || allAligned) {
            null
        } else {
            val buckets = arrayOfNulls<ArrayList<CapturedElement.Object>>(colCount)
            for (c in 0 until colCount) {
                if (firstValues[c] is CapturedElement.Object) {
                    buckets[c] = ArrayList(objects.size)
                }
            }
            val indexMap = checkNotNull(nameToIndex)
            for (r in objects.indices) {
                val row = objects[r]
                val rowNames = row.names
                val rowValues = row.values
                for (c in 0 until colCount) {
                    val colIdx =
                        if (rowNames[c] == firstNames[c]) c else indexMap.getValue(rowNames[c])
                    val bucket = buckets[colIdx]
                    if (bucket != null) {
                        bucket.add(rowValues[c] as CapturedElement.Object)
                    }
                }
            }
            buckets
        }

    return buildTablePlan(
        firstNames,
        allAligned,
        if (allAligned) null else nameToIndex,
        isGroup = { firstValues[it] is CapturedElement.Object },
    ) { column ->
        val children =
            nestedBuckets?.get(column)
                ?: List(objects.size) { objects[it].values[column] as CapturedElement.Object }
        detectColumnsPlan(children)
    }
}

private fun matchesColumnKind(firstVal: Any, candidate: Any): Boolean =
    if (firstVal is String) {
        candidate is String
    } else {
        candidate is CapturedElement.Object && candidate.isNotEmpty()
    }

private fun hasDuplicateNames(names: List<String>): Boolean {
    for (c in 1 until names.size) {
        val name = names[c]
        for (j in 0 until c) {
            if (names[j] == name) return true
        }
    }
    return false
}

private fun buildNameIndex(firstNames: List<String>): Map<String, Int>? {
    val map = HashMap<String, Int>(hashMapCapacity(firstNames.size))
    for (c in firstNames.indices) {
        if (map.put(firstNames[c], c) != null) return null
    }
    return map
}
