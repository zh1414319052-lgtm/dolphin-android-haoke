// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 浩科版“精简存档与配置一键备份 / 恢复”工具（纯 Kotlin，可直接在 JVM 单元测试）。
 *
 * 与上游全量备份的区别：
 * - 导出：仅打包核心玩家资产（GC 记忆卡、Wii 存档 title、即时存档、每游戏配置与金手指、全局 Config、
 *   浩科自定义封面与存档缩略图），自动跳过体积庞大的 Cache / ShaderCache / Dump / Load / ResourcePacks。
 * - 恢复：安全合并覆盖白名单目录中的文件，不清空本地缓存，严格拦截 ZIP 路径穿越（Zip Slip）。
 */
object HaokeBackupHelper {
    const val MANIFEST_ENTRY = "haoke-compact-backup.json"
    private const val BUFFER_SIZE = 64 * 1024

    /**
     * 精简备份白名单相对前缀（使用正斜杠分隔）。
     */
    val INCLUDED_ROOTS = listOf(
        "GC",
        "Wii/title",
        "StateSaves",
        "GameSettings",
        "Config",
        HaokeLibraryStore.DIR_COVERS,
        HaokeLibraryStore.DIR_STATE_THUMBS,
        HaokeLibraryStore.DIR_META
    )

    data class BackupStats(
        val fileCount: Int,
        val totalBytes: Long
    )

    fun isAllowedRelativePath(rawEntryName: String): Boolean {
        val normalized = normalizeEntryPath(rawEntryName) ?: return false
        if (normalized == MANIFEST_ENTRY) return false
        return INCLUDED_ROOTS.any { root ->
            normalized == root || normalized.startsWith("$root/")
        }
    }

    fun normalizeEntryPath(rawEntryName: String): String? {
        val slash = rawEntryName.replace('\\', '/').trimStart('/')
        if (slash.isEmpty()) return null
        val segments = slash.split('/')
        for (seg in segments) {
            if (seg == ".." || seg == ".") return null
        }
        return slash
    }

    @Throws(IOException::class)
    fun exportCompactZip(
        userDir: File,
        outputStream: OutputStream,
        isCancelled: () -> Boolean = { false }
    ): BackupStats {
        var fileCount = 0
        var totalBytes = 0L

        ZipOutputStream(outputStream).use { zos ->
            for (relRoot in INCLUDED_ROOTS) {
                if (isCancelled()) break
                val dir = File(userDir, relRoot)
                if (!dir.exists()) continue
                val stats = writeRecursively(zos, dir, relRoot, isCancelled)
                fileCount += stats.fileCount
                totalBytes += stats.totalBytes
            }

            // 写入浩科精简备份标记清单
            val manifestJson =
                """{"format":"haoke-dolphin-compact-v1","fileCount":$fileCount,"totalBytes":$totalBytes,"exportedAtMs":${System.currentTimeMillis()}}"""
            val entry = ZipEntry(MANIFEST_ENTRY)
            entry.time = System.currentTimeMillis()
            zos.putNextEntry(entry)
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        return BackupStats(fileCount, totalBytes)
    }

    @Throws(IOException::class)
    private fun writeRecursively(
        zos: ZipOutputStream,
        source: File,
        relativePath: String,
        isCancelled: () -> Boolean
    ): BackupStats {
        if (isCancelled()) return BackupStats(0, 0L)
        if (source.isDirectory) {
            val children = source.listFiles() ?: return BackupStats(0, 0L)
            var count = 0
            var bytes = 0L
            for (child in children) {
                if (isCancelled()) break
                val childRel = "$relativePath/${child.name}"
                val sub = writeRecursively(zos, child, childRel, isCancelled)
                count += sub.fileCount
                bytes += sub.totalBytes
            }
            return BackupStats(count, bytes)
        }

        val entry = ZipEntry(relativePath)
        entry.time = source.lastModified()
        zos.putNextEntry(entry)
        val buffer = ByteArray(BUFFER_SIZE)
        var written = 0L
        FileInputStream(source).use { fis ->
            var n: Int
            while (fis.read(buffer).also { n = it } != -1) {
                if (isCancelled()) break
                zos.write(buffer, 0, n)
                written += n
            }
        }
        zos.closeEntry()
        return BackupStats(1, written)
    }

    /**
     * 检查 ZIP 是否包含有效的 Dolphin 精简或标准备份条目（Config/Dolphin.ini 或浩科清单或白名单存档）。
     */
    @Throws(IOException::class)
    fun isValidBackupZip(inputStream: InputStream): Boolean {
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val normalized = normalizeEntryPath(entry.name)
                if (normalized != null) {
                    if (normalized == MANIFEST_ENTRY ||
                        normalized == "Config/Dolphin.ini" ||
                        isAllowedRelativePath(normalized)
                    ) {
                        return true
                    }
                }
                entry = zis.nextEntry
            }
        }
        return false
    }

    /**
     * 安全合并恢复精简备份（仅写入白名单目录，不清空用户缓存，阻断路径穿越）。
     */
    @Throws(IOException::class)
    fun importCompactZip(
        userDir: File,
        inputStream: InputStream,
        isCancelled: () -> Boolean = { false }
    ): BackupStats {
        if (!userDir.exists() && !userDir.mkdirs()) {
            throw IOException("Failed to create user directory: $userDir")
        }
        val canonicalRoot = userDir.canonicalPath + File.separator
        var fileCount = 0
        var totalBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (isCancelled()) break
                val rawName = entry.name
                val normalized = normalizeEntryPath(rawName)
                    ?: throw SecurityException("Unsafe zip entry path: $rawName")

                if (!entry.isDirectory && isAllowedRelativePath(normalized)) {
                    val destFile = File(userDir, normalized)
                    if (!destFile.canonicalPath.startsWith(canonicalRoot)) {
                        throw SecurityException("Zip path traversal blocked: $rawName")
                    }
                    val parentDir = destFile.parentFile
                    if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
                        throw IOException("Failed to create directory: $parentDir")
                    }
                    FileOutputStream(destFile).use { fos ->
                        var n: Int
                        while (zis.read(buffer).also { n = it } != -1) {
                            fos.write(buffer, 0, n)
                            totalBytes += n
                        }
                    }
                    if (entry.time > 0L) {
                        destFile.setLastModified(entry.time)
                    }
                    fileCount++
                }
                entry = zis.nextEntry
            }
        }

        return BackupStats(fileCount, totalBytes)
    }
}
