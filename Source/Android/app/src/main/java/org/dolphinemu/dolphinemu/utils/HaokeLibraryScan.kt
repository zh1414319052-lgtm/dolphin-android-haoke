// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.utils

import java.io.IOException
import java.util.Locale

/** A failed provider query is not evidence that a player removed any game. */
internal object HaokeLibraryScan {
    data class Entry(val name: String, val key: String, val directory: Boolean)
    enum class Problem { PERMISSION, UNAVAILABLE, EMPTY, PACKED, UNSUPPORTED, SUBFOLDERS }
    data class Result(val paths: List<String>, val problem: Problem? = null)

    fun scan(root: String, rootId: String, recursive: Boolean, extensions: Set<String>,
             children: (String) -> List<Entry>): Result {
        val queue = ArrayDeque<Pair<String, String>>()
        val visited = mutableSetOf<String>()
        val games = mutableListOf<String>()
        var packed = false
        var subfolders = false
        var files = false
        queue.addLast(root.trimEnd('/') to rootId)
        while (queue.isNotEmpty()) {
            val (path, id) = queue.removeFirst()
            if (!visited.add(id)) continue
            if (visited.size > 100_000) throw IOException("Directory scan limit exceeded")
            for (child in children(id)) {
                if (child.name.isBlank() || child.name == "." || child.name == ".." ||
                    '/' in child.name) throw IOException("Invalid directory entry")
                val target = "$path/${child.name}"
                if (child.directory) {
                    subfolders = true
                    if (recursive) queue.addLast(target to child.key)
                } else {
                    files = true
                    val extension = child.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (extension in extensions) games += target
                    else if (extension in setOf("zip", "rar", "7z", "tar", "gz", "001")) packed = true
                }
            }
        }
        return Result(games, when {
            games.isNotEmpty() -> null
            packed -> Problem.PACKED
            !recursive && subfolders -> Problem.SUBFOLDERS
            files -> Problem.UNSUPPORTED
            else -> Problem.EMPTY
        })
    }

    fun merge(roots: Array<String>, previous: List<String>, read: (String) -> Result): Result {
        val paths = linkedSetOf<String>()
        var problem: Problem? = null
        for (root in roots) {
            val result = try {
                read(root)
            } catch (_: SecurityException) {
                Result(emptyList(), Problem.PERMISSION)
            } catch (_: Exception) {
                Result(emptyList(), Problem.UNAVAILABLE)
            }
            if (result.problem == Problem.UNAVAILABLE || result.problem == Problem.PERMISSION) {
                val prefix = root.trimEnd('/') + "/"
                paths.addAll(previous.filter { it.startsWith(prefix) })
                if (problem != Problem.PERMISSION) problem = result.problem
            } else {
                paths.addAll(result.paths)
                if (problem == null) problem = result.problem
            }
        }
        return Result(paths.toList(), problem)
    }
}
