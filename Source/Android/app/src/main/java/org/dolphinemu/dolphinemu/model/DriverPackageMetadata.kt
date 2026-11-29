/*
 * SPDX-License-Identifier: MPL-2.0
 * Copyright © 2022 Skyline Team and Contributors (https://github.com/skyline-emu/)
 */

package org.dolphinemu.dolphinemu.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import java.io.File

data class GpuDriverMetadata(
    val name : String,
    val author : String,
    val packageVersion : String,
    val vendor : String,
    val driverVersion : String,
    val minApi : Int,
    val description : String,
    val libraryName : String,
) {
    private constructor(metadataV1 : GpuDriverMetadataV1) : this(
        name = metadataV1.name,
        author = metadataV1.author,
        packageVersion = metadataV1.packageVersion,
        vendor = metadataV1.vendor,
        driverVersion = metadataV1.driverVersion,
        minApi = metadataV1.minApi,
        description = metadataV1.description,
        libraryName = metadataV1.libraryName,
    )

    val label get() = if (packageVersion.isBlank()) name else "${name}-v${packageVersion}"

    companion object {
        private const val SCHEMA_VERSION_V1 = 1

        // Haoke build: accept the driver packages that other adrenotools-based emulators accept.
        // Many community packages omit display-only fields such as "packageVersion" (or the
        // schema version) or add extra keys; only "libraryName" is needed to load a driver.
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        fun deserialize(metadataFile : File) : GpuDriverMetadata = parse(metadataFile.readText())

        fun parse(text : String) : GpuDriverMetadata {
            try {
                val metadataJson = json.parseToJsonElement(text.removePrefix("﻿"))
                val schemaVersion = metadataJson.jsonObject["schemaVersion"]?.jsonPrimitive?.intOrNull
                    ?: SCHEMA_VERSION_V1
                val metadata = when (schemaVersion) {
                    SCHEMA_VERSION_V1 -> GpuDriverMetadata(json.decodeFromJsonElement<GpuDriverMetadataV1>(metadataJson))
                    else -> throw SerializationException("Unsupported metadata version")
                }
                if (metadata.libraryName.isBlank())
                    throw SerializationException("Missing libraryName")
                return if (metadata.name.isBlank()) metadata.copy(name = metadata.libraryName) else metadata
            } catch (e : SerializationException) {
                throw e
            } catch (e : IllegalArgumentException) {
                // Wrong JSON shapes (e.g. a non-object root) surface as IllegalArgumentException.
                throw SerializationException(e.message ?: "Invalid metadata", e)
            }
        }
    }
}

@Serializable
private data class GpuDriverMetadataV1(
    val schemaVersion : Int = 1,
    val name : String = "",
    val author : String = "",
    val packageVersion : String = "",
    val vendor : String = "",
    val driverVersion : String = "",
    val minApi : Int = 0,
    val description : String = "",
    val libraryName : String = "",
)
