// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.model

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Covers Dolphin issue 14170: valid community driver packages were rejected as "invalid metadata". */
class GpuDriverMetadataTest {
    // meta.json of Turnip_v27.0.0-R1.zip (StevenMXZ/Adreno-Tools-Drivers), which has no packageVersion.
    private val turnipWithoutPackageVersion = """
        {
          "schemaVersion": 1,
          "name": "Turnip v27.0.0-R1",
          "description": "27.0.0-1 for a6xx/a7xx",
          "author": "StevenMXZ",
          "vendor": "Mesa",
          "driverVersion": "Vulkan 1.4.363",
          "minApi": 28,
          "libraryName": "libvulkan_freedreno.so"
        }
    """.trimIndent()

    // meta.json of WN-Turnip-1.19-b_Axxx.zip, which already installed fine.
    private val completePackage = """
        {
          "schemaVersion": 1,
          "name": "WN-Turnip-1.19-b Axxx",
          "description": "WinNative Turnip 1.19 Balanced",
          "author": "WinNative",
          "packageVersion": "1",
          "vendor": "mesa",
          "driverVersion": "WN-1.19-b",
          "minApi": 29,
          "libraryName": "libvulkan_freedreno.so"
        }
    """.trimIndent()

    @Test
    fun packageWithoutPackageVersionIsAccepted() {
        val metadata = GpuDriverMetadata.parse(turnipWithoutPackageVersion)
        assertEquals("Turnip v27.0.0-R1", metadata.name)
        assertEquals("", metadata.packageVersion)
        assertEquals("Turnip v27.0.0-R1", metadata.label)
        assertEquals(28, metadata.minApi)
        assertEquals("libvulkan_freedreno.so", metadata.libraryName)
    }

    @Test
    fun completePackageIsUnchanged() {
        val metadata = GpuDriverMetadata.parse(completePackage)
        assertEquals("WN-Turnip-1.19-b Axxx-v1", metadata.label)
        assertEquals("WN-1.19-b", metadata.driverVersion)
        assertEquals(29, metadata.minApi)
    }

    @Test
    fun extraKeysMissingSchemaAndBomAreTolerated() {
        val metadata = GpuDriverMetadata.parse(
            "﻿{\"name\":\"X\",\"libraryName\":\"libvulkan_adreno.so\",\"minApi\":\"30\",\"releaseDate\":\"2026-01-01\",\"extra\":{\"a\":1}}"
        )
        assertEquals("X", metadata.name)
        assertEquals(30, metadata.minApi)
        assertEquals("", metadata.author)
    }

    @Test
    fun nameFallsBackToLibraryName() {
        assertEquals("libvulkan_adreno.so", GpuDriverMetadata.parse("{\"libraryName\":\"libvulkan_adreno.so\"}").name)
    }

    @Test
    fun genuinelyInvalidMetadataIsStillRejected() {
        for (bad in listOf(
            "{\"schemaVersion\":1,\"name\":\"No library\"}",
            "{\"schemaVersion\":2,\"libraryName\":\"lib.so\"}",
            "not json",
            "[1,2,3]",
            "{\"libraryName\":\"\"}",
        )) {
            assertThrows(bad, SerializationException::class.java) { GpuDriverMetadata.parse(bad) }
        }
    }
}
