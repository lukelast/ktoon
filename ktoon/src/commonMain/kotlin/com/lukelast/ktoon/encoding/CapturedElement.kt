package com.lukelast.ktoon.encoding

/**
 * A container value held until [CapturedElementWriter] can choose its TOON layout (§9).
 *
 * Encoded primitive tokens are stored directly as [String] inside [Object.values] and
 * [Array.elements] rather than wrapped in a boxing object, so only containers allocate.
 */
internal sealed interface CapturedElement {
    /**
     * Object fields or map entries in output order, with raw names.
     *
     * [names] and [values] are parallel lists of equal size; each item in [values] is either an
     * encoded primitive [String] token or a nested [CapturedElement].
     */
    class Object(
        val names: List<String>,
        val values: List<Any>,
        val uniqueNames: Boolean = false,
    ) : CapturedElement {
        init {
            require(names.size == values.size) { "Each captured field must have a value" }
        }

        val size: Int
            get() = names.size

        fun isEmpty(): Boolean = names.isEmpty()

        fun isNotEmpty(): Boolean = names.isNotEmpty()
    }

    /**
     * Each item in [elements] is either an encoded primitive [String] token or a nested container.
     */
    class Array(val elements: List<Any>) : CapturedElement
}

/** Keep field names paired with their values without allocating an entry per field. */
internal fun captureFields(
    names: List<String>,
    values: List<Any>,
    sort: Boolean,
    uniqueNames: Boolean = false,
): CapturedElement.Object {
    if (!sort || names.size <= 1) return CapturedElement.Object(names, values, uniqueNames)
    val n = names.size
    val order = Array(n) { it }
    order.sortWith { a, b -> names[a].compareTo(names[b]) }
    val sortedNames = ArrayList<String>(n)
    val sortedValues = ArrayList<Any>(n)
    for (i in 0 until n) {
        val idx = order[i]
        sortedNames.add(names[idx])
        sortedValues.add(values[idx])
    }
    return CapturedElement.Object(sortedNames, sortedValues, uniqueNames)
}

internal fun List<String>.copyPrefix(count: Int): ArrayList<String> =
    ArrayList<String>(count).also { result ->
        for (i in 0 until count) result.add(this[i])
    }
