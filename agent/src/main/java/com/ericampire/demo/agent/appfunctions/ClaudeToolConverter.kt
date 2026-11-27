/*
 * Copyright 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Adapted from github.com/android/appfunctions (agent/data/GeminiToolConverter.kt):
 * same type mapping, emitted as a Claude Messages API tool (name, description, input_schema).
 */
package com.ericampire.demo.agent.appfunctions

import androidx.appfunctions.metadata.AppFunctionArrayTypeMetadata
import androidx.appfunctions.metadata.AppFunctionBooleanTypeMetadata
import androidx.appfunctions.metadata.AppFunctionComponentsMetadata
import androidx.appfunctions.metadata.AppFunctionDataTypeMetadata
import androidx.appfunctions.metadata.AppFunctionDoubleTypeMetadata
import androidx.appfunctions.metadata.AppFunctionFloatTypeMetadata
import androidx.appfunctions.metadata.AppFunctionIntTypeMetadata
import androidx.appfunctions.metadata.AppFunctionLongTypeMetadata
import androidx.appfunctions.metadata.AppFunctionMetadata
import androidx.appfunctions.metadata.AppFunctionObjectTypeMetadata
import androidx.appfunctions.metadata.AppFunctionReferenceTypeMetadata
import androidx.appfunctions.metadata.AppFunctionStringTypeMetadata
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Turns the metadata the platform indexed for an AppFunction into a Claude tool definition. */
object ClaudeToolConverter {
    // Claude tool names must match ^[a-zA-Z0-9_-]{1,64}$.
    private const val MAX_NAME_LENGTH = 64
    private val INVALID_NAME_CHARS = Regex("[^a-zA-Z0-9_-]")

    /**
     * A short, stable tool name: last segment of the package plus the function name, for example
     * "garage__listVehicles". The package prefix keeps two apps' functions apart.
     */
    fun toolName(function: AppFunctionMetadata): String {
        val app = function.packageName.substringAfterLast('.')
        val functionName = function.id.substringAfterLast('#')
        val name = "${app}__$functionName".replace(INVALID_NAME_CHARS, "_")
        if (name.length <= MAX_NAME_LENGTH) return name
        val hash = function.id.hashCode().toUInt().toString(radix = 16)
        return name.take(MAX_NAME_LENGTH - hash.length - 1) + "_" + hash
    }

    fun convert(function: AppFunctionMetadata): JsonObject =
        buildJsonObject {
            put("name", toolName(function))
            put("description", function.description)
            put(
                "input_schema",
                buildJsonObject {
                    put("type", "object")
                    put(
                        "properties",
                        JsonObject(
                            function.parameters.associate { parameter ->
                                val schema = schemaFor(parameter.dataType, function.components, function.id)
                                parameter.name to JsonObject(schema + ("description" to JsonPrimitive(parameter.description)))
                            },
                        ),
                    )
                    val required = function.parameters.filter { it.isRequired }.map { JsonPrimitive(it.name) }
                    if (required.isNotEmpty()) put("required", JsonArray(required))
                },
            )
        }

    private fun schemaFor(
        dataType: AppFunctionDataTypeMetadata,
        components: AppFunctionComponentsMetadata,
        functionId: String,
        visitedReferences: Set<String> = emptySet(),
    ): JsonObject =
        when (dataType) {
            is AppFunctionStringTypeMetadata ->
                buildJsonObject {
                    put("type", "string")
                    val values = dataType.enumValues
                    if (!values.isNullOrEmpty()) put("enum", JsonArray(values.map { JsonPrimitive(it) }))
                }
            is AppFunctionIntTypeMetadata ->
                buildJsonObject {
                    put("type", "integer")
                    val values = dataType.enumValues
                    if (!values.isNullOrEmpty()) put("enum", JsonArray(values.map { JsonPrimitive(it) }))
                }
            is AppFunctionLongTypeMetadata -> buildJsonObject { put("type", "integer") }
            is AppFunctionBooleanTypeMetadata -> buildJsonObject { put("type", "boolean") }
            is AppFunctionDoubleTypeMetadata, is AppFunctionFloatTypeMetadata -> buildJsonObject { put("type", "number") }
            is AppFunctionArrayTypeMetadata ->
                buildJsonObject {
                    put("type", "array")
                    put("items", schemaFor(dataType.itemType, components, functionId, visitedReferences))
                }
            is AppFunctionObjectTypeMetadata ->
                if (dataType.qualifiedName == "android.net.Uri") {
                    buildJsonObject {
                        put("type", "string")
                        put("format", "uri")
                    }
                } else {
                    buildJsonObject {
                        put("type", "object")
                        put(
                            "properties",
                            JsonObject(
                                dataType.properties.mapValues { (_, type) ->
                                    schemaFor(type, components, functionId, visitedReferences)
                                },
                            ),
                        )
                        if (dataType.required.isNotEmpty()) {
                            put("required", JsonArray(dataType.required.map { JsonPrimitive(it) }))
                        }
                    }
                }
            is AppFunctionReferenceTypeMetadata -> {
                val key = dataType.referenceDataType
                when {
                    key == "android.net.Uri" ->
                        buildJsonObject {
                            put("type", "string")
                            put("format", "uri")
                        }
                    key in visitedReferences -> buildJsonObject { put("type", "object") }
                    else -> {
                        val resolved =
                            components.dataTypes[key]
                                ?: throw IllegalArgumentException("Reference $key not found for $functionId")
                        schemaFor(resolved, components, functionId, visitedReferences + key)
                    }
                }
            }
            else -> throw IllegalArgumentException("Unsupported data type $dataType in $functionId")
        }
}
