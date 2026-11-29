// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PoTranslationsTest {
    private fun parse(text: String) = PoTranslations.parse(text.reader().buffered())

    @Test
    fun parsesPlainMultilineAndEscapedEntries() {
        val table = parse(
            """
            msgid ""
            msgstr ""
            "Project-Id-Version: Dolphin Emulator\n"

            #: Source/Core/Common/MsgHandler.cpp:57
            msgid "Information"
            msgstr "信息"

            msgid ""
            "Line one\n"
            "Line \"two\""
            msgstr ""
            "第一行\n"
            "第\"二\"行"
            msgid "Next entry without blank line"
            msgstr "下一条"
            """.trimIndent()
        )
        assertEquals("信息", table["Information"])
        assertEquals("第一行\n第\"二\"行", table["Line one\nLine \"two\""])
        assertEquals("下一条", table["Next entry without blank line"])
        assertNull("header must be skipped", table[""])
    }

    @Test
    fun skipsFuzzyContextPluralEmptyAndObsoleteEntries() {
        val table = parse(
            """
            #, fuzzy
            msgid "Fuzzy"
            msgstr "模糊"

            msgctxt "Button"
            msgid "Context"
            msgstr "上下文"

            msgid "%n file"
            msgid_plural "%n files"
            msgstr[0] "%n 个文件"

            msgid "Untranslated"
            msgstr ""

            #~ msgid "Old"
            #~ msgstr "旧"

            #, c-format
            msgid "Kept"
            msgstr "保留"
            """.trimIndent()
        )
        assertEquals(mapOf("Kept" to "保留"), table)
    }

    @Test
    fun dropsTranslationsWithMismatchedPlaceholders() {
        assertTrue(PoTranslations.placeholdersMatch("Failed to open {0}: {1}", "无法打开 {0}：{1}"))
        assertTrue(PoTranslations.placeholdersMatch("{1} of {0}", "{0} 中的 {1}"))
        assertTrue(PoTranslations.placeholdersMatch("%s at %d%%", "%d%% 处的 %s"))
        assertFalse(PoTranslations.placeholdersMatch("Failed to open {0}", "无法打开"))
        assertFalse(PoTranslations.placeholdersMatch("Slot {0}", "插槽 {1}"))
        assertFalse(PoTranslations.placeholdersMatch("%s", "%d"))
        val table = parse("msgid \"Size {0}\"\nmsgstr \"大小 {1}\"\n")
        assertTrue(table.isEmpty())
    }

    @Test
    fun officialSimplifiedChineseCatalogLoads() {
        // Unit tests run from Source/Android/app; the catalog is the one copied into the APK assets.
        val catalog = File("../../../Languages/po/zh_CN.po")
        assertTrue(catalog.absolutePath, catalog.isFile)
        val table = catalog.bufferedReader(Charsets.UTF_8).use { PoTranslations.parse(it) }
        assertTrue("entries: ${table.size}", table.size > 2500)
        assertEquals("信息", table["Information"])
        assertEquals("按键", table["Buttons"])
        assertEquals("JIT 未激活", table["JIT is not active"])
        for ((source, translation) in table) {
            assertTrue(source, PoTranslations.placeholdersMatch(source, translation))
        }
    }
}
