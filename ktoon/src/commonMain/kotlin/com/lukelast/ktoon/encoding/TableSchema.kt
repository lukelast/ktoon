package com.lukelast.ktoon.encoding

/** §9.5 requires at least two entries when encoding a keyed table. */
internal const val MIN_KEYED_ENTRIES = 2

/** Up to this many columns, pairwise duplicate checking avoids allocating a HashMap. */
internal const val SMALL_COLUMN_COUNT = 8

/** Capacity headroom numerator/denominator matching HashMap's default 0.75 load factor. */
private const val HASH_MAP_CAPACITY_NUM = 4
private const val HASH_MAP_CAPACITY_DENOM = 3

/** Columns in the first row's field order, including any nested groups. */
internal typealias TableSchema = List<TableColumn>

/** A primitive column has no children. A nested field group has at least one child. */
internal class TableColumn(
    val name: String,
    val children: TableSchema? = null,
)

/** Both representations already hold an indexed list. Validate it once without copying the rows. */
internal inline fun <reified T : Any> List<*>.tableRowsOrNull(): List<T>? {
    if (isEmpty() || indices.any { this[it] !is T }) return null
    @Suppress("UNCHECKED_CAST")
    return this as List<T>
}

/** Dynamic rows also need alignment information at each level of the schema. */
internal class TablePlan(
    val columns: TableSchema,
    val allAligned: Boolean,
    val childPlans: Array<TablePlan?>?,
    // Only captured rows need a name index. JSON objects already support lookup by name.
    val nameToIndex: Map<String, Int>?,
)

/** Build the same header and nested plans for either representation of a validated row set. */
internal inline fun buildTablePlan(
    names: List<String>,
    allAligned: Boolean,
    nameToIndex: Map<String, Int>? = null,
    isGroup: (Int) -> Boolean,
    planGroup: (Int) -> TablePlan?,
): TablePlan? {
    val columns = ArrayList<TableColumn>(names.size)
    var children: Array<TablePlan?>? = null
    for (i in names.indices) {
        if (isGroup(i)) {
            val child = planGroup(i) ?: return null
            if (children == null) children = arrayOfNulls(names.size)
            children[i] = child
            columns.add(TableColumn(names[i], child.columns))
        } else {
            columns.add(TableColumn(names[i]))
        }
    }
    return TablePlan(columns, allAligned, children, nameToIndex)
}

internal fun hashMapCapacity(expectedSize: Int): Int =
    (expectedSize * HASH_MAP_CAPACITY_NUM) / HASH_MAP_CAPACITY_DENOM + 1
