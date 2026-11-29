// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    private val zh = AppLanguage.SIMPLIFIED_CHINESE
    private val en = AppLanguage.ENGLISH

    @Test
    fun anyChineseVariantSelectsSimplifiedChinese() {
        for (tag in listOf("zh", "zh-CN", "zh-SG", "zh-Hans", "zh-Hans-CN", "zh-Hant", "zh-TW",
            "zh-HK", "zh-MO", "zh-Hant-TW", "ZH-cn", "zh_TW")) {
            assertEquals(tag, zh, AppLanguage.selectForTag(tag))
        }
        assertEquals(zh, AppLanguage.select(Locale.TRADITIONAL_CHINESE))
    }

    @Test
    fun englishAndOtherLanguagesSelectEnglish() {
        for (tag in listOf("en", "en-US", "en-GB", "ja-JP", "ko-KR", "fr-FR", "de", "tr-TR", "yue-HK")) {
            assertEquals(tag, en, AppLanguage.selectForTag(tag))
        }
    }

    @Test
    fun unknownLanguageFallsBackToEnglish() {
        assertEquals(en, AppLanguage.select(null))
        assertEquals(en, AppLanguage.selectForTag(null))
        assertEquals(en, AppLanguage.selectForTag(""))
    }

    @Test
    fun onlyThePrimaryEntryOfTheSystemListCounts() {
        // systemPrimaryLocale() returns entry 0 of the system list; later entries never matter.
        val cases = mapOf(
            listOf("en-US", "zh-CN") to en,
            listOf("ja-JP", "zh-TW") to en,
            listOf("zh-TW", "en-US") to zh,
            listOf("zh-CN", "en-US") to zh,
        )
        for ((list, expected) in cases) {
            assertEquals(list.toString(), expected, AppLanguage.selectForTag(list.first()))
        }
    }
}
