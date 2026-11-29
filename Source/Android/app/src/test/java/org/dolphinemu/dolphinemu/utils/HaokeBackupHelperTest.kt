// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class HaokeBackupHelperTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportCompactZipIncludesOnlyWhitelistedAssetsAndSkipsCaches() {
        val userDir = tempFolder.newFolder("user_export")
        writeText(File(userDir, "Config/Dolphin.ini"), "[Core]\nCPUThread = True")
        writeText(File(userDir, "GC/MemoryCardA.USA.raw"), "gc-save-data")
        writeText(File(userDir, "Wii/title/00010000/524d4745/data/save.bin"), "wii-save-data")
        writeText(File(userDir, "StateSaves/RMGE01.s01"), "savestate")
        writeText(File(userDir, "GameSettings/RMGE01.ini"), "[Gecko]")
        writeText(File(userDir, "HaokeCovers/RMGE01.png"), "png-bytes")
        writeText(File(userDir, "HaokeStateThumbs/RMGE01_slot_0.jpg"), "jpg-bytes")
        // 应被跳过的缓存与大目录
        writeText(File(userDir, "Cache/shaders.bin"), "huge-cache")
        writeText(File(userDir, "ShaderCache/vulkan.bin"), "huge-shader")
        writeText(File(userDir, "Dump/Textures/tex.png"), "dump-tex")

        val out = ByteArrayOutputStream()
        val stats = HaokeBackupHelper.exportCompactZip(userDir, out)
        assertEquals(7, stats.fileCount)

        val entryNames = HashSet<String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                entry = zis.nextEntry
            }
        }

        assertTrue(entryNames.contains(HaokeBackupHelper.MANIFEST_ENTRY))
        assertTrue(entryNames.contains("Config/Dolphin.ini"))
        assertTrue(entryNames.contains("GC/MemoryCardA.USA.raw"))
        assertTrue(entryNames.contains("Wii/title/00010000/524d4745/data/save.bin"))
        assertTrue(entryNames.contains("StateSaves/RMGE01.s01"))
        assertTrue(entryNames.contains("GameSettings/RMGE01.ini"))
        assertTrue(entryNames.contains("HaokeCovers/RMGE01.png"))
        assertTrue(entryNames.contains("HaokeStateThumbs/RMGE01_slot_0.jpg"))
        assertFalse(entryNames.any { it.startsWith("Cache/") || it.startsWith("ShaderCache/") || it.startsWith("Dump/") })
    }

    @Test
    fun importCompactZipMergesWithoutDeletingExistingCaches() {
        val srcDir = tempFolder.newFolder("user_src")
        writeText(File(srcDir, "Config/Dolphin.ini"), "new-config")
        writeText(File(srcDir, "StateSaves/SOUJ01.s01"), "state-v2")

        val zipBytes = ByteArrayOutputStream()
        HaokeBackupHelper.exportCompactZip(srcDir, zipBytes)

        assertTrue(HaokeBackupHelper.isValidBackupZip(ByteArrayInputStream(zipBytes.toByteArray())))

        val dstDir = tempFolder.newFolder("user_dst")
        writeText(File(dstDir, "Cache/keep_me.cache"), "preserve-shader")
        writeText(File(dstDir, "Config/Dolphin.ini"), "old-config")

        val restored = HaokeBackupHelper.importCompactZip(dstDir, ByteArrayInputStream(zipBytes.toByteArray()))
        assertEquals(2, restored.fileCount)
        assertEquals("new-config", File(dstDir, "Config/Dolphin.ini").readText())
        assertEquals("state-v2", File(dstDir, "StateSaves/SOUJ01.s01").readText())
        assertEquals("preserve-shader", File(dstDir, "Cache/keep_me.cache").readText())
    }

    @Test(expected = SecurityException::class)
    fun importCompactZipBlocksZipSlipPathTraversal() {
        val maliciousZip = ByteArrayOutputStream()
        ZipOutputStream(maliciousZip).use { zos ->
            zos.putNextEntry(ZipEntry("Config/../../evil.txt"))
            zos.write("pwn".toByteArray())
            zos.closeEntry()
        }

        val dstDir = tempFolder.newFolder("user_zipslip")
        HaokeBackupHelper.importCompactZip(dstDir, ByteArrayInputStream(maliciousZip.toByteArray()))
    }

    private fun writeText(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text)
    }
}
