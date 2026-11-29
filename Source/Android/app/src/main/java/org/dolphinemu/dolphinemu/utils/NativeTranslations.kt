// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.util.Log
import org.dolphinemu.dolphinemu.NativeLibrary
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Haoke build: gives the native core (controller names, error dialogs, on-screen messages, ...)
 * the same language as the Android UI. Chinese uses Dolphin's official Simplified Chinese catalog
 * (Languages/po/zh_CN.po, copied into the APK assets at build time); English clears the table so
 * the original strings are shown.
 */
object NativeTranslations {
    private const val TAG = "NativeTranslations"
    private const val ZH_CATALOG = "Languages/zh_CN.po"

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NativeTranslations").apply { isDaemon = true }
    }

    @Volatile
    private var requested: Locale? = null

    @JvmStatic
    fun apply(context: Context, locale: Locale) {
        if (locale == requested) return
        requested = locale
        // Game list titles switch immediately; the string table loads in the background.
        NativeLibrary.SetChineseGameTitles(locale == AppLanguage.SIMPLIFIED_CHINESE)
        val appContext = context.applicationContext
        // Tasks run in order on one thread; a superseded request is skipped.
        executor.execute {
            if (locale != requested) return@execute
            val table = if (locale == AppLanguage.SIMPLIFIED_CHINESE) load(appContext) else emptyMap()
            if (locale != requested) return@execute
            NativeLibrary.SetTranslations(table.keys.toTypedArray(), table.values.toTypedArray())
        }
    }

    private fun load(context: Context): Map<String, String> = try {
        context.assets.open(ZH_CATALOG).bufferedReader(Charsets.UTF_8).use { PoTranslations.parse(it) }
    } catch (e: IOException) {
        Log.e(TAG, "Unable to read $ZH_CATALOG; native strings stay in English", e)
        emptyMap()
    }
}
