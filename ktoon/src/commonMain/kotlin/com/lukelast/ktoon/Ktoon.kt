package com.lukelast.ktoon

import com.lukelast.ktoon.decoding.ToonLinePreprocessor
import com.lukelast.ktoon.decoding.ToonParser
import com.lukelast.ktoon.decoding.ToonRootDecoder
import com.lukelast.ktoon.encoding.CapturedElementWriter
import com.lukelast.ktoon.encoding.JsonElementWriter
import com.lukelast.ktoon.encoding.JsonStringParser
import com.lukelast.ktoon.encoding.ToonRootEncoder
import com.lukelast.ktoon.encoding.ToonWriter
import com.lukelast.ktoon.serializers.KtoonJsonElementSerializer
import com.lukelast.ktoon.serializers.checkJsonNestingDepth
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.StringFormat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

/**
 * Main entry point for TOON (Token-Oriented Object Notation) format serialization.
 *
 * TOON is a line-oriented, indentation-based text format that encodes the JSON data model with
 * explicit structure and minimal quoting. It's particularly efficient for arrays of uniform objects
 * and provides a compact, deterministic representation of structured data.
 *
 * Example usage:
 * ```kotlin
 * @Serializable
 * data class User(val id: Int, val name: String)
 *
 * val ktoon = Ktoon()
 * val user = User(1, "Alice")
 *
 * // Encoding
 * val encoded = ktoon.encodeToString(user)
 * // Output:
 * // id: 1
 * // name: Alice
 *
 * // Decoding
 * val decoded = ktoon.decodeFromString<User>(encoded)
 * ```
 *
 * @property serializersModule Module with contextual and polymorphic serializers
 * @property configuration Configuration for TOON format behavior
 */
class Ktoon(
    val configuration: KtoonConfiguration = KtoonConfiguration.Default,
    override val serializersModule: SerializersModule = EmptySerializersModule(),
) : StringFormat {

    /**
     * Encodes the given [value] to a TOON format string using the given [serializer].
     *
     * @param serializer The serialization strategy for type T
     * @param value The value to encode
     * @return The encoded TOON string
     * @throws KtoonEncodingException if encoding fails
     */
    override fun <T> encodeToString(serializer: SerializationStrategy<T>, value: T): String =
        encodeWithWriter { writer ->
            ToonRootEncoder(writer, serializersModule).encodeSerializableValue(serializer, value)
        }

    @Suppress("TooGenericExceptionCaught")
    private inline fun encodeWithWriter(write: (ToonWriter) -> Unit): String {
        val writer = ToonWriter(configuration)
        try {
            write(writer)
            return writer.toString()
        } catch (e: KtoonException) {
            throw e
        } catch (e: Exception) {
            throw KtoonEncodingException("Failed to encode value to TOON format", e)
        } finally {
            writer.release()
        }
    }

    /**
     * Decodes a TOON format string to a value of type T using the given [deserializer].
     *
     * @param deserializer The deserialization strategy for type T
     * @param string The TOON format string to decode
     * @return The decoded value
     * @throws KtoonDecodingException if decoding fails
     * @throws KtoonParsingException if parsing fails
     * @throws KtoonValidationException if validation fails
     */
    // Public entry point: KtoonException passes through, anything else is wrapped so callers only
    // ever see this library's exception type.
    @Suppress("TooGenericExceptionCaught")
    override fun <T> decodeFromString(deserializer: DeserializationStrategy<T>, string: String): T {
        try {
            // Prepare the input lines
            val preprocessor = ToonLinePreprocessor(string, configuration)
            val lines = preprocessor.prepareLines()

            // Parse lines into structured data
            val parser = ToonParser(lines, configuration)

            // Decode using kotlinx.serialization
            val decoder = ToonRootDecoder(parser, serializersModule, configuration)
            return decoder.decodeSerializableValue(deserializer)
        } catch (e: KtoonException) {
            throw e
        } catch (e: Exception) {
            throw KtoonDecodingException("Failed to decode TOON format string", e)
        }
    }

    /**
     * Convenience method to encode a value with reified type parameter.
     *
     * Example:
     * ```kotlin
     * val ktoon = Ktoon()
     * val user = User(1, "Alice")
     * val encoded = ktoon.encodeToString(user)
     * ```
     */
    inline fun <reified T> encodeToString(value: T): String =
        encodeToString(kotlinx.serialization.serializer(), value)

    fun encodeJsonToToon(jsonElement: JsonElement): String = encodeWithWriter {
        JsonElementWriter(it).writeRoot(jsonElement)
    }

    fun encodeJsonToToon(json: String): String {
        val parsed = JsonStringParser(json, configuration).parseRootOrNull()
        if (parsed != null) {
            return encodeWithWriter { CapturedElementWriter(it).writeRoot(parsed) }
        }
        // Fallback for malformed JSON so kotlinx.serialization.json produces its exact error.
        checkJsonNestingDepth(json, configuration.maxNestingDepth)
        val jsonElement = Json.parseToJsonElement(json)
        return encodeJsonToToon(jsonElement)
    }

    /**
     * Decodes a TOON document into a generic [JsonElement] tree without needing a schema.
     *
     * Numbers keep the literal the document used, so a value that needs more precision than a host
     * `Long` or `Double` carries is still exact in the returned tree.
     */
    fun decodeToonToJson(toon: String): JsonElement =
        decodeFromString(KtoonJsonElementSerializer, toon)

    /**
     * Convenience method to decode a value with reified type parameter.
     *
     * Example:
     * ```kotlin
     * val ktoon = Ktoon()
     * val user = ktoon.decodeFromString<User>(encoded)
     * ```
     */
    inline fun <reified T> decodeFromString(string: String): T =
        decodeFromString(kotlinx.serialization.serializer(), string)

    companion object {
        /** Default TOON instance with strict mode enabled. */
        val Default = Ktoon()

        /**
         * Creates a Ktoon instance with a custom configuration using a DSL-style builder.
         *
         * Example:
         * ```kotlin
         * val ktoon = Ktoon {
         *     strictMode = false
         *     indentSize = 4
         * }
         * ```
         */
        operator fun invoke(builder: KtoonConfigurationBuilder.() -> Unit): Ktoon {
            val config = KtoonConfigurationBuilder().apply(builder).build()
            return Ktoon(configuration = config)
        }

        /**
         * Creates a Ktoon instance with a custom configuration and serializers module.
         *
         * Example:
         * ```kotlin
         * val ktoon = Ktoon(serializersModule) {
         *     strictMode = true
         *     indentSize = 4
         * }
         * ```
         */
        operator fun invoke(
            serializersModule: SerializersModule,
            builder: KtoonConfigurationBuilder.() -> Unit,
        ): Ktoon {
            val config = KtoonConfigurationBuilder().apply(builder).build()
            return Ktoon(config, serializersModule)
        }
    }
}
