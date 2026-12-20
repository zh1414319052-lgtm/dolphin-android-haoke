// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.utils

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException

/**
 * The staged files and the displaced originals stay on the same volume. No live
 * file is opened for writing. The commit marker distinguishes a finished swap
 * from one interrupted between renames, including at application startup.
 */
internal object HaokeRestoreTransaction {
    const val DIR = ".haoke-transfer-v2"

    fun checkCancelled(cancelled: () -> Boolean) {
        if (cancelled()) throw InterruptedIOException("Cancelled")
    }

    fun child(root: File, name: String): File {
        val base = root.canonicalFile
        val dest = File(base, name)
        if (!dest.path.startsWith(base.path + File.separator) || dest.canonicalFile != dest ||
            name.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            throw SecurityException("Unsafe restore target")
        }
        return dest
    }

    private fun ensureDir(dir: File) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create directory")
    }

    private fun move(from: File, to: File) {
        ensureDir(to.parentFile!!)
        if (to.exists() || !from.renameTo(to)) throw IOException("Cannot move " + from.name)
    }

    // Delete only our transaction area, never follow a link out of it.
    private fun discard(file: File) {
        if (file.canonicalFile != file.absoluteFile) throw SecurityException("Linked transaction")
        if (file.isDirectory) {
            (file.listFiles() ?: throw IOException("Cannot list transaction")).forEach(::discard)
        }
        if (file.exists() && !file.delete()) throw IOException("Cannot remove stage")
    }

    @Synchronized
    fun recover(user: File) {
        val txn = child(user, DIR)
        if (!txn.exists()) return
        val old = child(txn, "old")
        val pending = child(txn, "pending")
        if (pending.exists() && !child(txn, "committed").exists()) {
            if (pending.length() > 32L * 1024 * 1024) throw IOException("Invalid restore journal")
            val lines = pending.readLines()
            for (line in lines.asReversed()) {
                val name = line.drop(1)
                if (name.substringBefore('/') == DIR ||
                    HaokeBackupHelper.normalizeEntryPath(name) != name ||
                    line.firstOrNull() !in listOf('0', '1')) throw IOException("Invalid restore entry")
                val dest = child(user, name)
                val prev = child(old, name)
                val staged = child(txn, "new/$name")
                // Put a new file back into the empty staging slot first. Repeating
                // this operation after another interruption is safe.
                if (prev.exists() || line.startsWith('0')) {
                    if (!staged.exists() && dest.exists()) move(dest, staged)
                    if (prev.exists()) move(prev, dest)
                }
            }
            if (!pending.delete()) throw IOException("Cannot retire restore journal")
        }
        // The decision is durable. Never remove the commit marker before pending.
        if (pending.exists() && !pending.delete()) throw IOException("Cannot retire restore journal")
        discard(txn)
    }

    @Synchronized
    fun <T> apply(
        user: File,
        cancelled: () -> Boolean,
        fullReplace: Boolean = false,
        prepare: (File) -> Pair<List<String>, T>
    ): T {
        ensureDir(user)
        recover(user)
        val txn = child(user, DIR)
        if (!txn.mkdir()) throw IOException("Restore in progress")
        val staging = child(txn, "new")
        var committed = false
        try {
            ensureDir(staging)
            val (paths, result) = prepare(staging)
            if (paths.isEmpty()) throw IOException("No files selected")
            val names = if (fullReplace) {
                // For full restores swap entire top-level entries, including obsolete ones.
                val existing = user.list() ?: throw IOException("Cannot read data directory")
                (existing.filter { it != DIR } + paths.map { it.substringBefore('/') }).distinct()
            } else paths
            val plan = names.map { name ->
                if (name.substringBefore('/') == DIR || HaokeBackupHelper.normalizeEntryPath(name) != name)
                    throw SecurityException("Reserved destination")
                val dest = child(user, name)
                if (!fullReplace && dest.exists() && !dest.isFile) throw IOException("Conflict: $name")
                (if (dest.exists()) "1" else "0") + name
            }
            val data = plan.joinToString("\n").toByteArray()
            if (data.size > 32 * 1024 * 1024) throw IOException("Restore journal too large")
            val draft = File(txn, "plan")
            draft.outputStream().use { it.write(data); it.fd.sync() }
            move(draft, File(txn, "pending"))
            for (line in plan) {
                checkCancelled(cancelled)
                val name = line.drop(1)
                val dest = child(user, name)
                val next = child(staging, name)
                if (line.startsWith("1")) move(dest, child(txn, "old/$name"))
                if (next.exists()) move(next, dest)
                else if (!fullReplace) throw IOException("Missing staged file")
            }
            checkCancelled(cancelled)
            if (!File(txn, "committed").createNewFile()) throw IOException("Failed to commit")
            committed = true
            return result
        } finally {
            if (committed) {
                // Cleanup can be retried on startup. A completed commit must not be rolled back.
                runCatching { recover(user) }
            } else {
                recover(user)
            }
        }
    }
}
