// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.usb.UsbManager
import org.dolphinemu.dolphinemu.utils.ActivityTracker
import org.dolphinemu.dolphinemu.utils.AppLanguage
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.GCAdapter
import org.dolphinemu.dolphinemu.utils.NativeTranslations
import org.dolphinemu.dolphinemu.utils.WiimoteAdapter
import java.util.Locale

class DolphinApplication : Application() {
    private val activityTracker = ActivityTracker()

    // Haoke: language chosen from the system's primary language (see AppLanguage). The
    // application context's resources follow it, so strings loaded through getAppContext()
    // match the activities, also after the system language changes while the app is running.
    @Volatile
    private var language: Locale? = null

    @Volatile
    private var localizedResources: Resources? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        registerActivityLifecycleCallbacks(activityTracker)
        System.loadLibrary("main")
        NativeTranslations.apply(this, currentLanguage())

        val usbManager = getSystemService(USB_SERVICE) as UsbManager
        GCAdapter.manager = usbManager
        WiimoteAdapter.manager = usbManager

        if (DirectoryInitialization.shouldStart(applicationContext)) {
            DirectoryInitialization.start(applicationContext)
        }
    }

    override fun getResources(): Resources {
        localizedResources?.let { return it }
        val base = baseContext ?: return super.getResources()
        return base.createConfigurationContext(AppLanguage.overrideFor(currentLanguage()))
            .resources.also { localizedResources = it }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val updated = AppLanguage.current(baseContext)
        language = updated
        localizedResources = null
        NativeTranslations.apply(this, updated)
    }

    private fun currentLanguage(): Locale =
        language ?: AppLanguage.current(baseContext).also { language = it }

    companion object {
        @JvmStatic
        lateinit var instance: DolphinApplication
            private set

        @JvmStatic
        fun getAppContext(): Context = instance.applicationContext

        @JvmStatic
        fun getAppActivity(): Activity? = instance.activityTracker.currentActivity
    }
}
