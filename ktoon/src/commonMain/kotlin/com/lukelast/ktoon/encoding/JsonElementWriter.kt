package com.lukelast.ktoon.encoding

import com.lukelast.ktoon.encoding.StringQuoting.QuotingContext
import com.lukelast.ktoon.util.isAsciiDigit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Encodes a [JsonElement] tree directly into [ToonWriter] without building throwaway
 * `SerialDescriptor`s or cloning the tree into [CapturedElement]s.
 */
@Suppress("TooManyFunctions")
internal class JsonElementWriter(private val writer: ToonWriter) {
    private val config = writer.config

    fun writeRoot(element: JsonElement) {
        when (element) {
            is JsonPrimitive -> writePrimitive(element, QuotingContext.ROOT_VALUE)
            is JsonObject -> writeObject(null, element, indentLevel = 0, depth = 1)
            is JsonArray -> writeArray(null, element, indentLevel = 0, depth = 1)
        }
    }

    private fun writeObject(key: String?, obj: JsonObject, indentLevel: Int, depth: Int) {
        config.checkEncoderNesting(depth)
        val plan = config.detectKeyedPlan(obj, entryDepth = depth + 1)
        if (plan != null) {
            writeKeyedTable(key, obj, plan, indentLevel)
        } else {
            if (key != null) writer.writeKeyWithColon(key)
            writeFields(
                obj,
                if (key == null) 0 else indentLevel + 1,
                firstInline = key == null,
                depth,
            )
        }
    }

    private fun writeField(key: String, value: JsonElement, indentLevel: Int, depth: Int) {
        when (value) {
            is JsonPrimitive -> {
                writer.writeKeyColonSpace(key)
                writePrimitive(value, QuotingContext.OBJECT_VALUE)
            }
            is JsonArray -> writeArray(key, value, indentLevel, depth + 1)
            is JsonObject -> writeObject(key, value, indentLevel, depth + 1)
        }
    }

    private fun writeFields(
        obj: JsonObject,
        indentLevel: Int,
        firstInline: Boolean,
        depth: Int,
    ) {
        var inline = firstInline
        obj.forEachField(config.sortFields) { key, value ->
            if (!inline) writer.writeNewlineAndIndent(indentLevel)
            inline = false
            writeField(key, value, indentLevel, depth)
        }
    }

    private fun writeArray(
        key: String?,
        array: JsonArray,
        indentLevel: Int,
        depth: Int,
        listItem: Boolean = false,
    ) {
        config.checkEncoderNesting(depth)
        writer.writeArray<JsonPrimitive>(
            key,
            array,
            listItem,
            writePrimitive = { writePrimitive(it, QuotingContext.CAPTURED_VALUE) },
            tryWriteTable = {
                val plan = config.detectTabularPlan(array, rowDepth = depth + 1)
                if (plan != null) writeTabularArray(key, array, plan, indentLevel)
                plan != null
            },
            writeListItems = {
                for (element in array) writeListItem(element, indentLevel + 1, depth)
            },
        )
    }

    private fun writeListItem(element: JsonElement, indentLevel: Int, parentDepth: Int) {
        writer.writeNewlineAndIndent(indentLevel)
        writer.writeDash()
        when (element) {
            is JsonPrimitive -> {
                writer.writeSpace()
                writePrimitive(element, QuotingContext.CAPTURED_VALUE)
            }
            is JsonObject -> {
                config.checkEncoderNesting(parentDepth + 1)
                if (element.isNotEmpty()) {
                    writer.writeSpace()
                    writeFields(
                        element,
                        indentLevel + 1,
                        firstInline = true,
                        depth = parentDepth + 1,
                    )
                }
            }
            is JsonArray -> {
                writer.writeSpace()
                writeArray(null, element, indentLevel, parentDepth + 1, listItem = true)
            }
        }
    }

    private fun writeTabularArray(
        key: String?,
        array: JsonArray,
        plan: TablePlan,
        indentLevel: Int,
    ) {
        writer.writeArrayHeader(key, array.size, plan.columns)
        val rowIndent = indentLevel + 1
        for (row in array) {
            writer.writeNewlineAndIndent(rowIndent)
            writeJsonRowCells(row as JsonObject, plan)
        }
    }

    private fun writeKeyedTable(
        key: String?,
        obj: JsonObject,
        plan: TablePlan,
        indentLevel: Int,
    ) {
        writer.writeKeyedHeader(key, obj.size, plan.columns)
        val rowIndent = indentLevel + 1
        obj.forEachField(config.sortFields) { entryKey, value ->
            writer.writeNewlineAndIndent(rowIndent)
            writer.writeKeyColonSpace(entryKey)
            writeJsonRowCells(value as JsonObject, plan)
        }
    }

    private fun writeJsonRowCells(row: JsonObject, plan: TablePlan) {
        val childPlans = plan.childPlans
        if (plan.allAligned) {
            var index = 0
            for ((_, value) in row) {
                if (index > 0) writer.writeDelimiter()
                val childPlan = childPlans?.get(index)
                if (childPlan == null) {
                    writePrimitive(value as JsonPrimitive, QuotingContext.CAPTURED_VALUE)
                } else {
                    writeJsonRowCells(value as JsonObject, childPlan)
                }
                index++
            }
            return
        }
        val columns = plan.columns
        for (index in columns.indices) {
            if (index > 0) writer.writeDelimiter()
            val value = row.getValue(columns[index].name)
            val childPlan = childPlans?.get(index)
            if (childPlan == null) {
                writePrimitive(value as JsonPrimitive, QuotingContext.CAPTURED_VALUE)
            } else {
                writeJsonRowCells(value as JsonObject, childPlan)
            }
        }
    }

    @Suppress("ReturnCount")
    private fun writePrimitive(value: JsonPrimitive, context: QuotingContext) {
        if (value is JsonNull) {
            writer.writeNull()
            return
        }
        val content = value.content
        if (value.isString) {
            writer.writeQuotedValue(content, context)
            return
        }
        if (content.isNotEmpty()) {
            val first = content[0]
            if (first.isAsciiDigit() || first == '-') {
                val normalized = DecimalLiteral.normalizeOrNull(content)
                if (normalized != null) {
                    writer.write(normalized)
                    return
                }
            } else if (first == 't' && content == "true") {
                writer.writeBoolean(true)
                return
            } else if (first == 'f' && content == "false") {
                writer.writeBoolean(false)
                return
            }
        }
        writeFallbackLiteral(value, content, context)
    }

    @Suppress("ReturnCount")
    private fun writeFallbackLiteral(
        value: JsonPrimitive,
        content: String,
        context: QuotingContext,
    ) {
        val boolean = value.booleanOrNull
        if (boolean != null) {
            writer.writeBoolean(boolean)
            return
        }
        val long = value.longOrNull
        if (long != null) {
            writer.writeLong(long)
            return
        }
        val double = value.doubleOrNull
        if (double != null) {
            writer.writeDouble(double)
            return
        }
        writer.writeQuotedValue(content, context)
    }
}
