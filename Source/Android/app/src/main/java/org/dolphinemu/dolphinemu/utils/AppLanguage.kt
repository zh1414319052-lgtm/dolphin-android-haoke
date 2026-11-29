// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Haoke build: the UI language follows only the FIRST entry of the system language list.
 *
 * - Any Chinese variant (zh, zh-CN, zh-TW, zh-Hant-HK, ...) -> Simplified Chinese.
 * - English, any other language, or an unknown system language -> English.
 *
 * Android's own resource matching would walk the whole list (e.g. [ja-JP, zh-CN] would pick
 * Chinese, [zh-TW] would miss the Simplified resources), so every Activity and the Application
 * apply the locale chosen here instead. Nothing is persisted: the choice is recomputed on every
 * launch and whenever the system configuration changes.
 */
object AppLanguage {
    @JvmField
    val SIMPLIFIED_CHINESE: Locale = Locale.SIMPLIFIED_CHINESE

    @JvmField
    val ENGLISH: Locale = Locale.ENGLISH

    /** Maps the system's primary locale to the language the app should display. */
    @JvmStatic
    fun select(primary: Locale?): Locale =
        if (primary != null && primary.language.equals("zh", ignoreCase = true)) {
            SIMPLIFIED_CHINESE
        } else {
            ENGLISH
        }

    /** Same as [select] for a BCP-47 tag such as "zh-Hant-TW" or "en-US"; blank means unknown. */
    @JvmStatic
    fun selectForTag(tag: String?): Locale =
        select(if (tag.isNullOrBlank()) null else Locale.forLanguageTag(tag.replace('_', '-')))

    /**
     * The first entry of the system language list. Uses LocaleManager on Android 13+ because it is
     * not affected by per-app language settings; older versions use the process default list,
     * which the framework keeps equal to the system list.
     */
    @JvmStatic
    fun systemPrimaryLocale(context: Context): Locale? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val locales = context.getSystemService(LocaleManager::class.java)?.systemLocales
                if (locales != null && !locales.isEmpty) return locales[0]
            } catch (e: RuntimeException) {
                // Fall back to the process default list below.
            }
        }
        val locales = LocaleList.getDefault()
        return if (locales.isEmpty) null else locales[0]
    }

    @JvmStatic
    fun current(context: Context): Locale = select(systemPrimaryLocale(context))

    /** A configuration override that only changes the locale; everything else stays inherited. */
    @JvmStatic
    fun overrideFor(locale: Locale): Configuration {
        val override = Configuration()
        override.setLocales(LocaleList(locale))
        return override
    }

    /** Wraps a base context (Activity.attachBaseContext) so its resources use the chosen language. */
    @JvmStatic
    fun wrap(base: Context): Context = base.createConfigurationContext(overrideFor(current(base)))
}
