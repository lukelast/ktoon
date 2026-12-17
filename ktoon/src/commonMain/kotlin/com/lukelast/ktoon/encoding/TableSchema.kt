package com.lukelast.ktoon.encoding

/** §9.5 requires at least two entries when encoding a keyed table. */
internal const val MIN_KEYED_ENTRIES = 2

/** Columns in the first row's field order, including any nested groups. */
internal typealias TableSchema = List<TableColumn>

/** A primitive column has no children. A nested field group has at least one child. */
internal class TableColumn(val name: String, val children: TableSchema? = null)

/** §9.3: return columns in first-row order, or null if the array requires another form. */
@Suppress("ReturnCount")
internal fun detectTabularSchema(elements: List<CapturedElement>): TableSchema? {
    if (elements.isEmpty()) return null
    val objects = elements.map { (it as? CapturedElement.Object)?.entries ?: return null }
    return detectColumns(objects)
}

/** §9.5: keyed table entries must share a non-empty schema. */
@Suppress("ReturnCount")
internal fun detectKeyedSchema(entries: List<Pair<String, CapturedElement>>): TableSchema? {
    if (entries.size < MIN_KEYED_ENTRIES) return null
    val objects = entries.map { (_, value) ->
        (value as? CapturedElement.Object)?.entries ?: return null
    }
    return detectColumns(objects)
}

@Suppress("ReturnCount")
private fun detectColumns(objects: List<List<Pair<String, CapturedElement>>>): TableSchema? {
    val first = objects.first()
    if (first.isEmpty()) return null // empty objects are excluded (§9.3)
    val names = first.map { it.first }
    val nameSet = names.toSet()
    if (names.size != nameSet.size) return null
    for (other in objects) {
        // §9.3: every object must carry the same *set* of keys. Comparing sets rather than
        // membership also rejects an object that repeats one name and so lacks another;
        // the column lookup below assumes each name is present exactly once.
        if (other.size != names.size) return null
        if (other.mapTo(mutableSetOf()) { it.first } != nameSet) return null
    }

    // Index each object once: looking a name up by scanning its entry list would make
    // detection quadratic in the field count.
    val indexed = objects.map { obj -> obj.toMap() }
    val columns = ArrayList<TableColumn>(names.size)
    for (name in names) {
        val values = indexed.map { obj -> obj.getValue(name) }
        when {
            values.all { it is CapturedElement.Primitive } -> columns.add(TableColumn(name))
            values.all { it is CapturedElement.Object && it.entries.isNotEmpty() } -> {
                val children =
                    detectColumns(values.map { (it as CapturedElement.Object).entries })
                        ?: return null
                columns.add(TableColumn(name, children))
            }
            else -> return null
        }
    }
    return columns
}
