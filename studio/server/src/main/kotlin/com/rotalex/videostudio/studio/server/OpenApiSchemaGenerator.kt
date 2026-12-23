package com.rotalex.videostudio.studio.server

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * Builds JSON schemas from kotlinx serialization descriptors
 * of the real DTOs, registering named types once into
 * [components] so recursive types terminate on their `$ref`.
 */
@OptIn(ExperimentalSerializationApi::class)
internal class OpenApiSchemaGenerator {
    val components = linkedMapOf<String, JsonObject>()
    private val componentBySerialName = mutableMapOf<String, String>()

    fun schemaFor(serializer: KSerializer<*>): JsonElement =
        withNullable(schemaForDescriptor(serializer.descriptor), serializer.descriptor.isNullable)

    private fun schemaForDescriptor(descriptor: SerialDescriptor): JsonElement =
        when (val kind = descriptor.kind) {
            is PrimitiveKind -> primitiveSchema(kind)
            SerialKind.ENUM ->
                buildJsonObject {
                    put("type", JsonPrimitive("string"))
                    put(
                        "enum",
                        JsonArray(
                            (0 until descriptor.elementsCount).map { JsonPrimitive(descriptor.getElementName(it)) },
                        ),
                    )
                }
            StructureKind.LIST ->
                buildJsonObject {
                    put("type", JsonPrimitive("array"))
                    val element = descriptor.getElementDescriptor(0)
                    put("items", withNullable(schemaForDescriptor(element), element.isNullable))
                }
            StructureKind.MAP ->
                buildJsonObject {
                    put("type", JsonPrimitive("object"))
                    val value = descriptor.getElementDescriptor(1)
                    put("additionalProperties", withNullable(schemaForDescriptor(value), value.isNullable))
                }
            is PolymorphicKind -> JsonObject(emptyMap())
            else -> if (descriptor.elementsCount > 0) refSchemaFor(descriptor) else JsonObject(emptyMap())
        }

    private fun primitiveSchema(kind: PrimitiveKind): JsonObject =
        when (kind) {
            PrimitiveKind.STRING, PrimitiveKind.CHAR -> buildJsonObject { put("type", JsonPrimitive("string")) }
            PrimitiveKind.BOOLEAN -> buildJsonObject { put("type", JsonPrimitive("boolean")) }
            PrimitiveKind.BYTE, PrimitiveKind.SHORT, PrimitiveKind.INT ->
                buildJsonObject {
                    put("type", JsonPrimitive("integer"))
                    put("format", JsonPrimitive("int32"))
                }
            PrimitiveKind.LONG ->
                buildJsonObject {
                    put("type", JsonPrimitive("integer"))
                    put("format", JsonPrimitive("int64"))
                }
            PrimitiveKind.FLOAT ->
                buildJsonObject {
                    put("type", JsonPrimitive("number"))
                    put("format", JsonPrimitive("float"))
                }
            PrimitiveKind.DOUBLE ->
                buildJsonObject {
                    put("type", JsonPrimitive("number"))
                    put("format", JsonPrimitive("double"))
                }
        }

    private fun refSchemaFor(descriptor: SerialDescriptor): JsonElement {
        val serialName = descriptor.serialName
        componentBySerialName[serialName]?.let { return refSchema(it) }
        val baseName = serialName.substringAfterLast('.').ifBlank { "Schema" }
        var name = baseName
        var counter = 2
        while (components.containsKey(name)) {
            name = "$baseName$counter"
            counter++
        }
        componentBySerialName[serialName] = name
        components[name] = JsonObject(emptyMap())
        components[name] = objectSchema(descriptor)
        return refSchema(name)
    }

    fun refSchema(name: String): JsonElement =
        buildJsonObject {
            put("\$ref", JsonPrimitive("#/components/schemas/$name"))
        }

    private fun objectSchema(descriptor: SerialDescriptor): JsonObject {
        val properties = linkedMapOf<String, JsonElement>()
        val required = mutableListOf<String>()
        for (index in 0 until descriptor.elementsCount) {
            val element = descriptor.getElementDescriptor(index)
            val elementName = descriptor.getElementName(index)
            properties[elementName] = withNullable(schemaForDescriptor(element), element.isNullable)
            if (!descriptor.isElementOptional(index) && !element.isNullable) {
                required += elementName
            }
        }
        return buildJsonObject {
            put("type", JsonPrimitive("object"))
            put("properties", JsonObject(properties))
            if (required.isNotEmpty()) {
                put("required", JsonArray(required.map { JsonPrimitive(it) }))
            }
        }
    }

    private fun withNullable(
        schema: JsonElement,
        nullable: Boolean,
    ): JsonElement =
        if (!nullable) {
            schema
        } else {
            buildJsonObject {
                put(
                    "anyOf",
                    buildJsonArray {
                        add(schema)
                        add(buildJsonObject { put("type", JsonPrimitive("null")) })
                    },
                )
            }
        }
}
