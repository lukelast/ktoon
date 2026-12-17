package com.lukelast.ktoon.encoding

/**
 * Writes captured [EncodedElement] trees, selecting the form each value MUST take under §9: inline,
 * tabular (with nested field groups), list, or keyed tabular.
 */
internal class ElementWriter(private val writer: ToonWriter) {
    private val config = writer.config

    /** The position a value occupies, which constrains the forms available to it (§9, §10). */
    enum class ArrayPosition {
        ROOT,
        FIELD,

        /** Keyless value directly after a list-item hyphen; tabular and keyed forms don't apply. */
        LIST_ITEM,
    }

    private fun quoteKey(value: String) =
        StringQuoting.quote(value, StringQuoting.QuotingContext.OBJECT_KEY, config.delimiter.char)

    // ----- objects -----

    /**
     * Writes a captured root object: keyed tabular when eligible (§9.5), plain fields otherwise.
     */
    fun writeRootObject(entries: List<Pair<String, EncodedElement>>) {
        val columns = detectKeyedSchema(entries)
        if (columns != null) {
            writer.writeKeyedTable(null, entries, columns, 0)
            return
        }
        entries.forEachIndexed { i, (name, element) ->
            if (i > 0) writer.writeNewline()
            writer.writeIndent(0)
            writeField(name, element, 0)
        }
    }

    /**
     * Writes a captured object in field position, starting at the key: a keyed table, a bare `key:`
     * for an empty object (§8), or `key:` with nested fields at depth +1.
     */
    fun writeObjectField(
        name: String,
        entries: List<Pair<String, EncodedElement>>,
        indentLevel: Int,
    ) {
        val columns = detectKeyedSchema(entries)
        when {
            columns != null -> writer.writeKeyedTable(name, entries, columns, indentLevel)
            entries.isEmpty() -> writer.writeKey(quoteKey(name))
            else -> {
                writer.writeKey(quoteKey(name))
                writeNestedFields(entries, indentLevel, firstInline = false)
            }
        }
    }

    private fun writeField(name: String, element: EncodedElement, indentLevel: Int) {
        when (element) {
            is EncodedElement.Primitive -> writer.writeKeyValue(quoteKey(name), element.value)
            is EncodedElement.NestedArray ->
                writeArray(name, element.elements, indentLevel, ArrayPosition.FIELD)
            is EncodedElement.Structure -> writeObjectField(name, element.entries, indentLevel)
        }
    }

    /**
     * Writes an object's fields at depth [indentLevel] + 1. When [firstInline] is true the first
     * field continues the current line (list-item objects, §10).
     */
    private fun writeNestedFields(
        entries: List<Pair<String, EncodedElement>>,
        indentLevel: Int,
        firstInline: Boolean,
    ) {
        entries.forEachIndexed { i, (name, value) ->
            if (i > 0 || !firstInline) {
                writer.writeNewline()
                writer.writeIndent(indentLevel + 1)
            }
            writeField(name, value, indentLevel + 1)
        }
    }

    // ----- arrays -----

    fun writeArray(
        key: String?,
        elements: List<EncodedElement>,
        indentLevel: Int,
        position: ArrayPosition,
    ) {
        if (elements.isEmpty()) {
            writeEmptyArray(key, position)
            return
        }
        if (elements.all { it is EncodedElement.Primitive }) {
            writeInline(key, elements)
            return
        }
        // §9.4: tabular form is unavailable directly after a list-item hyphen
        val columns =
            if (position == ArrayPosition.LIST_ITEM) null else detectTabularSchema(elements)
        if (columns != null) {
            writer.writeTabularArray(key, elements, columns, indentLevel)
        } else {
            writeListArray(key, elements, indentLevel)
        }
    }

    private fun writeEmptyArray(key: String?, position: ArrayPosition) {
        when (position) {
            // §9.1: canonical empty-array forms
            ArrayPosition.FIELD -> {
                writer.writeKey(quoteKey(checkNotNull(key) { "FIELD arrays are always keyed" }))
                writer.writeSpace()
                writer.write("[]")
            }
            ArrayPosition.ROOT -> writer.write("[]")
            // §9.2/§9.4: encoders still emit the legacy form in list-item position
            ArrayPosition.LIST_ITEM -> writeArrayHeader(null, 0)
        }
    }

    private fun writeInline(key: String?, elements: List<EncodedElement>) {
        writeArrayHeader(key, elements.size)
        writer.writeSpace()
        elements.forEachIndexed { i, e ->
            writer.write((e as EncodedElement.Primitive).value)
            if (i < elements.lastIndex) writer.writeDelimiter()
        }
    }

    private fun writeListArray(key: String?, elements: List<EncodedElement>, indentLevel: Int) {
        writeArrayHeader(key, elements.size)
        elements.forEach { writeListItem(it, indentLevel + 1) }
    }

    private fun writeListItem(element: EncodedElement, indentLevel: Int) {
        writer.writeNewline()
        writer.writeIndent(indentLevel)
        writer.writeDash()
        when (element) {
            is EncodedElement.Primitive -> {
                writer.writeSpace()
                writer.write(element.value)
            }
            is EncodedElement.Structure -> {
                // §10: an empty-object list item is the bare marker "-"
                if (element.entries.isNotEmpty()) {
                    writer.writeSpace()
                    writeNestedFields(element.entries, indentLevel, firstInline = true)
                }
            }
            is EncodedElement.NestedArray -> {
                writer.writeSpace()
                writeArray(null, element.elements, indentLevel, ArrayPosition.LIST_ITEM)
            }
        }
    }

    private fun writeArrayHeader(key: String?, size: Int) {
        val delim = config.delimiter.char
        if (key != null) {
            writer.writeArrayHeader(quoteKey(key), size, delim)
        } else {
            writer.write('[')
            writer.write(size)
            if (delim != ',') writer.write(delim)
            writer.write("]:")
        }
    }
}
