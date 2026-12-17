package com.lukelast.ktoon.encoding

/** Selects the §9 layout for each [CapturedElement] and writes it to the output. */
internal class CapturedElementWriter(private val writer: ToonWriter) {
    fun writeRoot(value: Any) {
        when (value) {
            is String -> writer.write(value)
            is CapturedElement.Object -> writeObject(null, value, 0)
            is CapturedElement.Array -> writeArray(null, value.elements, 0)
            else -> error("Unexpected captured value")
        }
    }

    /** Keyed form is available at the root or in a field, never directly after a hyphen. */
    fun writeObject(key: String?, obj: CapturedElement.Object, indentLevel: Int) {
        val plan = detectKeyedPlan(obj)
        if (plan != null) {
            writer.writeKeyedTable(key, obj, plan, indentLevel)
        } else {
            if (key != null) writer.writeKeyWithColon(key)
            writeFields(obj, if (key == null) 0 else indentLevel + 1, firstInline = key == null)
        }
    }

    private fun writeField(name: String, value: Any, indentLevel: Int) {
        when (value) {
            is String -> writer.writeKeyValue(name, value)
            is CapturedElement.Array -> writeArray(name, value.elements, indentLevel)
            is CapturedElement.Object -> writeObject(name, value, indentLevel)
        }
    }

    private fun writeFields(obj: CapturedElement.Object, indentLevel: Int, firstInline: Boolean) {
        val names = obj.names
        val values = obj.values
        for (i in names.indices) {
            if (i > 0 || !firstInline) writer.writeNewlineAndIndent(indentLevel)
            writeField(names[i], values[i], indentLevel)
        }
    }

    fun writeArray(key: String?, elements: List<Any>, indentLevel: Int, listItem: Boolean = false) {
        writer.writeArray<String>(
            key,
            elements,
            listItem,
            writePrimitive = { writer.write(it) },
            tryWriteTable = {
                val plan = detectTabularPlan(elements)
                if (plan != null) writer.writeTabularArray(key, elements, plan, indentLevel)
                plan != null
            },
            writeListItems = {
                for (i in elements.indices) writeListItem(elements[i], indentLevel + 1)
            },
        )
    }

    private fun writeListItem(element: Any, indentLevel: Int) {
        writer.writeNewlineAndIndent(indentLevel)
        writer.writeDash()
        when (element) {
            is String -> {
                writer.writeSpace()
                writer.write(element)
            }
            is CapturedElement.Object -> {
                // §10: an empty-object list item is the bare marker "-"
                if (element.isNotEmpty()) {
                    writer.writeSpace()
                    writeFields(element, indentLevel + 1, firstInline = true)
                }
            }
            is CapturedElement.Array -> {
                writer.writeSpace()
                writeArray(null, element.elements, indentLevel, listItem = true)
            }
        }
    }
}
