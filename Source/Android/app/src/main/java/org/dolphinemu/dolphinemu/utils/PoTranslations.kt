// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import java.io.BufferedReader

/**
 * Minimal gettext PO reader for Dolphin's own translation catalogs (Languages/po).
 *
 * Only plain, finished entries are kept: no msgctxt (Qt disambiguation), no plural entries,
 * no fuzzy or empty translations. An entry is also dropped when its fmt ("{0}") or printf ("%s")
 * placeholders differ from the source text, because the native code formats translated strings
 * and a mismatched placeholder could otherwise make formatting fail.
 */
object PoTranslations {
    private val FMT_PLACEHOLDER = Regex("""\{[^{}]*\}""")
    private val PRINTF_PLACEHOLDER = Regex("""%(?:\d+\$)?[-+ #0]*\d*(?:\.\d+)?[a-zA-Z]""")

    private class Entry {
        var context: String? = null
        var id: String? = null
        var plural: String? = null
        var str: String? = null
        var fuzzy = false
        var current: String? = null

        val isEmpty get() = context == null && id == null && plural == null && str == null
    }

    @JvmStatic
    fun parse(reader: BufferedReader): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var entry = Entry()

        fun finish() {
            val id = entry.id
            val str = entry.str
            if (entry.context == null && entry.plural == null && !entry.fuzzy &&
                !id.isNullOrEmpty() && !str.isNullOrEmpty() && placeholdersMatch(id, str)
            ) {
                result[id] = str
            }
            entry = Entry()
        }

        fun append(field: String, value: String) {
            when (field) {
                "msgctxt" -> entry.context = (entry.context ?: "") + value
                "msgid" -> entry.id = (entry.id ?: "") + value
                "msgid_plural" -> entry.plural = (entry.plural ?: "") + value
                "msgstr" -> entry.str = (entry.str ?: "") + value
                // Other plural forms (msgstr[1], ...) are ignored.
            }
        }

        reader.forEachLine { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> if (!entry.isEmpty || entry.fuzzy) finish()
                line.startsWith("#,") -> {
                    if (entry.str != null) finish()
                    if (line.contains("fuzzy")) entry.fuzzy = true
                }
                line.startsWith("#") -> Unit // comments and obsolete (#~) entries
                line.startsWith("\"") -> entry.current?.let { append(it, unquote(line)) }
                else -> {
                    val space = line.indexOf(' ')
                    if (space > 0) {
                        var keyword = line.substring(0, space)
                        if (keyword == "msgstr[0]") keyword = "msgstr"
                        // A new entry starts without a blank line in between.
                        if ((keyword == "msgctxt" || keyword == "msgid") && entry.str != null) {
                            finish()
                        }
                        entry.current = keyword
                        append(keyword, unquote(line.substring(space + 1).trim()))
                    }
                }
            }
        }
        finish()
        return result
    }

    /** True when both strings contain the same fmt and printf placeholders (in any order). */
    @JvmStatic
    fun placeholdersMatch(source: String, translation: String): Boolean {
        fun tokens(s: String): List<String> {
            val withoutEscapes = s.replace("{{", "").replace("}}", "").replace("%%", "")
            return (FMT_PLACEHOLDER.findAll(withoutEscapes).map { it.value } +
                PRINTF_PLACEHOLDER.findAll(withoutEscapes).map { it.value }).sorted().toList()
        }
        return tokens(source) == tokens(translation)
    }

    private fun unquote(token: String): String {
        if (token.length < 2 || !token.startsWith("\"") || !token.endsWith("\"")) return ""
        val body = token.substring(1, token.length - 1)
        val out = StringBuilder(body.length)
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\' && i + 1 < body.length) {
                i++
                when (val e = body[i]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'r' -> out.append('\r')
                    else -> out.append(e) // \" \\ and anything else map to the character itself
                }
            } else {
                out.append(c)
            }
            i++
        }
        return out.toString()
    }
}
