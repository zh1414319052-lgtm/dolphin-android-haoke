// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.activities

import android.content.ContentValues
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.SparseIntArray
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.ActivityEmulationBinding
import org.dolphinemu.dolphinemu.databinding.DialogInputAdjustBinding
import org.dolphinemu.dolphinemu.databinding.DialogNfcFiguresManagerBinding
import org.dolphinemu.dolphinemu.features.infinitybase.InfinityConfig
import org.dolphinemu.dolphinemu.features.infinitybase.model.Figure
import org.dolphinemu.dolphinemu.features.infinitybase.ui.FigureSlot
import org.dolphinemu.dolphinemu.features.infinitybase.ui.FigureSlotAdapter
import org.dolphinemu.dolphinemu.features.input.model.ControllerInterface
import org.dolphinemu.dolphinemu.features.input.model.DolphinSensorEventListener
import org.dolphinemu.dolphinemu.features.input.model.InputMappingBooleanSetting
import org.dolphinemu.dolphinemu.features.input.model.InputMappingIntSetting
import org.dolphinemu.dolphinemu.features.input.model.InputOverrider
import org.dolphinemu.dolphinemu.features.input.model.controlleremu.ControlGroup
import org.dolphinemu.dolphinemu.features.input.model.controlleremu.EmulatedController
import org.dolphinemu.dolphinemu.features.settings.model.AchievementModel
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.features.settings.model.FloatSetting
import org.dolphinemu.dolphinemu.utils.ContentHandler
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.features.settings.model.Settings
import org.dolphinemu.dolphinemu.features.settings.model.StringSetting
import org.dolphinemu.dolphinemu.features.settings.ui.MenuTag
import org.dolphinemu.dolphinemu.features.settings.ui.SettingsActivity
import org.dolphinemu.dolphinemu.features.skylanders.SkylanderConfig
import org.dolphinemu.dolphinemu.features.skylanders.model.Skylander
import org.dolphinemu.dolphinemu.features.skylanders.ui.SkylanderSlot
import org.dolphinemu.dolphinemu.features.skylanders.ui.SkylanderSlotAdapter
import org.dolphinemu.dolphinemu.fragments.EmulationFragment
import org.dolphinemu.dolphinemu.fragments.MenuFragment
import org.dolphinemu.dolphinemu.fragments.SaveLoadStateFragment
import org.dolphinemu.dolphinemu.fragments.SaveLoadStateFragment.SaveOrLoad
import org.dolphinemu.dolphinemu.overlay.InputOverlay
import org.dolphinemu.dolphinemu.overlay.InputOverlayPointer
import org.dolphinemu.dolphinemu.ui.main.MainPresenter
import org.dolphinemu.dolphinemu.ui.main.ThemeProvider
import org.dolphinemu.dolphinemu.utils.AfterDirectoryInitializationRunner
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.FileBrowserHelper
import org.dolphinemu.dolphinemu.dialogs.HaokeHotkeysDialog
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.Log
import org.dolphinemu.dolphinemu.utils.RateLimiter
import org.dolphinemu.dolphinemu.utils.ThemeHelper
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import android.content.Context
import org.dolphinemu.dolphinemu.utils.AppLanguage

class EmulationActivity : AppCompatActivity(), ThemeProvider {
    // Haoke: show the language chosen from the system primary language (see AppLanguage).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    private var emulationFragment: EmulationFragment? = null

    private lateinit var settings: Settings

    override var themeId = 0

    private var menuVisible = false

    var isActivityRecreated = false
    private var paths: Array<String>? = null
    private var riivolution = false
    private var launchSystemMenu = false
    private var initialSavestatePath: String? = null
    private var menuToastShown = false
    private val speedOverride = org.dolphinemu.dolphinemu.utils.HaokeSpeedOverride()
    private val fastForwardEnabled get() = speedOverride.enabled
    private var gamepadAutoHiddenToastShown = false
    private val shakeResetHandler = Handler(Looper.getMainLooper())
    internal val motionInputs = org.dolphinemu.dolphinemu.overlay.HaokeMotionInputs { port, control, value ->
        if (value == null) InputOverrider.clearControlState(port, control)
        else InputOverrider.setControlState(port, control, value)
    }
    private var wiiShakePressedDown = false
    private var wiiShakeStartedAtMs = 0L
    private var wiiShakeActiveControllerIndex = -1
    private var haokeRegisteredShakeOverriderIndex = -1
    private val hotkeyMatcher = HaokeHotkeyManager.RuntimeMatcher()
    private var lastQuickStateActionMs = 0L
    private var quickStateToast: Toast? = null

    private var skylanderData = Skylander(-1, -1, "Slot")
    private var infinityFigureData = Figure(-1, "Position")
    private var skylanderSlot = -1
    private var infinityPosition = -1
    private lateinit var skylandersBinding: DialogNfcFiguresManagerBinding
    private lateinit var infinityBinding: DialogNfcFiguresManagerBinding

    private lateinit var binding: ActivityEmulationBinding

    private val refreshInputOverlayRateLimiter = RateLimiter(Handler(Looper.getMainLooper()), 100) {
        emulationFragment?.refreshInputOverlay()
    }

    private val requestChangeDisc = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }
            NativeLibrary.ChangeDisc(uri.toString())
        }
    }

    val requestSkylanderFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val slot = SkylanderConfig.loadSkylander(
                skylanderSlots[skylanderSlot].portalSlot,
                uri.toString()
            )
            if (slot != null && slot.first != null && slot.second != null) {
                clearSkylander(skylanderSlot)
                skylanderSlots[skylanderSlot].portalSlot = slot.first!!
                skylanderSlots[skylanderSlot].label = slot.second!!
                skylandersBinding.figureManager.adapter?.notifyItemChanged(skylanderSlot)
            } else {
                Toast.makeText(this, R.string.skylander_load_failed, Toast.LENGTH_SHORT).show()
            }
            skylanderSlot = -1
            skylanderData = Skylander.BLANK_SKYLANDER
        }
    }

    val requestCreateSkylander = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        if (uri != null) {
            if (skylanderData.id != -1 && skylanderData.variant != -1) {
                val slot = SkylanderConfig.createSkylander(
                    skylanderData.id,
                    skylanderData.variant,
                    uri.toString(),
                    skylanderSlots[skylanderSlot].portalSlot
                )
                if (slot.first != -1) {
                    clearSkylander(skylanderSlot)
                    skylanderSlots[skylanderSlot].portalSlot = slot.first
                    skylanderSlots[skylanderSlot].label = slot.second
                    skylandersBinding.figureManager.adapter?.notifyItemChanged(skylanderSlot)
                }
                skylanderSlot = -1
                skylanderData = Skylander.BLANK_SKYLANDER
            }
        }
    }

    val requestInfinityFigureFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val label = InfinityConfig.loadFigure(infinityPosition, uri.toString())
            if (label != null && label != "Unknown Figure") {
                clearInfinityFigure(infinityPosition)
                infinityFigures[infinityPosition].label = label
                infinityBinding.figureManager.adapter?.notifyItemChanged(infinityPosition)
                infinityPosition = -1
                infinityFigureData = Figure.BLANK_FIGURE
            } else {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.incompatible_figure_selected)
                    .setMessage(R.string.select_compatible_figure)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    val requestCreateInfinityFigure = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        if (uri != null) {
            if (infinityFigureData.number != -1L) {
                val label = InfinityConfig.createFigure(
                    infinityFigureData.number,
                    uri.toString(),
                    infinityPosition
                )
                clearInfinityFigure(infinityPosition)
                infinityFigures[infinityPosition].label = label!!
                infinityBinding.figureManager.adapter?.notifyItemChanged(infinityPosition)
                infinityPosition = -1
                infinityFigureData = Figure.BLANK_FIGURE
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.setTheme(this)

        super.onCreate(savedInstanceState)

        MainPresenter.skipRescanningLibrary()

        if (savedInstanceState == null) {
            // Get params we were passed
            paths = intent.getStringArrayExtra(EXTRA_SELECTED_GAMES)
            riivolution = intent.getBooleanExtra(EXTRA_RIIVOLUTION, false)
            launchSystemMenu = intent.getBooleanExtra(EXTRA_SYSTEM_MENU, false)
            initialSavestatePath = intent.getStringExtra(EXTRA_INITIAL_SAVESTATE)
            hasUserPausedEmulation =
                intent.getBooleanExtra(EXTRA_USER_PAUSED_EMULATION, false)
            menuToastShown = false
            isActivityRecreated = false
        } else {
            isActivityRecreated = true
            restoreState(savedInstanceState)
        }

        settings = Settings()
        settings.loadSettings()
        reloadHotkeys()

        // Set these options now so that the SurfaceView the game renders into is the right size.
        enableFullscreenImmersive()

        binding = ActivityEmulationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setInsets()
        supportFragmentManager.addOnBackStackChangedListener { updateStatePanes() }
        updateStatePanes()

        // Find or create the EmulationFragment
        emulationFragment = supportFragmentManager
            .findFragmentById(R.id.frame_emulation_fragment) as EmulationFragment?
        if (emulationFragment == null) {
            emulationFragment = EmulationFragment.newInstance(
                paths,
                riivolution,
                launchSystemMenu,
                initialSavestatePath
            )
            supportFragmentManager.beginTransaction()
                .add(R.id.frame_emulation_fragment, emulationFragment!!)
                .commit()
        }

        if (NativeLibrary.IsGameMetadataValid())
            title = NativeLibrary.GetCurrentTitleDescription()

        if (skylanderSlots.isEmpty()) {
            for (i in 0..7) {
                skylanderSlots.add(SkylanderSlot(getString(R.string.skylander_slot, i + 1), i))
            }
        }

        if (infinityFigures.isEmpty()) {
            infinityFigures.apply {
                add(FigureSlot(getString(R.string.infinity_hexagon_label), 0))
                add(FigureSlot(getString(R.string.infinity_power_hex_two_label), 1))
                add(FigureSlot(getString(R.string.infinity_power_hex_three_label), 2))
                add(FigureSlot(getString(R.string.infinity_p1_label), 3))
                add(FigureSlot(getString(R.string.infinity_p1a1_label), 4))
                add(FigureSlot(getString(R.string.infinity_p1a2_label), 5))
                add(FigureSlot(getString(R.string.infinity_p2_label), 6))
                add(FigureSlot(getString(R.string.infinity_p2a1_label), 7))
                add(FigureSlot(getString(R.string.infinity_p2a2_label), 8))
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Never enqueue a second save on a CPU thread already shutting down.
        if (!isChangingConfigurations && !isFinishing && !exiting && stateWrite?.isActive != true &&
            NativeLibrary.IsRunning() && !NativeLibrary.IsNetPlayRunning() &&
            !NativeLibrary.IsShowingAlertMessage() && !AchievementModel.isHardcoreModeActive()
        ) {
            emulationFragment?.saveTemporaryState()
        }

        outState.apply {
            putStringArray(EXTRA_SELECTED_GAMES, paths)
            putBoolean(EXTRA_USER_PAUSED_EMULATION, hasUserPausedEmulation)
            putBoolean(EXTRA_MENU_TOAST_SHOWN, menuToastShown)
            putInt(EXTRA_SKYLANDER_SLOT, skylanderSlot)
            putInt(EXTRA_SKYLANDER_ID, skylanderData.id)
            putInt(EXTRA_SKYLANDER_VAR, skylanderData.variant)
            putString(EXTRA_SKYLANDER_NAME, skylanderData.name)
            putInt(EXTRA_INFINITY_POSITION, infinityPosition)
            putLong(EXTRA_INFINITY_NUM, infinityFigureData.number)
            putString(EXTRA_INFINITY_NAME, infinityFigureData.name)
        }
        super.onSaveInstanceState(outState)
    }

    fun restoreState(savedInstanceState: Bundle) {
        savedInstanceState.apply {
            paths = getStringArray(EXTRA_SELECTED_GAMES)
            hasUserPausedEmulation = getBoolean(EXTRA_USER_PAUSED_EMULATION)
            menuToastShown = savedInstanceState.getBoolean(EXTRA_MENU_TOAST_SHOWN)
            skylanderSlot = savedInstanceState.getInt(EXTRA_SKYLANDER_SLOT)
            skylanderData = Skylander(
                savedInstanceState.getInt(EXTRA_SKYLANDER_ID),
                savedInstanceState.getInt(EXTRA_SKYLANDER_VAR),
                savedInstanceState.getString(EXTRA_SKYLANDER_NAME)!!
            )
            infinityPosition = savedInstanceState.getInt(EXTRA_INFINITY_POSITION)
            infinityFigureData = Figure(
                savedInstanceState.getLong(EXTRA_INFINITY_NUM),
                savedInstanceState.getString(EXTRA_INFINITY_NAME)!!
            )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (hasFocus) {
            enableFullscreenImmersive()
        } else {
            hotkeyMatcher.reset()
            cancelMotion()
            emulationFragment?.cancelOverlayTouches()
        }
    }

    internal fun cancelMotion() {
        releaseWiiShakeImmediate()
        motionInputs.cancelTouches()
    }

    override fun onResume() {
        ThemeHelper.setCorrectTheme(this)

        super.onResume()
        reloadHotkeys()
        hotkeyMatcher.reset()

        // If the whole app process was recreated, directory initialization might not be done yet.
        // If that's the case, we can't read settings, so skip reading the settings for now and do
        // it once onTitleChanged runs instead.
        if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            updateDisplaySettings();
        } else {
            // If the process was recreated and DolphinApplication.onStart didn't think it should
            // start directory initialization, we have to start it, otherwise emulation will never
            // start. Technically it would be nicer to ask the user for write permission first,
            // but because this problem can only happen in very convoluted situations, this code is
            // going to get essentially no testing, so let's go with the simplest possible fix.
            DirectoryInitialization.start(this);
        }

        DolphinSensorEventListener.setDeviceRotation(windowManager.defaultDisplay.rotation)
    }

    override fun onPause() {
        restoreOriginalSpeed()
        releaseWiiShakeImmediate()
        hotkeyMatcher.reset()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        settings.saveSettings()
    }

    fun onTitleChanged() {
        if (!menuToastShown) {
            // The reason why this doesn't run earlier is because we want to be sure the boot succeeded.
            Toast.makeText(this, R.string.emulation_menu_help, Toast.LENGTH_LONG).show()
            menuToastShown = true
        }

        try {
            title = NativeLibrary.GetCurrentTitleDescription()

            val gameId = getCurrentGameIdOrFallback()
            if (gameId.isNotBlank()) {
                HaokeLibraryStore.recordLastPlayed(this, gameId, paths?.firstOrNull())
                if (NativeLibrary.IsEmulatingWii()) {
                    val savedPreset = HaokeLibraryStore.getWiiPresetForGame(this, gameId)
                    if (savedPreset != HaokeLibraryStore.WiiControlPreset.CUSTOM) {
                        applyWiiControlPreset(savedPreset, persist = false, showToast = false)
                    }
                }
            }

            emulationFragment?.refreshInputOverlay()

            updateDisplaySettings()
        } catch (_: IllegalStateException) {
            // Most likely the core delivered an onTitleChanged while emulation was shutting down.
            // Let's just ignore it, since we're about to shut down anyway.
        }
    }

    override fun onDestroy() {
        releaseWiiShakeImmediate()
        if (haokeRegisteredShakeOverriderIndex in 0..3) {
            try {
                InputOverrider.unregisterWii(haokeRegisteredShakeOverriderIndex)
            } catch (_: Throwable) {
            }
            haokeRegisteredShakeOverriderIndex = -1
        }
        hotkeyMatcher.reset()
        quickStateToast?.cancel()
        quickStateToast = null
        stateDialog?.dismiss()
        restoreOriginalSpeed()
        super.onDestroy()
        settings.close()
    }

    override fun onBackPressed() {
        if (!closeSubmenu()) {
            toggleMenu()
        }
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            stopEmulationWithAutoSave()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    private fun enableFullscreenImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun updateDisplaySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes

            attributes.layoutInDisplayCutoutMode =
                if (BooleanSetting.MAIN_EXPAND_TO_CUTOUT_AREA.boolean) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
                }

            window.attributes = attributes
        }

        requestedOrientation = IntSetting.MAIN_EMULATION_ORIENTATION.int
    }

    private fun closeSubmenu(): Boolean =
        supportFragmentManager.popBackStackImmediate(
            BACKSTACK_NAME_SUBMENU,
            FragmentManager.POP_BACK_STACK_INCLUSIVE
        )

    private fun closeMenu(): Boolean {
        menuVisible = false
        return supportFragmentManager.popBackStackImmediate(
            BACKSTACK_NAME_MENU,
            FragmentManager.POP_BACK_STACK_INCLUSIVE
        )
    }

    private fun toggleMenu() {
        if (!closeMenu()) {
            // Removing the menu failed, so that means it wasn't visible. Add it.
            val fragment: Fragment = MenuFragment.newInstance()
            supportFragmentManager.beginTransaction()
                .setCustomAnimations(
                    R.animator.menu_slide_in_from_start,
                    R.animator.menu_slide_out_to_start,
                    R.animator.menu_slide_in_from_start,
                    R.animator.menu_slide_out_to_start
                )
                .add(R.id.frame_menu, fragment)
                .addToBackStack(BACKSTACK_NAME_MENU)
                .commit()
            menuVisible = true
        }
    }

    private fun setInsets() =
        ViewCompat.setOnApplyWindowInsetsListener(binding.frameMenu) { v: View, windowInsets: WindowInsetsCompat ->
            val cutInsets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val mlpMenu = v.layoutParams as MarginLayoutParams
            val menuWidth = resources.getDimensionPixelSize(R.dimen.menu_width)
            if (ViewCompat.getLayoutDirection(v) == ViewCompat.LAYOUT_DIRECTION_LTR) {
                mlpMenu.width = cutInsets.left + menuWidth
            } else {
                mlpMenu.width = cutInsets.right + menuWidth
            }
            v.layoutParams = mlpMenu
            NativeLibrary.SetObscuredPixelsTop(cutInsets.top)
            NativeLibrary.SetObscuredPixelsLeft(cutInsets.left)
            windowInsets
        }

    fun showOverlayControlsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val menu = popup.menu
        val wii = NativeLibrary.IsEmulatingWii()
        val id = if (wii) R.menu.menu_overlay_controls_wii else R.menu.menu_overlay_controls_gc
        popup.menuInflater.inflate(id, menu)

        // Populate the switch value for joystick center on touch
        menu.findItem(R.id.menu_emulation_joystick_rel_center).isChecked =
            BooleanSetting.MAIN_JOYSTICK_REL_CENTER.boolean
        menu.findItem(R.id.menu_haoke_quick_save_overlay)?.isChecked =
            HaokeLibraryStore.isQuickSaveOverlayEnabled(this)
        menu.findItem(R.id.menu_haoke_quick_speed_overlay)?.isChecked =
            HaokeLibraryStore.isQuickSpeedOverlayEnabled(this)
        menu.findItem(R.id.menu_haoke_touch_haptic)?.isChecked =
            HaokeLibraryStore.isTouchHapticEnabled(this)
        menu.findItem(R.id.menu_haoke_auto_hide_gamepad)?.isChecked =
            HaokeLibraryStore.isAutoHideOverlayOnGamepadEnabled(this)
        if (wii) {
            menu.findItem(R.id.menu_emulation_ir_recenter).isChecked =
                BooleanSetting.MAIN_IR_ALWAYS_RECENTER.boolean
            menu.findItem(R.id.menu_haoke_wii_shake_shortcut)?.isChecked =
                HaokeLibraryStore.isShakeShortcutEnabled(this)
        }
        popup.setOnMenuItemClickListener { item: MenuItem -> onOptionsItemSelected(item) }
        popup.show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.menu_haoke_probe) {
            org.dolphinemu.dolphinemu.dialogs.HaokeInputTest.show(this)
            return true
        }
        if (item.itemId == R.id.menu_haoke_motion_keys) {
            emulationFragment?.chooseMotionKeys()
            return true
        }
        val action = buttonsActionsMap[item.itemId, -1]
        if (action >= 0) {
            if (item.isCheckable) {
                // Need to pass a reference to the item to set the switch state, since it is not done automatically
                handleCheckableMenuAction(action, item)
            } else {
                handleMenuAction(action)
            }
        }
        return true
    }

    private fun handleCheckableMenuAction(menuAction: Int, item: MenuItem) {
        when (menuAction) {
            MENU_ACTION_JOYSTICK_REL_CENTER -> {
                item.isChecked = !item.isChecked
                toggleJoystickRelCenter(item.isChecked)
            }

            MENU_SET_IR_RECENTER -> {
                item.isChecked = !item.isChecked
                toggleRecenter(item.isChecked)
            }

            MENU_ACTION_HAOKE_TOUCH_HAPTIC -> {
                item.isChecked = !item.isChecked
                HaokeLibraryStore.setTouchHapticEnabled(this, item.isChecked)
            }

            MENU_ACTION_HAOKE_AUTO_HIDE_GAMEPAD -> {
                item.isChecked = !item.isChecked
                HaokeLibraryStore.setAutoHideOverlayOnGamepadEnabled(this, item.isChecked)
            }

            MENU_ACTION_HAOKE_WII_SHAKE_SHORTCUT -> {
                item.isChecked = !item.isChecked
                HaokeLibraryStore.setShakeShortcutEnabled(this, item.isChecked)
                emulationFragment?.updateHaokeOverlaysVisibility()
            }

            MENU_ACTION_HAOKE_QUICK_SAVE_OVERLAY -> {
                item.isChecked = !item.isChecked
                HaokeLibraryStore.setQuickSaveOverlayEnabled(this, item.isChecked)
                if (item.isChecked) statesAvailable()
                emulationFragment?.updateHaokeOverlaysVisibility()
            }

            MENU_ACTION_HAOKE_QUICK_SPEED_OVERLAY -> {
                item.isChecked = !item.isChecked
                HaokeLibraryStore.setQuickSpeedOverlayEnabled(this, item.isChecked)
                emulationFragment?.updateHaokeOverlaysVisibility()
            }
        }
    }

    fun handleMenuAction(menuAction: Int) {
        when (menuAction) {
            MENU_ACTION_EDIT_CONTROLS_PLACEMENT -> editControlsPlacement()
            MENU_ACTION_RESET_OVERLAY -> resetOverlay()
            MENU_ACTION_TOGGLE_CONTROLS -> toggleControls()
            MENU_ACTION_LATCHING_CONTROLS -> latchingControls()
            MENU_ACTION_ADJUST_SCALE -> adjustScale()
            MENU_ACTION_CHOOSE_CONTROLLER -> chooseController()
            MENU_ACTION_REFRESH_WIIMOTES -> NativeLibrary.RefreshWiimotes()
            MENU_ACTION_PAUSE_EMULATION -> {
                hasUserPausedEmulation = true
                NativeLibrary.PauseEmulation(false)
            }

            MENU_ACTION_UNPAUSE_EMULATION -> {
                hasUserPausedEmulation = false
                NativeLibrary.UnPauseEmulation()
            }

            MENU_ACTION_TAKE_SCREENSHOT -> takeGalleryScreenshot()
            MENU_ACTION_QUICK_SAVE -> performQuickSave(fromShortcut = false)
            MENU_ACTION_QUICK_LOAD -> performQuickLoad(fromShortcut = false)
            MENU_ACTION_SAVE_ROOT -> showSubMenu(SaveOrLoad.SAVE)
            MENU_ACTION_LOAD_ROOT -> showSubMenu(SaveOrLoad.LOAD)
            in MENU_ACTION_SAVE_SLOT1..MENU_ACTION_SAVE_SLOT6 ->
                requestState(menuAction - MENU_ACTION_SAVE_SLOT1, save = true)
            in MENU_ACTION_LOAD_SLOT1..MENU_ACTION_LOAD_SLOT6 ->
                requestState(menuAction - MENU_ACTION_LOAD_SLOT1, save = false)
            MENU_ACTION_CHANGE_DISC -> requestChangeDisc.launch(arrayOf("*/*"))

            MENU_SET_IR_MODE -> setIRMode()
            MENU_ACTION_CHOOSE_DOUBLETAP -> chooseDoubleTapButton()
            MENU_ACTION_SETTINGS -> SettingsActivity.launch(this, MenuTag.SETTINGS)
            MENU_ACTION_SKYLANDERS -> showSkylanderPortalSettings()
            MENU_ACTION_INFINITY_BASE -> showInfinityBaseSettings()
            MENU_ACTION_HAOKE_WII_PRESETS -> showWiiPresetDialog()
            MENU_ACTION_HAOKE_HOTKEYS -> showHotkeysDialog()
            MENU_ACTION_EXIT -> stopEmulationWithAutoSave()
        }
    }

    private fun toggleJoystickRelCenter(state: Boolean) {
        BooleanSetting.MAIN_JOYSTICK_REL_CENTER.setBoolean(settings, state)
    }

    private fun toggleRecenter(state: Boolean) {
        BooleanSetting.MAIN_IR_ALWAYS_RECENTER.setBoolean(settings, state)
        emulationFragment?.refreshOverlayPointer()
    }

    private fun editControlsPlacement() {
        if (emulationFragment!!.isConfiguringControls) {
            emulationFragment?.stopConfiguringControls()
        } else {
            closeSubmenu()
            closeMenu()
            emulationFragment?.startConfiguringControls()
        }
    }

    // Gets button presses
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (hotkeyMatcher.hasAnyBinding()) {
            val match = when (event.action) {
                KeyEvent.ACTION_DOWN -> hotkeyMatcher.onKeyDown(
                    event.keyCode,
                    event.repeatCount,
                    menuVisible
                )
                KeyEvent.ACTION_UP -> hotkeyMatcher.onKeyUp(event.keyCode)
                else -> HaokeHotkeyManager.KeyMatchResult()
            }
            match.triggeredAction?.let { action ->
                executeHotkeyAction(action)
                return true
            }
            if (match.consumed) {
                return true
            }
        }
        if (!menuVisible) {
            maybeAutoHideOverlayForGamepad(event.device)
            if (ControllerInterface.dispatchKeyEvent(event)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun reloadHotkeys() {
        hotkeyMatcher.updateBindings(HaokeHotkeyManager.getAllBindings(this))
    }

    fun showHotkeysDialog() {
        hotkeyMatcher.reset()
        HaokeHotkeysDialog.show(this) {
            reloadHotkeys()
            if (fastForwardEnabled) applyTemporarySpeed(HaokeLibraryStore.getFastForwardSpeed(this))
            emulationFragment?.updateHaokeOverlaysVisibility()
        }
    }

    private fun executeHotkeyAction(action: HaokeHotkeyManager.HotkeyAction) {
        when (action) {
            HaokeHotkeyManager.HotkeyAction.QUICK_SAVE -> performQuickSave(fromShortcut = true)
            HaokeHotkeyManager.HotkeyAction.QUICK_LOAD -> performQuickLoad(fromShortcut = true)
            HaokeHotkeyManager.HotkeyAction.TOGGLE_FAST_FORWARD -> toggleFastForward()
            HaokeHotkeyManager.HotkeyAction.WII_SHAKE -> triggerWiiShakePulse()
            HaokeHotkeyManager.HotkeyAction.TAKE_SCREENSHOT -> takeGalleryScreenshot()
            HaokeHotkeyManager.HotkeyAction.TOGGLE_MENU -> {
                if (!closeSubmenu()) {
                    toggleMenu()
                }
            }
        }
    }

    private fun showQuickStateToast(message: String) {
        quickStateToast?.cancel()
        quickStateToast = Toast.makeText(this, message, Toast.LENGTH_SHORT)
        quickStateToast?.show()
    }

    private var stateWrite: kotlinx.coroutines.Job? = null
    private var stateDialog: androidx.appcompat.app.AlertDialog? = null
    private var exiting = false

    private fun statesAvailable(): Boolean {
        if (!NativeLibrary.IsRunning()) return false
        val reason = when {
            !BooleanSetting.MAIN_ENABLE_SAVESTATES.boolean -> R.string.haoke_toast_savestates_disabled
            AchievementModel.isHardcoreModeActive() || NativeLibrary.IsNetPlayRunning() ->
                R.string.haoke_state_game_blocked
            else -> return true
        }
        showQuickStateToast(getString(reason))
        return false
    }

    fun performQuickSave(fromShortcut: Boolean, held: Boolean = false) =
        quickState(save = true, fromShortcut, held)

    fun performQuickLoad(fromShortcut: Boolean, held: Boolean = false) =
        quickState(save = false, fromShortcut, held)

    private fun quickState(save: Boolean, fromShortcut: Boolean, held: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (fromShortcut && now - lastQuickStateActionMs < 350L) return
        lastQuickStateActionMs = now
        requestState(HaokeLibraryStore.getQuickStateSlot(this), save, held)
    }

    /** Negative slot denotes the exit save, which has its own file on both platforms. */
    fun requestState(slot: Int, save: Boolean, held: Boolean = false, refreshed: () -> Unit = {}) {
        if (exiting || isFinishing || stateDialog?.isShowing == true || !statesAvailable()) return
        if (stateWrite?.isActive == true) {
            showQuickStateToast(getString(R.string.haoke_state_busy))
            return
        }
        val userDir = DirectoryInitialization.getUserDirectory().orEmpty()
        val gameId = getCurrentGameIdOrFallback()
        val auto = slot < 0
        if (auto && (save || gameId.isBlank() || userDir.isBlank())) return
        val autoFile = if (auto) HaokeLibraryStore.getAutoSaveFile(userDir, gameId) else null
        val stamp = autoFile?.lastModified() ?: NativeLibrary.GetUnixTimeOfStateSlot(slot)
        val label = if (auto) getString(R.string.haoke_state_auto_label)
            else HaokeHotkeysDialog.formatQuickSlotLabel(this, slot)
        if (!save && (stamp <= 0 || autoFile?.length() == 0L)) {
            showQuickStateToast(getString(R.string.haoke_toast_quick_load_empty, label))
            return
        }
        fun runAction() {
            if (exiting || !statesAvailable() || gameId != getCurrentGameIdOrFallback()) return
            if (save) {
                stateWrite = lifecycleScope.launch {
                    if (saveAndCapture(slot, userDir, gameId, stamp)) {
                        showQuickStateToast(getString(R.string.haoke_state_saved, label))
                        refreshed()
                    } else {
                        showQuickStateToast(getString(R.string.haoke_state_failed))
                    }
                }
            } else {
                if (autoFile != null) NativeLibrary.LoadStateAs(autoFile.absolutePath)
                else NativeLibrary.LoadState(slot)
            }
        }
        if (held || (save && stamp == 0L)) {
            runAction()
            return
        }
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(stamp))
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(getString(if (save) R.string.haoke_state_replace else R.string.haoke_state_read, label))
            .setMessage(getString(if (save) R.string.haoke_state_save_warning else R.string.haoke_state_load_warning, time))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(if (save) R.string.emulation_savestate else R.string.emulation_loadstate) { _, _ ->
                runAction()
            }
        if (userDir.isNotBlank() && gameId.isNotBlank()) {
            val thumb = if (auto) HaokeLibraryStore.getAutoSaveThumbFile(userDir, gameId)
                else HaokeLibraryStore.getSavestateThumbFile(userDir, gameId, slot)
            if (thumb.isFile && thumb.length() in 1..2_097_152L) {
                android.graphics.BitmapFactory.decodeFile(thumb.absolutePath)?.let { image ->
                    builder.setView(android.widget.ImageView(this).apply {
                        adjustViewBounds = true
                        maxHeight = resources.displayMetrics.heightPixels / 3
                        setImageBitmap(image)
                    })
                }
            }
        }
        stateDialog = builder.setOnDismissListener { stateDialog = null }.show()
    }

    // Wait on a worker for the actual writer, never on the UI thread. A failed write
    // must leave the preview of the previous slot intact.
    private suspend fun saveAndCapture(slot: Int, userDir: String, gameId: String, before: Long): Boolean {
        val preview = kotlinx.coroutines.CompletableDeferred<Bitmap?>()
        emulationFragment?.captureSurfaceBitmap(preview = true) { image ->
            if (!preview.complete(image)) image?.recycle()
        } ?: preview.complete(null)
        val autoFile = if (slot < 0) HaokeLibraryStore.getAutoSaveFile(userDir, gameId) else null
        if (autoFile != null) {
            autoFile.parentFile?.mkdirs()
            NativeLibrary.SaveStateAs(autoFile.absolutePath)
        } else {
            NativeLibrary.SaveState(slot)
        }
        return withContext(Dispatchers.IO) {
            NativeLibrary.WaitForPendingSaves()
            val after = autoFile?.lastModified() ?: NativeLibrary.GetUnixTimeOfStateSlot(slot)
            val ok = after > 0L && after != before
            val image = kotlinx.coroutines.withTimeoutOrNull(850L) { preview.await() }
            preview.cancel()
            try {
                if (ok && userDir.isNotBlank() && gameId.isNotBlank()) {
                    val thumb = if (autoFile != null) HaokeLibraryStore.getAutoSaveThumbFile(userDir, gameId)
                        else HaokeLibraryStore.getSavestateThumbFile(userDir, gameId, slot)
                    if (image != null) {
                        writeStatePreview(thumb, image)
                    } else {
                        thumb.delete() // A stale preview can point players at the wrong slot.
                    }
                }
            } catch (e: Exception) {
                Log.error("State preview unavailable: ${e.message}")
            } finally {
                image?.recycle()
            }
            ok
        }
    }

    private fun writeStatePreview(thumb: File, image: Bitmap) {
        val output = android.util.AtomicFile(thumb)
        val stream = output.startWrite()
        try {
            check(image.compress(Bitmap.CompressFormat.JPEG, 82, stream))
            output.finishWrite(stream)
        } catch (e: Exception) {
            output.failWrite(stream)
            thumb.delete()
            throw e
        }
    }

    fun getCurrentGameIdOrFallback(): String {
        val nativeId = try {
            if (NativeLibrary.IsGameMetadataValid()) NativeLibrary.GetCurrentGameID() else ""
        } catch (_: Throwable) {
            ""
        }
        if (nativeId.isNotBlank()) return nativeId
        val firstPath = paths?.firstOrNull().orEmpty()
        if (firstPath.isBlank()) return ""
        return File(firstPath).nameWithoutExtension.take(16)
    }

    fun isFastForwardActive(): Boolean = fastForwardEnabled

    private fun applyTemporarySpeed(speed: Float) {
        val setting = FloatSetting.MAIN_EMULATION_SPEED
        speedOverride.enable(setting.currentRunValue(), speed, setting::setCurrentRunValue)
    }

    private fun restoreOriginalSpeed() {
        if (!fastForwardEnabled) return
        val setting = FloatSetting.MAIN_EMULATION_SPEED
        if (NativeLibrary.IsUninitialized()) speedOverride.clear(null) {}
        else speedOverride.clear(setting.currentRunValue(), setting::setCurrentRunValue)
        emulationFragment?.updateHaokeOverlaysVisibility()
    }

    fun toggleFastForward(): Boolean {
        if (!NativeLibrary.IsRunning()) return false
        val configuredSpeed = HaokeLibraryStore.getFastForwardSpeed(this)
        if (fastForwardEnabled) restoreOriginalSpeed() else applyTemporarySpeed(configuredSpeed)
        emulationFragment?.updateHaokeOverlaysVisibility()
        val toastText = if (fastForwardEnabled) {
            getString(
                R.string.haoke_toast_fast_forward_speed_on,
                HaokeLibraryStore.formatSpeedShort(configuredSpeed)
            )
        } else {
            getString(R.string.haoke_toast_fast_forward_off)
        }
        Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
        return fastForwardEnabled
    }

    fun getQuickResolutionScale(): Int {
        val current = IntSetting.GFX_EFB_SCALE.int
        return when {
            current <= 1 -> 1
            current == 2 -> 2
            else -> 3
        }
    }

    fun cycleQuickResolution(): Int {
        val next = when (getQuickResolutionScale()) {
            1 -> 2
            2 -> 3
            else -> 1
        }
        IntSetting.GFX_EFB_SCALE.setInt(settings, next)
        settings.saveSettings()
        NativeLibrary.ReloadConfig()
        val label = when (next) {
            1 -> getString(R.string.haoke_res_1x)
            2 -> getString(R.string.haoke_res_2x)
            else -> getString(R.string.haoke_res_3x)
        }
        Toast.makeText(this, getString(R.string.haoke_toast_resolution_changed, label), Toast.LENGTH_SHORT).show()
        return next
    }

    fun togglePerfHud(): Boolean {
        val enabled = !HaokeLibraryStore.isPerfHudEnabled(this)
        HaokeLibraryStore.setPerfHudEnabled(this, enabled)
        BooleanSetting.GFX_SHOW_FPS.setBoolean(settings, enabled)
        settings.saveSettings()
        NativeLibrary.ReloadConfig()
        emulationFragment?.updateHaokeOverlaysVisibility()
        return enabled
    }

    fun takeGalleryScreenshot() {
        // 保留 Dolphin 原生截图
        try {
            NativeLibrary.SaveScreenShot()
        } catch (_: Throwable) {
        }

        emulationFragment?.captureSurfaceBitmap { bitmap ->
            if (bitmap == null) {
                Toast.makeText(this, R.string.haoke_toast_screenshot_native_only, Toast.LENGTH_SHORT).show()
                return@captureSurfaceBitmap
            }
            lifecycleScope.launch(Dispatchers.IO) {
                val saved = saveBitmapToGallery(bitmap)
                if (!bitmap.isRecycled) bitmap.recycle()
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@EmulationActivity,
                        if (saved) R.string.haoke_toast_screenshot_gallery_ok else R.string.haoke_toast_screenshot_native_only,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun saveBitmapToGallery(bitmap: Bitmap): Boolean {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val gameToken = HaokeLibraryStore.sanitizeFileToken(getCurrentGameIdOrFallback().ifBlank { "Dolphin" })
        val fileName = "${gameToken}_${stamp}.png"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Dolphin Emulator")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Dolphin Emulator"
                )
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                true
            }
        } catch (e: Throwable) {
            Log.error("Failed to save screenshot to gallery: ${e.message}")
            false
        }
    }

    fun showWiiPresetDialog() {
        if (!NativeLibrary.IsEmulatingWii()) return
        val gameId = getCurrentGameIdOrFallback()
        val current = HaokeLibraryStore.getWiiPresetForGame(this, gameId)
        val presets = arrayOf(
            HaokeLibraryStore.WiiControlPreset.SIDEWAYS,
            HaokeLibraryStore.WiiControlPreset.NUNCHUK,
            HaokeLibraryStore.WiiControlPreset.CLASSIC,
            HaokeLibraryStore.WiiControlPreset.CUSTOM
        )
        val labels = arrayOf(
            getString(R.string.haoke_wii_preset_sideways),
            getString(R.string.haoke_wii_preset_nunchuk),
            getString(R.string.haoke_wii_preset_classic),
            getString(R.string.haoke_wii_preset_custom)
        )
        val checked = presets.indexOf(current).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.haoke_wii_preset_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                applyWiiControlPreset(presets[which], persist = true, showToast = true)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun applyWiiControlPreset(
        preset: HaokeLibraryStore.WiiControlPreset,
        persist: Boolean,
        showToast: Boolean
    ) {
        val gameId = getCurrentGameIdOrFallback()
        if (preset == HaokeLibraryStore.WiiControlPreset.CUSTOM) {
            if (persist) HaokeLibraryStore.setWiiPresetForGame(this, gameId, preset)
            emulationFragment?.refreshInputOverlay()
            return
        }

        fun attachment(): InputMappingIntSetting {
            val remote = EmulatedController.getWiimote(0)
            for (i in 0 until remote.getGroupCount()) {
                val group = remote.getGroup(i)
                if (group.getGroupType() == ControlGroup.TYPE_ATTACHMENTS) {
                    return InputMappingIntSetting(checkNotNull(group.getAttachmentSetting()))
                }
            }
            error("Remote extension is unavailable")
        }
        fun sideways() = InputMappingBooleanSetting(EmulatedController.getSidewaysWiimoteSetting(0))
        val extension = when (preset) {
            HaokeLibraryStore.WiiControlPreset.NUNCHUK -> 1
            HaokeLibraryStore.WiiControlPreset.CLASSIC -> 2
            else -> 0
        }
        val horizontal = preset == HaokeLibraryStore.WiiControlPreset.SIDEWAYS
        try {
            val oldSource = IntSetting.WIIMOTE_1_SOURCE.int
            val oldPort = IntSetting.MAIN_OVERLAY_WII_CONTROLLER.int
            val oldExtension = attachment().int
            val oldHorizontal = sideways().boolean
            fun update(source: Int, port: Int, ext: Int, orientation: Boolean) {
                IntSetting.WIIMOTE_1_SOURCE.setInt(settings, source)
                IntSetting.MAIN_OVERLAY_WII_CONTROLLER.setInt(settings, port)
                attachment().setInt(settings, ext)
                sideways().setBoolean(settings, orientation)
                settings.saveSettings()
                NativeLibrary.ReloadConfig()
            }
            try {
                update(1, 4, extension, horizontal)
                // Reacquire controller references after reloading native mappings.
                check(IntSetting.WIIMOTE_1_SOURCE.int == 1 &&
                    IntSetting.MAIN_OVERLAY_WII_CONTROLLER.int == 4 &&
                    attachment().int == extension && sideways().boolean == horizontal)
            } catch (failure: Exception) {
                runCatching { update(oldSource, oldPort, oldExtension, oldHorizontal) }
                throw failure
            }
            if (persist) HaokeLibraryStore.setWiiPresetForGame(this, gameId, preset)
            emulationFragment?.refreshInputOverlay()

            if (showToast) {
                val labelRes = when (preset) {
                    HaokeLibraryStore.WiiControlPreset.SIDEWAYS -> R.string.haoke_wii_preset_sideways
                    HaokeLibraryStore.WiiControlPreset.NUNCHUK -> R.string.haoke_wii_preset_nunchuk
                    HaokeLibraryStore.WiiControlPreset.CLASSIC -> R.string.haoke_wii_preset_classic
                    HaokeLibraryStore.WiiControlPreset.CUSTOM -> R.string.haoke_wii_preset_custom
                }
                Toast.makeText(
                    this,
                    getString(R.string.haoke_toast_wii_preset_applied, getString(labelRes)),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Throwable) {
            Log.error("Failed to apply Wii preset: ${e.message}")
            emulationFragment?.refreshInputOverlay()
            Toast.makeText(this, R.string.haoke_preset_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun resolveActiveWiimoteIndex(): Int {
        val raw = try {
            IntSetting.MAIN_OVERLAY_WII_CONTROLLER.int - 4
        } catch (_: Throwable) {
            0
        }
        return raw.coerceIn(0, 3)
    }

    private fun applyWiiShakeOverride(controllerIndex: Int, active: Boolean) {
        if (active && !BooleanSetting.MAIN_SHOW_INPUT_OVERLAY.boolean) {
            if (haokeRegisteredShakeOverriderIndex in 0..3 &&
                haokeRegisteredShakeOverriderIndex != controllerIndex)
                InputOverrider.unregisterWii(haokeRegisteredShakeOverriderIndex)
            InputOverrider.registerWii(controllerIndex)
            haokeRegisteredShakeOverriderIndex = controllerIndex
        }
        motionInputs.setCombined(controllerIndex, active)
    }

    private fun releaseWiiShakeImmediate() {
        shakeResetHandler.removeCallbacksAndMessages(null)
        wiiShakePressedDown = false
        val idx = wiiShakeActiveControllerIndex
        if (idx in 0..3) {
            try {
                applyWiiShakeOverride(idx, false)
            } catch (_: Throwable) {
            }
            wiiShakeActiveControllerIndex = -1
        }
    }

    /**
     * 屏幕摇晃悬浮键按下/抬起回调：按下即刻触发 0 延迟摇晃，按住期间持续摇晃，
     * 轻点抬手时保底持续 300ms（约 1.8 个 6Hz 完整往返正弦加速度周期），确保《超级马力欧银河》等游戏 100% 识别旋转。
     */
    fun setWiiShakePressed(pressed: Boolean) {
        if (!NativeLibrary.IsRunning() || !NativeLibrary.IsEmulatingWii()) return
        if (pressed) {
            val idx = resolveActiveWiimoteIndex()
            if (wiiShakeActiveControllerIndex != idx) releaseWiiShakeImmediate()
            shakeResetHandler.removeCallbacksAndMessages(null)
            wiiShakePressedDown = true
            wiiShakeStartedAtMs = SystemClock.elapsedRealtime()
            wiiShakeActiveControllerIndex = idx
            try {
                applyWiiShakeOverride(idx, true)
            } catch (e: Throwable) {
                Log.error("Failed to start Wii shake override: ${e.message}")
            }
        } else {
            wiiShakePressedDown = false
            val elapsed = SystemClock.elapsedRealtime() - wiiShakeStartedAtMs
            val remaining = (WII_SHAKE_MIN_PULSE_MS - elapsed).coerceAtLeast(0L)
            shakeResetHandler.removeCallbacksAndMessages(null)
            if (remaining <= 0L) {
                releaseWiiShakeImmediate()
            } else {
                shakeResetHandler.postDelayed({
                    if (!wiiShakePressedDown) {
                        releaseWiiShakeImmediate()
                    }
                }, remaining)
            }
        }
    }

    /**
     * 实体按键/手柄一键摇晃脉冲（同样走 Dolphin 原生 Wiimote/Nunchuk EmulateShake，不会被真实传感器 200Hz 覆盖）。
     */
    fun triggerWiiShakePulse() {
        if (!NativeLibrary.IsRunning() || !NativeLibrary.IsEmulatingWii()) return
        val idx = resolveActiveWiimoteIndex()
        if (wiiShakeActiveControllerIndex != idx) releaseWiiShakeImmediate()
        shakeResetHandler.removeCallbacksAndMessages(null)
        wiiShakePressedDown = false
        wiiShakeStartedAtMs = SystemClock.elapsedRealtime()
        wiiShakeActiveControllerIndex = idx
        try {
            applyWiiShakeOverride(idx, true)
            shakeResetHandler.postDelayed({
                if (!wiiShakePressedDown) {
                    releaseWiiShakeImmediate()
                }
            }, WII_SHAKE_MIN_PULSE_MS)
        } catch (e: Throwable) {
            Log.error("Failed to dispatch Wii shake pulse: ${e.message}")
        }
    }

    private fun maybeAutoHideOverlayForGamepad(device: InputDevice?) {
        if (device == null || device.isVirtual) return
        if (!HaokeLibraryStore.isAutoHideOverlayOnGamepadEnabled(this)) return
        if (!BooleanSetting.MAIN_SHOW_INPUT_OVERLAY.boolean) return

        val sources = device.sources
        val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!isGamepad) return

        BooleanSetting.MAIN_SHOW_INPUT_OVERLAY.setBoolean(settings, false)
        emulationFragment?.refreshInputOverlay()
        if (!gamepadAutoHiddenToastShown) {
            gamepadAutoHiddenToastShown = true
            Toast.makeText(this, R.string.haoke_toast_gamepad_overlay_hidden, Toast.LENGTH_SHORT).show()
        }
    }

    fun stopEmulationWithAutoSave() {
        if (exiting) return
        exiting = true
        stateDialog?.dismiss()
        restoreOriginalSpeed()
        cancelMotion()
        lifecycleScope.launch {
            try {
                stateWrite?.join()
                if (HaokeLibraryStore.isAutoSaveOnExitEnabled(this@EmulationActivity) &&
                    !launchSystemMenu && BooleanSetting.MAIN_ENABLE_SAVESTATES.boolean &&
                    !AchievementModel.isHardcoreModeActive() && !NativeLibrary.IsNetPlayRunning() &&
                    NativeLibrary.IsRunning()
                ) {
                    val userDir = DirectoryInitialization.getUserDirectory().orEmpty()
                    val gameId = getCurrentGameIdOrFallback()
                    if (userDir.isNotBlank() && gameId.isNotBlank()) {
                        val stamp = HaokeLibraryStore.getAutoSaveFile(userDir, gameId).lastModified()
                        if (saveAndCapture(-1, userDir, gameId, stamp)) {
                            HaokeLibraryStore.recordLastPlayed(this@EmulationActivity, gameId, paths?.firstOrNull())
                        } else {
                            showQuickStateToast(getString(R.string.haoke_state_failed))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.error("Auto-save on exit failed: ${e.message}")
                showQuickStateToast(getString(R.string.haoke_state_failed))
            } finally {
                emulationFragment?.stopEmulation()
            }
        }
    }

    private fun latchingControls() {
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.emulation_latching_controls)

        when (InputOverlay.configuredControllerType) {
            InputOverlay.OVERLAY_GAMECUBE -> {
                val gcLatchingButtons = BooleanArray(8)
                val gcSettingBase = "MAIN_BUTTON_LATCHING_GC_"

                for (i in gcLatchingButtons.indices) {
                    gcLatchingButtons[i] = BooleanSetting.valueOf(gcSettingBase + i).boolean
                }

                builder.setMultiChoiceItems(
                    R.array.gcpadLatchableButtons, gcLatchingButtons
                ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                    BooleanSetting.valueOf(gcSettingBase + indexSelected)
                        .setBoolean(settings, isChecked)
                    emulationFragment?.refreshInputOverlay()
                }
            }
            InputOverlay.OVERLAY_WIIMOTE_CLASSIC -> {
                val wiiClassicLatchingButtons = BooleanArray(11)
                val classicSettingBase = "MAIN_BUTTON_LATCHING_CLASSIC_"

                for (i in wiiClassicLatchingButtons.indices) {
                    wiiClassicLatchingButtons[i] = BooleanSetting.valueOf(classicSettingBase + i).boolean
                }
                builder.setMultiChoiceItems(
                    R.array.classicLatchableButtons, wiiClassicLatchingButtons
                ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                    BooleanSetting.valueOf(classicSettingBase + indexSelected)
                        .setBoolean(settings, isChecked)
                    emulationFragment?.refreshInputOverlay()
                }
            }
            InputOverlay.OVERLAY_WIIMOTE_NUNCHUK -> {
                val nunchukLatchingButtons = BooleanArray(9)
                val nunchukSettingBase = "MAIN_BUTTON_LATCHING_WII_"

                // For OVERLAY_WIIMOTE_NUNCHUK, settings index 7 is the D-Pad (which cannot be
                // latching). C and Z (settings indices 8 and 9) need to map to multichoice array
                // indices 7 and 8 to avoid a gap.
                fun translateToSettingsIndex(idx: Int): Int = if (idx >= 7) idx + 1 else idx

                for (i in nunchukLatchingButtons.indices) {
                    nunchukLatchingButtons[i] = BooleanSetting
                        .valueOf(nunchukSettingBase + translateToSettingsIndex(i)).boolean
                }

                builder.setMultiChoiceItems(
                    R.array.nunchukLatchableButtons, nunchukLatchingButtons
                ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                    BooleanSetting.valueOf(nunchukSettingBase + translateToSettingsIndex(indexSelected))
                        .setBoolean(settings, isChecked)
                    emulationFragment?.refreshInputOverlay()
                }
            }
            else -> {
                val wiimoteLatchingButtons = BooleanArray(7)
                val wiimoteSettingBase = "MAIN_BUTTON_LATCHING_WII_"

                for (i in wiimoteLatchingButtons.indices) {
                    wiimoteLatchingButtons[i] = BooleanSetting.valueOf(wiimoteSettingBase + i).boolean
                }

                builder.setMultiChoiceItems(
                      R.array.wiimoteLatchableButtons, wiimoteLatchingButtons
                ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                    BooleanSetting.valueOf(wiimoteSettingBase + indexSelected)
                        .setBoolean(settings, isChecked)
                    emulationFragment?.refreshInputOverlay()
                }
            }
        }

        builder
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun toggleControls() {
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.emulation_toggle_controls)

        val currentController = InputOverlay.configuredControllerType

        if (currentController == InputOverlay.OVERLAY_GAMECUBE) {
            val gcEnabledButtons = BooleanArray(11)
            val gcSettingBase = "MAIN_BUTTON_TOGGLE_GC_"

            for (i in gcEnabledButtons.indices) {
                gcEnabledButtons[i] = BooleanSetting.valueOf(gcSettingBase + i).boolean
            }
            builder.setMultiChoiceItems(
                R.array.gcpadButtons, gcEnabledButtons
            ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                BooleanSetting
                    .valueOf(gcSettingBase + indexSelected).setBoolean(settings, isChecked)
                emulationFragment?.refreshInputOverlay()
            }
        } else if (currentController == InputOverlay.OVERLAY_WIIMOTE_CLASSIC) {
            val wiiClassicEnabledButtons = BooleanArray(14)
            val classicSettingBase = "MAIN_BUTTON_TOGGLE_CLASSIC_"

            for (i in wiiClassicEnabledButtons.indices) {
                wiiClassicEnabledButtons[i] = BooleanSetting.valueOf(classicSettingBase + i).boolean
            }
            builder.setMultiChoiceItems(
                R.array.classicButtons, wiiClassicEnabledButtons
            ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                BooleanSetting.valueOf(classicSettingBase + indexSelected)
                    .setBoolean(settings, isChecked)
                emulationFragment?.refreshInputOverlay()
            }
        } else {
            val wiiEnabledButtons = BooleanArray(11)
            val wiiSettingBase = "MAIN_BUTTON_TOGGLE_WII_"

            for (i in wiiEnabledButtons.indices) {
                wiiEnabledButtons[i] = BooleanSetting.valueOf(wiiSettingBase + i).boolean
            }
            if (currentController == InputOverlay.OVERLAY_WIIMOTE_NUNCHUK) {
                builder.setMultiChoiceItems(
                    R.array.nunchukButtons, wiiEnabledButtons
                ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                    BooleanSetting
                        .valueOf(wiiSettingBase + indexSelected).setBoolean(settings, isChecked)
                    emulationFragment?.refreshInputOverlay()
                }
            } else {
                builder.setMultiChoiceItems(
                    R.array.wiimoteButtons, wiiEnabledButtons
                ) { _: DialogInterface?, indexSelected: Int, isChecked: Boolean ->
                    BooleanSetting
                        .valueOf(wiiSettingBase + indexSelected).setBoolean(settings, isChecked)
                    emulationFragment?.refreshInputOverlay()
                }
            }
        }

        builder
            .setNeutralButton(R.string.emulation_toggle_all) { _: DialogInterface?, _: Int ->
                emulationFragment!!.toggleInputOverlayVisibility(settings)
            }
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun chooseDoubleTapButton() {
        val currentValue = IntSetting.MAIN_DOUBLE_TAP_BUTTON.int

        val buttonList =
            if (InputOverlay.configuredControllerType == InputOverlay.OVERLAY_WIIMOTE_CLASSIC) R.array.doubleTapWithClassic else R.array.doubleTap

        var checkedItem = -1
        val itemCount = resources.getStringArray(buttonList).size
        for (i in 0 until itemCount) {
            if (InputOverlayPointer.DOUBLE_TAP_OPTIONS[i] == currentValue) {
                checkedItem = i
                break
            }
        }

        MaterialAlertDialogBuilder(this)
            .setSingleChoiceItems(buttonList, checkedItem) { _: DialogInterface?, which: Int ->
                IntSetting.MAIN_DOUBLE_TAP_BUTTON.setInt(
                    settings,
                    InputOverlayPointer.DOUBLE_TAP_OPTIONS[which]
                )
                emulationFragment?.initInputPointer()
            }
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun adjustScale() {
        val dialogBinding = DialogInputAdjustBinding.inflate(layoutInflater)
        dialogBinding.apply {
            inputScaleSlider.apply {
                valueTo = 150f
                value = IntSetting.MAIN_CONTROL_SCALE.int.toFloat()
                stepSize = 1f
                addOnChangeListener { _: Slider?, value: Float, _: Boolean ->
                    dialogBinding.inputScaleValue.text = "${(value.toInt() + 50)}%"
                    IntSetting.MAIN_CONTROL_SCALE.setInt(settings, value.toInt())
                    refreshInputOverlayRateLimiter.run()
                }
            }
            inputScaleValue.text =
                "${(dialogBinding.inputScaleSlider.value.toInt() + 50)}%"

            inputOpacitySlider.apply {
                valueTo = 100f
                value = IntSetting.MAIN_CONTROL_OPACITY.int.toFloat()
                stepSize = 1f
                addOnChangeListener { _: Slider?, value: Float, _: Boolean ->
                    inputOpacityValue.text = value.toInt().toString() + "%"
                    IntSetting.MAIN_CONTROL_OPACITY.setInt(settings, value.toInt())
                    refreshInputOverlayRateLimiter.run()
                }
            }
            inputOpacityValue.text = inputOpacitySlider.value.toInt().toString() + "%"
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.emulation_control_adjustments)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(R.string.default_values) { _: DialogInterface?, _: Int ->
                IntSetting.MAIN_CONTROL_SCALE.delete(settings)
                IntSetting.MAIN_CONTROL_OPACITY.delete(settings)
                emulationFragment?.refreshInputOverlay()
            }
            .show()
    }

    private fun addControllerIfNotNone(
        entries: MutableList<CharSequence>,
        values: MutableList<Int>,
        controller: IntSetting,
        entry: Int,
        value: Int
    ) {
        if (controller.int != 0) {
            entries.add(getString(entry))
            values.add(value)
        }
    }

    private fun chooseController() {
        val entries = ArrayList<CharSequence>()
        val values = ArrayList<Int>()

        entries.add(getString(R.string.none))
        values.add(-1)

        addControllerIfNotNone(
            entries,
            values,
            IntSetting.MAIN_SI_DEVICE_0,
            R.string.controller_0,
            0
        )
        addControllerIfNotNone(
            entries,
            values,
            IntSetting.MAIN_SI_DEVICE_1,
            R.string.controller_1,
            1
        )
        addControllerIfNotNone(
            entries,
            values,
            IntSetting.MAIN_SI_DEVICE_2,
            R.string.controller_2,
            2
        )
        addControllerIfNotNone(
            entries,
            values,
            IntSetting.MAIN_SI_DEVICE_3,
            R.string.controller_3,
            3
        )

        if (NativeLibrary.IsEmulatingWii()) {
            addControllerIfNotNone(
                entries,
                values,
                IntSetting.WIIMOTE_1_SOURCE,
                R.string.wiimote_0,
                4
            )
            addControllerIfNotNone(
                entries,
                values,
                IntSetting.WIIMOTE_2_SOURCE,
                R.string.wiimote_1,
                5
            )
            addControllerIfNotNone(
                entries,
                values,
                IntSetting.WIIMOTE_3_SOURCE,
                R.string.wiimote_2,
                6
            )
            addControllerIfNotNone(
                entries,
                values,
                IntSetting.WIIMOTE_4_SOURCE,
                R.string.wiimote_3,
                7
            )
        }

        val controllerSetting =
            if (NativeLibrary.IsEmulatingWii()) IntSetting.MAIN_OVERLAY_WII_CONTROLLER else IntSetting.MAIN_OVERLAY_GC_CONTROLLER
        val currentValue = controllerSetting.int
        var checkedItem = -1
        for (i in values.indices) {
            if (values[i] == currentValue) {
                checkedItem = i
                break
            }
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.emulation_choose_controller)
            .setSingleChoiceItems(
                entries.toArray(arrayOf<CharSequence>()), checkedItem
            ) { _: DialogInterface?, indexSelected: Int ->
                controllerSetting.setInt(settings, values[indexSelected])
                emulationFragment?.refreshInputOverlay()
            }
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(
                R.string.emulation_more_controller_settings
            ) { _: DialogInterface?, _: Int -> SettingsActivity.launch(this, MenuTag.SETTINGS) }
            .show()
    }

    private fun setIRMode() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.emulation_ir_mode)
            .setSingleChoiceItems(
                R.array.irModeEntries,
                IntSetting.MAIN_IR_MODE.int
            ) { _: DialogInterface?, indexSelected: Int ->
                IntSetting.MAIN_IR_MODE.setInt(settings, indexSelected)
                emulationFragment?.refreshOverlayPointer()
            }
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun showSkylanderPortalSettings() {
        skylandersBinding = DialogNfcFiguresManagerBinding.inflate(layoutInflater)
        skylandersBinding.figureManager.apply {
            layoutManager = LinearLayoutManager(this@EmulationActivity)
            adapter = SkylanderSlotAdapter(skylanderSlots, this@EmulationActivity)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.skylanders_manager)
            .setView(skylandersBinding.root)
            .show()
    }

    private fun showInfinityBaseSettings() {
        infinityBinding = DialogNfcFiguresManagerBinding.inflate(layoutInflater)
        infinityBinding.figureManager.apply {
            layoutManager = LinearLayoutManager(this@EmulationActivity)
            adapter = FigureSlotAdapter(infinityFigures, this@EmulationActivity)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.infinity_manager)
            .setView(infinityBinding.root)
            .show()
    }

    fun setSkylanderData(id: Int, variant: Int, name: String, slot: Int) {
        skylanderData = Skylander(id, variant, name)
        skylanderSlot = slot
    }

    fun clearSkylander(slot: Int) {
        skylanderSlots[slot].label = getString(R.string.skylander_slot, slot + 1)
        skylandersBinding.figureManager.adapter?.notifyItemChanged(slot)
    }

    fun setInfinityFigureData(num: Long, name: String, position: Int, listPosition: Int) {
        infinityFigureData = Figure(num, name)
        infinityPosition = position
    }

    fun clearInfinityFigure(position: Int) {
        when (position) {
            0 -> infinityFigures[position].label = getString(R.string.infinity_hexagon_label)
            1 -> infinityFigures[position].label = getString(R.string.infinity_power_hex_two_label)
            2 -> infinityFigures[position].label = getString(R.string.infinity_power_hex_three_label)
            3 -> infinityFigures[position].label = getString(R.string.infinity_p1_label)
            4 -> infinityFigures[position].label = getString(R.string.infinity_p1a1_label)
            5 -> infinityFigures[position].label = getString(R.string.infinity_p1a2_label)
            6 -> infinityFigures[position].label = getString(R.string.infinity_p2_label)
            7 -> infinityFigures[position].label = getString(R.string.infinity_p2a1_label)
            8 -> infinityFigures[position].label = getString(R.string.infinity_p2a2_label)
        }
        infinityBinding.figureManager.adapter?.notifyItemChanged(position)
    }

    private fun resetOverlay() {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.emulation_touch_overlay_reset))
            .setPositiveButton(R.string.yes) { _: DialogInterface?, _: Int ->
                emulationFragment?.resetInputOverlay()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            var anyMenuClosed = false

            var submenu = supportFragmentManager.findFragmentById(R.id.frame_submenu)
            if (submenu != null && areCoordinatesOutside(submenu.view, event.x, event.y)) {
                closeSubmenu()
                submenu = null
                anyMenuClosed = true
            }

            if (submenu == null) {
                val menu = supportFragmentManager.findFragmentById(R.id.frame_menu)
                if (menu != null && areCoordinatesOutside(menu.view, event.x, event.y)) {
                    closeMenu()
                    anyMenuClosed = true
                }
            }

            if (anyMenuClosed)
                return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (hotkeyMatcher.hasAnyBinding() &&
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        ) {
            val leftTrigger = maxOf(
                event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_BRAKE)
            )
            val rightTrigger = maxOf(
                event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                event.getAxisValue(MotionEvent.AXIS_GAS)
            )
            val match = hotkeyMatcher.onAnalogTriggers(leftTrigger, rightTrigger, menuVisible)
            match.triggeredAction?.let { action ->
                executeHotkeyAction(action)
                return true
            }
        }
        if (!menuVisible) {
            maybeAutoHideOverlayForGamepad(event.device)
            if (ControllerInterface.dispatchGenericMotionEvent(event)) {
                return true
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun updateStatePanes() {
        binding.statePanes.stateOpen =
            supportFragmentManager.findFragmentById(R.id.frame_submenu)?.isAdded == true
    }

    private fun showSubMenu(saveOrLoad: SaveOrLoad) {
        if (exiting || !statesAvailable()) return
        // Get rid of any visible submenu
        supportFragmentManager.popBackStack(
            BACKSTACK_NAME_SUBMENU,
            FragmentManager.POP_BACK_STACK_INCLUSIVE
        )

        val fragment: Fragment = SaveLoadStateFragment.newInstance(saveOrLoad)
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                R.animator.menu_slide_in_from_end,
                R.animator.menu_slide_out_to_end,
                R.animator.menu_slide_in_from_end,
                R.animator.menu_slide_out_to_end
            )
            .replace(R.id.frame_submenu, fragment)
            .addToBackStack(BACKSTACK_NAME_SUBMENU)
            .commit()
    }

    fun initInputPointer() {
        emulationFragment?.initInputPointer()
    }

    override fun setTheme(themeId: Int) {
        super.setTheme(themeId)
        this.themeId = themeId
    }

    companion object {
        private const val BACKSTACK_NAME_MENU = "menu"
        private const val BACKSTACK_NAME_SUBMENU = "submenu"

        private var ignoreLaunchRequests = false

        var hasUserPausedEmulation = false

        private val skylanderSlots: MutableList<SkylanderSlot> = ArrayList()
        private val infinityFigures: MutableList<FigureSlot> = ArrayList()
        private val buttonsActionsMap = SparseIntArray()

        const val EXTRA_SELECTED_GAMES = "SelectedGames"
        const val EXTRA_RIIVOLUTION = "Riivolution"
        const val EXTRA_SYSTEM_MENU = "SystemMenu"
        const val EXTRA_INITIAL_SAVESTATE = "HaokeInitialSavestate"
        const val EXTRA_USER_PAUSED_EMULATION = "sUserPausedEmulation"
        const val EXTRA_MENU_TOAST_SHOWN = "MenuToastShown"
        const val EXTRA_SKYLANDER_SLOT = "SkylanderSlot"
        const val EXTRA_SKYLANDER_ID = "SkylanderId"
        const val EXTRA_SKYLANDER_VAR = "SkylanderVar"
        const val EXTRA_SKYLANDER_NAME = "SkylanderName"
        const val EXTRA_INFINITY_POSITION = "FigurePosition"
        const val EXTRA_INFINITY_LIST_POSITION = "FigureListPosition"
        const val EXTRA_INFINITY_NUM = "FigureNum"
        const val EXTRA_INFINITY_NAME = "FigureName"
        const val MENU_ACTION_EDIT_CONTROLS_PLACEMENT = 0
        const val MENU_ACTION_TOGGLE_CONTROLS = 1
        const val MENU_ACTION_ADJUST_SCALE = 2
        const val MENU_ACTION_CHOOSE_CONTROLLER = 3
        const val MENU_ACTION_REFRESH_WIIMOTES = 4
        const val MENU_ACTION_TAKE_SCREENSHOT = 5
        const val MENU_ACTION_QUICK_SAVE = 6
        const val MENU_ACTION_QUICK_LOAD = 7
        const val MENU_ACTION_SAVE_ROOT = 8
        const val MENU_ACTION_LOAD_ROOT = 9
        const val MENU_ACTION_SAVE_SLOT1 = 10
        const val MENU_ACTION_SAVE_SLOT2 = 11
        const val MENU_ACTION_SAVE_SLOT3 = 12
        const val MENU_ACTION_SAVE_SLOT4 = 13
        const val MENU_ACTION_SAVE_SLOT5 = 14
        const val MENU_ACTION_SAVE_SLOT6 = 15
        const val MENU_ACTION_LOAD_SLOT1 = 16
        const val MENU_ACTION_LOAD_SLOT2 = 17
        const val MENU_ACTION_LOAD_SLOT3 = 18
        const val MENU_ACTION_LOAD_SLOT4 = 19
        const val MENU_ACTION_LOAD_SLOT5 = 20
        const val MENU_ACTION_LOAD_SLOT6 = 21
        const val MENU_ACTION_EXIT = 22
        const val MENU_ACTION_CHANGE_DISC = 23
        const val MENU_ACTION_JOYSTICK_REL_CENTER = 24
        const val MENU_ACTION_RESET_OVERLAY = 26
        const val MENU_SET_IR_RECENTER = 27
        const val MENU_SET_IR_MODE = 28
        const val MENU_ACTION_CHOOSE_DOUBLETAP = 30
        const val MENU_ACTION_PAUSE_EMULATION = 32
        const val MENU_ACTION_UNPAUSE_EMULATION = 33
        const val MENU_ACTION_OVERLAY_CONTROLS = 34
        const val MENU_ACTION_SETTINGS = 35
        const val MENU_ACTION_SKYLANDERS = 36
        const val MENU_ACTION_INFINITY_BASE = 37
        const val MENU_ACTION_LATCHING_CONTROLS = 38
        const val MENU_ACTION_HAOKE_TOUCH_HAPTIC = 101
        const val MENU_ACTION_HAOKE_AUTO_HIDE_GAMEPAD = 102
        const val MENU_ACTION_HAOKE_WII_SHAKE_SHORTCUT = 103
        const val MENU_ACTION_HAOKE_WII_PRESETS = 104
        const val MENU_ACTION_HAOKE_QUICK_SAVE_OVERLAY = 105
        const val MENU_ACTION_HAOKE_HOTKEYS = 106
        const val MENU_ACTION_HAOKE_QUICK_SPEED_OVERLAY = 107

        private const val WII_SHAKE_MIN_PULSE_MS = 300L

        init {
            buttonsActionsMap.apply {
                append(R.id.menu_emulation_edit_layout, MENU_ACTION_EDIT_CONTROLS_PLACEMENT)
                append(R.id.menu_emulation_toggle_controls, MENU_ACTION_TOGGLE_CONTROLS)
                append(R.id.menu_emulation_latching_controls, MENU_ACTION_LATCHING_CONTROLS)
                append(R.id.menu_emulation_adjust_scale, MENU_ACTION_ADJUST_SCALE)
                append(R.id.menu_emulation_choose_controller, MENU_ACTION_CHOOSE_CONTROLLER)
                append(R.id.menu_emulation_joystick_rel_center, MENU_ACTION_JOYSTICK_REL_CENTER)
                append(R.id.menu_emulation_reset_overlay, MENU_ACTION_RESET_OVERLAY)
                append(R.id.menu_emulation_ir_recenter, MENU_SET_IR_RECENTER)
                append(R.id.menu_emulation_set_ir_mode, MENU_SET_IR_MODE)
                append(R.id.menu_emulation_choose_doubletap, MENU_ACTION_CHOOSE_DOUBLETAP)
                append(R.id.menu_haoke_touch_haptic, MENU_ACTION_HAOKE_TOUCH_HAPTIC)
                append(R.id.menu_haoke_auto_hide_gamepad, MENU_ACTION_HAOKE_AUTO_HIDE_GAMEPAD)
                append(R.id.menu_haoke_wii_shake_shortcut, MENU_ACTION_HAOKE_WII_SHAKE_SHORTCUT)
                append(R.id.menu_haoke_wii_presets, MENU_ACTION_HAOKE_WII_PRESETS)
                append(R.id.menu_haoke_quick_save_overlay, MENU_ACTION_HAOKE_QUICK_SAVE_OVERLAY)
                append(R.id.menu_haoke_quick_speed_overlay, MENU_ACTION_HAOKE_QUICK_SPEED_OVERLAY)
                append(R.id.menu_haoke_hotkeys, MENU_ACTION_HAOKE_HOTKEYS)
            }
        }

        @JvmStatic
        @JvmOverloads
        fun launch(
            activity: FragmentActivity,
            filePaths: Array<String>,
            riivolution: Boolean,
            fromIntent: Boolean = false,
            sourceIntent: Intent? = null
        ) {
            if (ignoreLaunchRequests)
                return

            performLaunchChecks(activity, fromIntent) {
                launchWithoutChecks(activity, filePaths, riivolution, null, sourceIntent)
            }
        }

        @JvmStatic
        @JvmOverloads
        fun launch(
            activity: FragmentActivity,
            filePath: String,
            riivolution: Boolean,
            fromIntent: Boolean = false,
            sourceIntent: Intent? = null
        ) = launch(activity, arrayOf(filePath), riivolution, fromIntent, sourceIntent)

        @JvmStatic
        fun launchWithSavestate(activity: FragmentActivity, filePaths: Array<String>, savestatePath: String) {
            if (ignoreLaunchRequests)
                return

            val reason = when {
                !BooleanSetting.MAIN_ENABLE_SAVESTATES.boolean -> R.string.haoke_toast_savestates_disabled
                AchievementModel.isHardcoreModeActive() || NativeLibrary.IsNetPlayRunning() ->
                    R.string.haoke_state_game_blocked
                else -> null
            }
            if (reason != null) {
                Toast.makeText(activity, reason, Toast.LENGTH_LONG).show()
                return
            }
            performLaunchChecks(activity, false) {
                launchWithoutChecks(activity, filePaths, false, savestatePath, null)
            }
        }

        private fun launchWithoutChecks(
            activity: FragmentActivity,
            filePaths: Array<String>,
            riivolution: Boolean,
            initialSavestatePath: String?,
            sourceIntent: Intent?
        ) {
            ignoreLaunchRequests = true
            val launcher = Intent(activity, EmulationActivity::class.java)
            launcher.putExtra(EXTRA_SELECTED_GAMES, filePaths)
            launcher.putExtra(EXTRA_RIIVOLUTION, riivolution)
            if (!initialSavestatePath.isNullOrBlank()) {
                launcher.putExtra(EXTRA_INITIAL_SAVESTATE, initialSavestatePath)
            }
            // 透传外部前端（天马G 等）授予的 content:// 临时读取权限，避免 MainActivity.finish() 提前回收权限
            if (sourceIntent != null) {
                if (sourceIntent.clipData != null) {
                    launcher.clipData = sourceIntent.clipData
                    launcher.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else if (sourceIntent.data != null) {
                    launcher.data = sourceIntent.data
                    launcher.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            activity.startActivity(launcher)
        }

        private fun performLaunchChecks(activity: FragmentActivity, fromIntent: Boolean, continueCallback: Runnable) {
            AfterDirectoryInitializationRunner().runWithLifecycle(activity) {
                if (fromIntent) {
                    activity.finish()
                }
                if (!FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_DEFAULT_ISO) ||
                    !FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_FS_PATH) ||
                    !FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_DUMP_PATH) ||
                    !FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_LOAD_PATH) ||
                    !FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_RESOURCEPACK_PATH)
                ) {
                    MaterialAlertDialogBuilder(activity)
                        .setMessage(R.string.unavailable_paths)
                        .setPositiveButton(R.string.yes) { _: DialogInterface?, _: Int ->
                            SettingsActivity.launch(activity, MenuTag.CONFIG_PATHS)
                        }
                        .setNeutralButton(R.string.continue_anyway) { _: DialogInterface?, _: Int ->
                            continueCallback.run()
                        }
                        .show()
                } else if (!FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_WII_SD_CARD_IMAGE_PATH) ||
                    !FileBrowserHelper.isPathEmptyOrValid(StringSetting.MAIN_WII_SD_CARD_SYNC_FOLDER_PATH)
                ) {
                    MaterialAlertDialogBuilder(activity)
                        .setMessage(R.string.unavailable_paths)
                        .setPositiveButton(R.string.yes) { _: DialogInterface?, _: Int ->
                            SettingsActivity.launch(activity, MenuTag.CONFIG_WII)
                        }
                        .setNeutralButton(R.string.continue_anyway) { _: DialogInterface?, _: Int ->
                            continueCallback.run()
                        }
                        .show()
                } else {
                    continueCallback.run()
                }
            }
        }

        @JvmStatic
        fun launchSystemMenu(activity: FragmentActivity) {
            if (ignoreLaunchRequests)
                return

            performLaunchChecks(activity, false) { launchSystemMenuWithoutChecks(activity) }
        }

        private fun launchSystemMenuWithoutChecks(activity: FragmentActivity) {
            ignoreLaunchRequests = true
            val launcher = Intent(activity, EmulationActivity::class.java)
            launcher.putExtra(EXTRA_SYSTEM_MENU, true)
            activity.startActivity(launcher)
        }

        @JvmStatic
        fun stopIgnoringLaunchRequests() {
            ignoreLaunchRequests = false
        }

        private fun areCoordinatesOutside(view: View?, x: Float, y: Float): Boolean {
            if (view == null)
                return true

            val viewBounds = Rect()
            view.getGlobalVisibleRect(viewBounds)
            return !viewBounds.contains(x.roundToInt(), y.roundToInt())
        }
    }
}
