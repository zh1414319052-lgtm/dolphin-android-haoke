// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.utils

import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.*

/** The archive keeps native filenames. Only a confirmed foreign origin triggers translation. */
object HaokeBackupHelper {
    const val MANIFEST_ENTRY = "haoke-compact-backup.json"
    private const val FORMAT = "haoke-dolphin-compact-v2"
    private const val BUFFER_SIZE = 64 * 1024
    private const val SINGLE = 128L * 1024 * 1024
    private const val TOTAL = 512L * 1024 * 1024
    private const val MANIFEST_MAX = 2L * 1024 * 1024
    private const val MAX_COUNT = 32768
    private const val LEGACY_FORMAT = "haoke-dolphin-compact-v1"
    val INCLUDED_ROOTS = listOf("GC", "Wii/title", "StateSaves", "GameSettings", "Config",
        HaokeLibraryStore.DIR_COVERS, HaokeLibraryStore.DIR_STATE_THUMBS, HaokeLibraryStore.DIR_META)

    enum class Source { ANDROID, WINDOWS, UNKNOWN }
    data class Options(
        val source: Source = Source.UNKNOWN,
        val overwrite: Boolean = false,
        val settings: Boolean = false,
        val covers: Boolean = false,
        val auto: Boolean = true,
        val quick: Boolean = true
    )
    data class BackupStats(val fileCount: Int, val totalBytes: Long, val skipped: Int = 0)
    data class Slot(val id: String, val logical: Int, val thumb: Boolean) {
        val kind get() = when (logical) { 0 -> "auto"; 10 -> "quick"; else -> "manual" }
        val state get() = "StateSaves/$id." + if (logical == 0) "haoke_auto.sav"
            else "s" + (logical - 1).toString().padStart(2, '0')
        val path get() = if (!thumb) state else "HaokeStateThumbs/${id}_" +
            if (logical == 0) "auto.jpg" else "slot_${logical - 1}.jpg"
    }

    private val numbered = Regex("""StateSaves/([^/]+)\.s([0-9]{2})""")
    private val autoFile = Regex("""StateSaves/([^/]+)\.haoke_auto\.sav""")
    private val windowsPreview = Regex("""StateSaves/HaokeThumbs/([^/]+)\.(s[0-9]{2}|auto)\.png""")
    private val androidPreview = Regex("""HaokeStateThumbs/([^/]+)_(slot_[0-9]|auto)\.jpg""")

    fun slot(path: String, source: Source): Slot? {
        autoFile.matchEntire(path)?.let { return Slot(it.groupValues[1], 0, false) }
        val windows = source == Source.WINDOWS
        val match = numbered.matchEntire(path) ?:
            (if (windows) windowsPreview else androidPreview).matchEntire(path) ?: return null
        val (id, suffix) = match.destructured
        val index = if (suffix == "auto") 0 else
            suffix.removePrefix("slot_").removePrefix("s").toInt() + if (windows) 0 else 1
        if (suffix != "auto" && index !in 1..10) return null
        return Slot(id, index, !path.startsWith("StateSaves/$id."))
    }

    data class Index(val source: Source, val entries: List<String>, val bytes: Long) {
        fun plan(user: File, options: Options): Plan {
            val origin = if (source == Source.UNKNOWN) options.source else source
            if (origin == Source.UNKNOWN) throw IOException("Choose archive origin")
            val selected = linkedMapOf<String, String>()
            var conflicts = 0
            val targets = HashSet<String>()
            // A thumbnail must follow its state, even if ZIP entries arrive in the opposite order.
            val states = entries.mapNotNull { slot(it, origin)?.takeUnless(Slot::thumb)?.state }.toSet()
            for (path in entries) {
                val s = slot(path, origin)
                val target = when {
                    s != null -> {
                        if (s.logical == 0 && !options.auto || s.logical == 10 && !options.quick) continue
                        if (s.thumb && origin == Source.WINDOWS && s.state !in states) continue
                        s.path
                    }
                    path.startsWith("GC/") || path.startsWith("Wii/title/") -> path
                    path.startsWith("HaokeCovers/") && options.covers -> path
                    path.startsWith("Config/") || path.startsWith("GameSettings/") ||
                        path.startsWith("HaokeMeta/") -> if (options.settings) path else continue
                    origin == Source.ANDROID && path.startsWith("StateSaves/") -> path
                    else -> continue
                }
                val dest = HaokeRestoreTransaction.child(user, target)
                if (!targets.add(target.lowercase(Locale.ROOT))) throw IOException("Duplicate target")
                if (dest.exists() || s?.thumb == true && File(user, s.state).exists()) {
                    conflicts++
                    if (!options.overwrite) {
                        continue
                    }
                }
                selected[path] = target
            }
            return Plan(origin, selected, conflicts, entries.size - selected.size)
        }
    }
    data class Plan(val source: Source, val paths: Map<String, String>, val conflicts: Int, val skipped: Int)

    fun isAllowedRelativePath(rawEntryName: String): Boolean {
        val name = normalizeEntryPath(rawEntryName) ?: return false
        return INCLUDED_ROOTS.any { name.startsWith("$it/") }
    }

    fun normalizeEntryPath(rawEntryName: String): String? {
        val name = rawEntryName.replace('\\', '/').removeSuffix("/")
        if (name.length !in 1..1024 || name.any { it < ' ' || it == ':' }) return null
        val parts = name.split('/')
        if (parts.size > 64 || parts.any { it.isEmpty() || it == "." || it == ".." } ||
            parts.first().equals(HaokeRestoreTransaction.DIR, true)) return null
        return name
    }

    private fun checkSize(value: Long, max: Long) {
        if (value !in 0..max) throw IOException("Archive exceeds limits")
    }

    private fun copy(input: InputStream, output: OutputStream?, limit: Long, cancelled: () -> Boolean,
                     crc: CRC32? = null): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var bytes = 0L
        while (true) {
            HaokeRestoreTransaction.checkCancelled(cancelled)
            val n = input.read(buffer)
            if (n == -1) return bytes
            bytes += n
            checkSize(bytes, limit)
            crc?.update(buffer, 0, n)
            output?.write(buffer, 0, n)
        }
    }

    fun cacheArchive(directory: File, input: InputStream, full: Boolean = false,
                     cancelled: () -> Boolean = { false }): File {
        val f = File.createTempFile("migration-", ".zip", directory)
        try {
            input.use { src ->
                f.outputStream().use { copy(src, it, if (full) Long.MAX_VALUE else TOTAL + 16L*1024*1024, cancelled) }
            }
            return f
        } catch (e: Throwable) {
            f.delete()
            throw e
        }
    }

    @Synchronized
    fun exportCompactZip(userDir: File, outputStream: OutputStream,
                         isCancelled: () -> Boolean = { false }): BackupStats {
        var count = 0
        var bytes = 0L
        val slots = JSONArray()
        val seen = HashSet<String>()
        val stamp = System.currentTimeMillis()
        ZipOutputStream(outputStream.buffered()).use { zip ->
            fun add(file: File, path: String) {
                HaokeRestoreTransaction.checkCancelled(isCancelled)
                if (file.canonicalFile != file.absoluteFile || normalizeEntryPath(path) != path)
                    throw IOException("Invalid export path")
                if (file.isDirectory) {
                    val files = file.listFiles() ?: throw IOException("Cannot list directory")
                    for (item in files) add(item, "$path/${item.name}")
                    return
                }
                if (!file.isFile || !seen.add(path.lowercase(Locale.ROOT)) || ++count > MAX_COUNT)
                    throw IOException("Invalid file")
                val size = file.length()
                checkSize(size, minOf(SINGLE, TOTAL - bytes))
                zip.putNextEntry(ZipEntry(path).also { it.time = file.lastModified() })
                val copied = file.inputStream().use { copy(it, zip, size, isCancelled) }
                if (copied != size) throw IOException("File changed")
                bytes += copied
                zip.closeEntry()
                slot(path, Source.ANDROID)?.let {
                    slots.put(JSONObject().put("path", path).put("game", it.id).put("slot", it.logical)
                        .put("kind", it.kind).put("thumbnail", it.thumb).put("timeMs", file.lastModified()))
                }
            }
            for (name in INCLUDED_ROOTS) {
                HaokeRestoreTransaction.checkCancelled(isCancelled)
                val root = HaokeRestoreTransaction.child(userDir, name)
                if (root.isDirectory) add(root, name)
            }
            if (count == 0) throw IOException("No exportable files")
            val manifest = JSONObject().put("format", FORMAT).put("source", "android")
                .put("fileCount", count).put("totalBytes", bytes).put("exportedAtMs", stamp)
                .put("stateVersion", 192).put("slots", slots).toString().toByteArray()
            checkSize(manifest.size.toLong(), MANIFEST_MAX)
            HaokeRestoreTransaction.checkCancelled(isCancelled)
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(manifest)
            zip.closeEntry()
        }
        return BackupStats(count, bytes)
    }


    private fun readEntry(zip: ZipFile, entry: ZipEntry, output: OutputStream?,
                          cancelled: () -> Boolean) {
        val crc = CRC32()
        val n = zip.getInputStream(entry).use { copy(it, output, entry.size, cancelled, crc) }
        if (n != entry.size || crc.value != entry.crc) throw IOException("ZIP checksum mismatch")
    }

    fun inspect(archive: File, full: Boolean = false, verify: Boolean = false,
                cancelled: () -> Boolean = { false }): Index = ZipFile(archive).use {
        inspect(it, full, verify, cancelled)
    }

    private fun inspect(zip: ZipFile, full: Boolean, verify: Boolean, cancelled: () -> Boolean): Index {
        val seen = HashSet<String>()
        val paths = mutableListOf<String>()
        var manifest: JSONObject? = null
        var bytes = 0L
        if (zip.size() > if (full) 500000 else MAX_COUNT + 1) throw IOException("Too many files")
        for (entry in zip.entries()) {
            HaokeRestoreTransaction.checkCancelled(cancelled)
            val path = normalizeEntryPath(entry.name) ?: throw SecurityException("Unsafe ZIP path")
            if (!seen.add(path.lowercase(Locale.ROOT))) throw IOException("Duplicate ZIP entry")
            if (entry.isDirectory) continue
            if (entry.name != path) throw SecurityException("Ambiguous ZIP path")
            if (path == MANIFEST_ENTRY) {
                if (full) throw IOException("Compact archive requires compact restore")
                checkSize(entry.size, MANIFEST_MAX)
                val out = ByteArrayOutputStream()
                readEntry(zip, entry, out, cancelled)
                manifest = try { JSONObject(out.toString("UTF-8")) }
                    catch (e: Exception) { throw IOException("Invalid manifest", e) }
                continue
            }
            if (!full && !isAllowedRelativePath(path)) continue
            checkSize(entry.size, if (full) Long.MAX_VALUE - bytes else minOf(SINGLE, TOTAL - bytes))
            if (verify) readEntry(zip, entry, null, cancelled)
            bytes += entry.size
            paths.add(path)
        }
        if (paths.isEmpty() || full && "Config/Dolphin.ini" !in paths) throw IOException("Empty backup")
        val source = if (manifest == null) Source.UNKNOWN else {
            if (manifest.optInt("fileCount", -1) != paths.size || manifest.optLong("totalBytes", -1) != bytes)
                throw IOException("Incomplete backup")
            when (manifest.optString("format")) {
                LEGACY_FORMAT -> Source.ANDROID
                FORMAT -> when (manifest.optString("source")) {
                    "android" -> Source.ANDROID
                    "windows" -> Source.WINDOWS
                    else -> throw IOException("Invalid origin")
                }
                else -> throw IOException("Unsupported backup version")
            }
        }
        return Index(source, paths, bytes)
    }

    // Read the same fields the 2609b core checks before accepting a foreign state.
    // The core still validates the actual payload, hardware, mode and memory sizes at load time.
    internal fun validateState(file: File, slot: Slot) {
        RandomAccessFile(file, "r").use { input ->
            val bytes = ByteArray(32)
            input.readFully(bytes)
            val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val length = header.getInt(28)
            if (!bytes.copyOf(6).contentEquals(slot.id.toByteArray().copyOf(6)) ||
                header.getInt(8) != 0 || header.getInt(24) != (0xBAADBABEL + 192).toInt() ||
                length !in 0..4096) throw IOException("Incompatible savestate")
            input.seek(32L + length)
            input.readFully(bytes, 0, 16)
            if (header.getShort(0).toInt() != 1 || header.getShort(2).toInt() !in 0..1 ||
                header.getInt(4) != 0 || header.getLong(8) <= 0 || input.filePointer >= file.length())
                throw IOException("Invalid savestate header")
        }
    }

    fun restore(userDir: File, archive: File, options: Options, full: Boolean = false,
                convertThumbnail: ((File) -> Unit)? = null, cancelled: () -> Boolean = { false }): BackupStats {
        return HaokeRestoreTransaction.apply(userDir, cancelled, full) { staging ->
            ZipFile(archive).use { zip ->
                val index = inspect(zip, full, false, cancelled)
                val plan = if (full) Plan(Source.ANDROID, index.entries.associateWith { it }, 0, 0)
                    else index.plan(userDir, options)
                val required = plan.paths.keys.sumOf { zip.getEntry(it).size }
                val space = staging.usableSpace
                if (space > 0 && space < required) throw IOException("Insufficient space")
                for ((path, target) in plan.paths) {
                    HaokeRestoreTransaction.checkCancelled(cancelled)
                    val entry = zip.getEntry(path)
                    val dest = HaokeRestoreTransaction.child(staging, target)
                    val parent = dest.parentFile!!
                    if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot create path")
                    dest.outputStream().use { stream ->
                        readEntry(zip, entry, stream, cancelled)
                        stream.fd.sync()
                    }
                    if (plan.source == Source.WINDOWS) slot(path, plan.source)?.let {
                        if (it.thumb) convertThumbnail?.invoke(dest) else validateState(dest, it)
                    }
                    if (entry.time > 0L) dest.setLastModified(entry.time)
                }
                plan.paths.values.toList() to BackupStats(plan.paths.size, required, plan.skipped)
            }
        }
    }

    fun isValidBackupZip(inputStream: InputStream): Boolean {
        return try {
            val file = cacheArchive(File(System.getProperty("java.io.tmpdir")!!), inputStream)
            try { inspect(file, verify = true); true } finally { file.delete() }
        } catch (_: Exception) { false }
    }

    /** Same-platform compatibility entry point. The user-facing flow always previews first. */
    fun importCompactZip(userDir: File, inputStream: InputStream,
                         isCancelled: () -> Boolean = { false }): BackupStats {
        if (!userDir.isDirectory && !userDir.mkdirs()) throw IOException("No data directory")
        val file = cacheArchive(userDir, inputStream, cancelled = isCancelled)
        try {
            return restore(userDir, file, Options(overwrite = true, settings = true, covers = true),
                cancelled = isCancelled)
        } finally { file.delete() }
    }
}
