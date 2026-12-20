// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.fragments

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.EmulationActivity
import org.dolphinemu.dolphinemu.databinding.FragmentEmulationBinding
import org.dolphinemu.dolphinemu.features.netplay.NetplayManager
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.features.settings.model.FloatSetting
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.features.settings.model.Settings
import org.dolphinemu.dolphinemu.overlay.HaokeMotionPad
import org.dolphinemu.dolphinemu.overlay.InputOverlay
import org.dolphinemu.dolphinemu.utils.AfterDirectoryInitializationRunner
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import org.dolphinemu.dolphinemu.utils.HaokeOverlayLayoutStore
import org.dolphinemu.dolphinemu.utils.HaokeOverlayLayoutStore.FloatingWidget
import org.dolphinemu.dolphinemu.utils.Log
import java.io.File
import java.util.Locale
import kotlin.math.abs

class EmulationFragment : Fragment(), SurfaceHolder.Callback {
    private var inputOverlay: InputOverlay? = null
    private var motionPad: HaokeMotionPad? = null

    fun chooseMotionKeys() {
        motionPad?.choose()
    }

    fun cancelOverlayTouches() {
        inputOverlay?.cancelTouches()
        motionPad?.cancel()
    }

    private var gamePaths: Array<String>? = null
    private var riivolution = false
    private var initialSavestatePath: String? = null
    private var runWhenSurfaceIsValid = false
    private var loadPreviousTemporaryState = false
    private var launchSystemMenu = false

    private val hudHandler = Handler(Looper.getMainLooper())
    private val hudUpdater = object : Runnable {
        override fun run() {
            updatePerfHudText()
            hudHandler.postDelayed(this, 2000L)
        }
    }

    private var emulationActivity: EmulationActivity? = null
    private var cutoutInsetLeft = 0
    private var cutoutInsetTop = 0
    private var cutoutInsetRight = 0
    private var cutoutInsetBottom = 0
    private var perfHudDragHintToast: Toast? = null

    private var _binding: FragmentEmulationBinding? = null
    private val binding get() = _binding!!

    override fun onAttach(context: Context) {
        super.onAttach(context)
        if (context is EmulationActivity) {
            emulationActivity = context
            NativeLibrary.setEmulationActivity(context)
        } else {
            throw IllegalStateException("EmulationFragment must have EmulationActivity parent")
        }
    }

    /**
     * Initialize anything that doesn't depend on the layout / views in here.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireArguments().apply {
            gamePaths = getStringArray(KEY_GAMEPATHS)
            riivolution = getBoolean(KEY_RIIVOLUTION)
            launchSystemMenu = getBoolean(KEY_SYSTEM_MENU)
            initialSavestatePath = getString(KEY_INITIAL_SAVESTATE)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEmulationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // The new Surface created here will get passed to the native code via onSurfaceChanged.
        val surfaceView = binding.surfaceEmulation
        surfaceView.holder.addCallback(this)

        inputOverlay = binding.surfaceInputOverlay
        if (inputOverlay != null) {
            motionPad = HaokeMotionPad(binding.layoutEmulation, emulationActivity!!.motionInputs) {
                inputOverlay?.recenterPointer()
            }
        }

        val doneButton = binding.doneControlConfig
        doneButton?.setOnClickListener { stopConfiguringControls() }

        binding.haokePerfHudPill?.let { pill ->
            HaokeFonts.apply(pill, 700)
            attachFloatingDragAndClick(
                target = pill,
                widget = FloatingWidget.PERF_HUD,
                alwaysDraggable = true
            ) {
                perfHudDragHintToast?.cancel()
                perfHudDragHintToast = Toast.makeText(
                    pill.context,
                    R.string.haoke_perf_hud_drag_hint,
                    Toast.LENGTH_SHORT
                )
                perfHudDragHintToast?.show()
            }
        }
        binding.haokeQuickSaveLabel?.let { HaokeFonts.apply(it, 700) }
        binding.haokeQuickLoadLabel?.let { HaokeFonts.apply(it, 700) }
        binding.haokeQuickSpeedLabel?.let { HaokeFonts.apply(it, 700) }

        binding.haokeQuickSaveButton?.let { btn ->
            attachFloatingDragAndClick(
                target = btn,
                widget = FloatingWidget.QUICK_SAVE,
                alwaysDraggable = false
            ) {
                if (HaokeLibraryStore.isTouchHapticEnabled(btn.context)) {
                    btn.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
                emulationActivity?.performQuickSave(fromShortcut = true, held = true)
            }
        }
        binding.haokeQuickLoadButton?.let { btn ->
            attachFloatingDragAndClick(
                target = btn,
                widget = FloatingWidget.QUICK_LOAD,
                alwaysDraggable = false
            ) {
                if (HaokeLibraryStore.isTouchHapticEnabled(btn.context)) {
                    btn.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
                emulationActivity?.performQuickLoad(fromShortcut = true, held = true)
            }
        }
        binding.haokeQuickSpeedButton?.let { btn ->
            attachFloatingDragAndClick(
                target = btn,
                widget = FloatingWidget.QUICK_SPEED,
                alwaysDraggable = false
            ) {
                if (HaokeLibraryStore.isTouchHapticEnabled(btn.context)) {
                    btn.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
                emulationActivity?.toggleFastForward()
            }
        }
        binding.haokeWiiShakeButton?.let { btn ->
            attachFloatingDragAndClick(
                target = btn,
                widget = FloatingWidget.WII_SHAKE,
                alwaysDraggable = false,
                onPressChanged = { pressed ->
                    if (pressed) {
                        if (HaokeLibraryStore.isTouchHapticEnabled(btn.context)) {
                            btn.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        }
                        emulationActivity?.setWiiShakePressed(true)
                    } else {
                        emulationActivity?.setWiiShakePressed(false)
                    }
                }
            ) {}
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.layoutEmulation) { _, windowInsets ->
            val cut = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
            cutoutInsetLeft = cut.left
            cutoutInsetTop = cut.top
            cutoutInsetRight = cut.right
            cutoutInsetBottom = cut.bottom
            applyAllFloatingWidgetPositions()
            motionPad?.place()
            windowInsets
        }
        binding.layoutEmulation.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyAllFloatingWidgetPositions()
        }
        listOfNotNull(
            binding.haokePerfHudPill,
            binding.haokeQuickSaveButton,
            binding.haokeQuickLoadButton,
            binding.haokeQuickSpeedButton,
            binding.haokeWiiShakeButton
        ).forEach { v ->
            v.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop)) {
                    applyAllFloatingWidgetPositions()
                }
            }
        }

        updateHaokeOverlaysVisibility()

        inputOverlay?.let { overlay ->
            fun syncSurface(resized: Boolean) {
                // Ignore old views after rotation or moving between a full screen and a split.
                if (_binding?.root !== view || inputOverlay !== overlay || !view.isAttachedToWindow)
                    return
                if (resized && NativeLibrary.IsGameMetadataValid() && NativeLibrary.IsRunning())
                    overlay.updateWindowSize()
                overlay.setSurfacePosition(
                    Rect(surfaceView.left - overlay.left, surfaceView.top - overlay.top,
                        surfaceView.right - overlay.left, surfaceView.bottom - overlay.top)
                )
            }
            view.post { syncSurface(false) }
            overlay.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                if (r > l && b > t && (r - l != or - ol || b - t != ob - ot)) {
                    syncSurface(true)
                }
            }
        }
    }

    override fun onDestroyView() {
        motionPad?.destroy()
        motionPad = null
        inputOverlay?.onDestroy()
        inputOverlay = null
        hudHandler.removeCallbacks(hudUpdater)
        perfHudDragHintToast?.cancel()
        perfHudDragHintToast = null
        super.onDestroyView()
        _binding = null
    }

    override fun onResume() {
        super.onResume()
        if (NativeLibrary.IsGameMetadataValid()) {
            inputOverlay?.refreshControls()
        }
        updateHaokeOverlaysVisibility()
        hudHandler.removeCallbacks(hudUpdater)
        if (HaokeLibraryStore.isPerfHudEnabled(requireContext())) {
            hudHandler.post(hudUpdater)
        }

        AfterDirectoryInitializationRunner().runWithLifecycle(viewLifecycleOwner) {
            emulationActivity?.let { run(it.isActivityRecreated) }
        }
    }

    override fun onPause() {
        cancelOverlayTouches()
        hudHandler.removeCallbacks(hudUpdater)
        if (NativeLibrary.IsRunningAndUnpaused() && !NativeLibrary.IsShowingAlertMessage()) {
            Log.debug("[EmulationFragment] Pausing emulation.")
            NativeLibrary.PauseEmulation(true)
        }
        super.onPause()
    }

    override fun onDestroy() {
        inputOverlay?.onDestroy()
        super.onDestroy()
    }

    override fun onDetach() {
        NativeLibrary.clearEmulationActivity()
        super.onDetach()
    }

    fun toggleInputOverlayVisibility(settings: Settings?) {
        BooleanSetting.MAIN_SHOW_INPUT_OVERLAY.setBoolean(
            settings!!, !BooleanSetting.MAIN_SHOW_INPUT_OVERLAY.boolean
        )

        inputOverlay?.refreshControls()
        updateHaokeOverlaysVisibility()
    }

    fun initInputPointer() = inputOverlay?.initTouchPointer()

    fun refreshInputOverlay() {
        emulationActivity?.cancelMotion()
        motionPad?.cancel()
        inputOverlay?.refreshControls()
        updateHaokeOverlaysVisibility()
    }

    fun updateHaokeOverlaysVisibility() {
        val b = _binding ?: return
        val ctx = context ?: return
        val editing = isConfiguringControls

        val perfOn = HaokeLibraryStore.isPerfHudEnabled(ctx)
        b.haokePerfHudPill?.visibility = if (perfOn) View.VISIBLE else View.GONE
        hudHandler.removeCallbacks(hudUpdater)
        if (perfOn) {
            hudHandler.post(hudUpdater)
        }

        val showTouch = BooleanSetting.MAIN_SHOW_INPUT_OVERLAY.boolean
        val savestatesEnabled = BooleanSetting.MAIN_ENABLE_SAVESTATES.boolean
        val quickOverlayOn = savestatesEnabled &&
            HaokeLibraryStore.isQuickSaveOverlayEnabled(ctx) &&
            (showTouch || editing)
        b.haokeQuickSaveButton?.visibility = if (quickOverlayOn) View.VISIBLE else View.GONE
        b.haokeQuickLoadButton?.visibility = if (quickOverlayOn) View.VISIBLE else View.GONE

        val quickSpeedOn = HaokeLibraryStore.isQuickSpeedOverlayEnabled(ctx) &&
            (showTouch || editing)
        b.haokeQuickSpeedButton?.visibility = if (quickSpeedOn) View.VISIBLE else View.GONE

        val isWii = NativeLibrary.IsGameMetadataValid() && NativeLibrary.IsEmulatingWii()
        val overlayType = if (isWii) InputOverlay.configuredControllerType else InputOverlay.OVERLAY_NONE
        val needShake = isWii &&
            (showTouch || editing) &&
            HaokeLibraryStore.isShakeShortcutEnabled(ctx) &&
            (overlayType == InputOverlay.OVERLAY_WIIMOTE ||
                overlayType == InputOverlay.OVERLAY_WIIMOTE_SIDEWAYS ||
                overlayType == InputOverlay.OVERLAY_WIIMOTE_NUNCHUK)
        b.haokeWiiShakeButton?.visibility = if (needShake) View.VISIBLE else View.GONE
        val compatible = overlayType == InputOverlay.OVERLAY_WIIMOTE ||
            overlayType == InputOverlay.OVERLAY_WIIMOTE_SIDEWAYS ||
            overlayType == InputOverlay.OVERLAY_WIIMOTE_NUNCHUK
        motionPad?.update(
            if (isWii) emulationActivity?.getCurrentGameIdOrFallback().orEmpty() else "",
            if (isWii) IntSetting.MAIN_OVERLAY_WII_CONTROLLER.int - 4 else -1,
            compatible && (showTouch || editing),
            overlayType == InputOverlay.OVERLAY_WIIMOTE_NUNCHUK, editing,
            currentFloatingScale(FloatingWidget.WII_SHAKE) *
                (if (resources.configuration.smallestScreenWidthDp >= 600) 1.12f else 1f),
            IntSetting.MAIN_CONTROL_OPACITY.int / 100f
        )

        applyFloatingWidgetsAppearance(editing)
        applyAllFloatingWidgetPositions()
    }

    private fun isPortraitOrientation(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    private fun floatingMarginPx(): Int =
        (8f * resources.displayMetrics.density).toInt().coerceAtLeast(8)

    private fun currentFloatingScale(widget: FloatingWidget): Float {
        if (widget == FloatingWidget.PERF_HUD) return 1.0f
        val rawScale = try {
            IntSetting.MAIN_CONTROL_SCALE.int
        } catch (_: Throwable) {
            50
        }
        return (0.75f + (rawScale / 100f) * 0.45f).coerceIn(0.80f, 1.30f)
    }

    private fun applyFloatingWidgetsAppearance(editing: Boolean) {
        val b = _binding ?: return
        val rawOpacity = try {
            IntSetting.MAIN_CONTROL_OPACITY.int
        } catch (_: Throwable) {
            50
        }
        // 屏幕快捷按钮透明度跟随原版按键透明度，但保留至少 35% 可见度防止找不着；编辑模式提亮方便拖拽
        val buttonAlpha = if (editing) 0.96f else (rawOpacity / 100f).coerceIn(0.35f, 1.0f)
        val buttonScale = currentFloatingScale(FloatingWidget.QUICK_SAVE)

        b.haokePerfHudPill?.apply {
            animate().cancel()
            setBackgroundResource(if (editing) R.drawable.bg_console_floating_edit else R.drawable.bg_console_hud_pill)
            alpha = if (editing) 0.96f else 0.92f
            scaleX = 1.0f
            scaleY = 1.0f
        }
        b.haokeQuickSaveButton?.apply {
            animate().cancel()
            setBackgroundResource(if (editing) R.drawable.bg_console_floating_edit else R.drawable.bg_console_quick_save)
            alpha = buttonAlpha
            scaleX = buttonScale
            scaleY = buttonScale
        }
        b.haokeQuickLoadButton?.apply {
            animate().cancel()
            setBackgroundResource(if (editing) R.drawable.bg_console_floating_edit else R.drawable.bg_console_quick_load)
            alpha = buttonAlpha
            scaleX = buttonScale
            scaleY = buttonScale
        }
        val ffActive = emulationActivity?.isFastForwardActive() == true
        val ffSpeedLabel = context?.let {
            HaokeLibraryStore.formatSpeedShort(HaokeLibraryStore.getFastForwardSpeed(it))
        } ?: "2x"
        b.haokeQuickSpeedButton?.apply {
            animate().cancel()
            setBackgroundResource(
                when {
                    editing -> R.drawable.bg_console_floating_edit
                    ffActive -> R.drawable.bg_console_quick_speed_active
                    else -> R.drawable.bg_console_quick_speed
                }
            )
            alpha = if (ffActive && !editing) maxOf(buttonAlpha, 0.92f) else buttonAlpha
            scaleX = buttonScale
            scaleY = buttonScale
        }
        b.haokeQuickSpeedLabel?.text = if (ffActive) {
            ffSpeedLabel
        } else {
            getString(R.string.haoke_overlay_quick_speed_short)
        }
        b.haokeWiiShakeButton?.apply {
            animate().cancel()
            setBackgroundResource(if (editing) R.drawable.bg_console_floating_edit else R.drawable.bg_console_shake_fab)
            alpha = buttonAlpha
            scaleX = buttonScale
            scaleY = buttonScale
        }
    }

    private fun applyAllFloatingWidgetPositions() {
        val b = _binding ?: return
        val ctx = context ?: return
        val container = b.layoutEmulation
        val cw = container.width
        val ch = container.height
        if (cw <= 0 || ch <= 0) return

        val portrait = isPortraitOrientation()
        val marginPx = floatingMarginPx()

        fun place(view: View?, widget: FloatingWidget) {
            if (view == null || view.visibility != View.VISIBLE) return
            val vw = view.width
            val vh = view.height
            if (vw <= 0 || vh <= 0) return
            val saved = HaokeOverlayLayoutStore.getPosition(ctx, widget, portrait)
            val pos = HaokeOverlayLayoutStore.computeClampedPosition(
                containerWidth = cw,
                containerHeight = ch,
                viewWidth = vw,
                viewHeight = vh,
                insetLeft = cutoutInsetLeft,
                insetTop = cutoutInsetTop,
                insetRight = cutoutInsetRight,
                insetBottom = cutoutInsetBottom,
                marginPx = marginPx,
                point = saved
            )
            view.x = pos.x
            view.y = pos.y
        }

        place(b.haokePerfHudPill, FloatingWidget.PERF_HUD)
        place(b.haokeQuickSaveButton, FloatingWidget.QUICK_SAVE)
        place(b.haokeQuickLoadButton, FloatingWidget.QUICK_LOAD)
        place(b.haokeQuickSpeedButton, FloatingWidget.QUICK_SPEED)
        place(b.haokeWiiShakeButton, FloatingWidget.WII_SHAKE)
    }

    private fun attachFloatingDragAndClick(
        target: View,
        widget: FloatingWidget,
        alwaysDraggable: Boolean,
        onPressChanged: ((Boolean) -> Unit)? = null,
        onClick: () -> Unit
    ) {
        val touchSlop = ViewConfiguration.get(target.context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startViewX = 0f
        var startViewY = 0f
        var dragging = false
        var pressDispatched = false
        val holdToConfirm = widget == FloatingWidget.QUICK_SAVE || widget == FloatingWidget.QUICK_LOAD
        if (holdToConfirm) {
            target.contentDescription = target.context.getString(if (widget == FloatingWidget.QUICK_SAVE)
                R.string.haoke_state_hold_cd_save else R.string.haoke_state_hold_cd_load)
        }
        var moved = false

        target.setOnTouchListener { v, event ->
            val canDrag = alwaysDraggable || isConfiguringControls
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startViewX = v.x
                    startViewY = v.y
                    dragging = false
                    moved = false
                    if (!isConfiguringControls) {
                        val baseScale = currentFloatingScale(widget)
                        v.animate().scaleX(baseScale * 0.92f).scaleY(baseScale * 0.92f).setDuration(70L).start()
                        if (onPressChanged != null) {
                            pressDispatched = true
                            onPressChanged(true)
                        }
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX - downRawX) > touchSlop || abs(event.rawY - downRawY) > touchSlop)
                        moved = true
                    if (!canDrag) return@setOnTouchListener true
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        if (pressDispatched) {
                            pressDispatched = false
                            onPressChanged?.invoke(false)
                        }
                        // 恢复因按下造成的缩放，顺滑拖动
                        applyFloatingWidgetsAppearance(isConfiguringControls)
                    }
                    if (dragging) {
                        val container = _binding?.layoutEmulation ?: return@setOnTouchListener true
                        val marginPx = floatingMarginPx()
                        val minX = (cutoutInsetLeft + marginPx).toFloat()
                        val maxX = (container.width - cutoutInsetRight - marginPx - v.width).toFloat().coerceAtLeast(minX)
                        val minY = (cutoutInsetTop + marginPx).toFloat()
                        val maxY = (container.height - cutoutInsetBottom - marginPx - v.height).toFloat().coerceAtLeast(minY)
                        v.x = (startViewX + dx).coerceIn(minX, maxX)
                        v.y = (startViewY + dy).coerceIn(minY, maxY)
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (pressDispatched) {
                        pressDispatched = false
                        onPressChanged?.invoke(false)
                    }
                    applyFloatingWidgetsAppearance(isConfiguringControls)
                    if (dragging) {
                        val container = _binding?.layoutEmulation
                        val ctx = context
                        if (container != null && ctx != null && container.width > 0 && container.height > 0) {
                            val normalized = HaokeOverlayLayoutStore.pixelToNormalized(
                                containerWidth = container.width,
                                containerHeight = container.height,
                                viewWidth = v.width,
                                viewHeight = v.height,
                                insetLeft = cutoutInsetLeft,
                                insetTop = cutoutInsetTop,
                                insetRight = cutoutInsetRight,
                                insetBottom = cutoutInsetBottom,
                                marginPx = floatingMarginPx(),
                                pixelX = v.x,
                                pixelY = v.y
                            )
                            HaokeOverlayLayoutStore.savePosition(ctx, widget, isPortraitOrientation(), normalized)
                        }
                        dragging = false
                    } else if (!isConfiguringControls) {
                        if (holdToConfirm && (moved || event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout())) {
                            if (!moved) Toast.makeText(v.context, R.string.haoke_state_hold, Toast.LENGTH_SHORT).show()
                        } else if (!moved || onPressChanged != null) {
                            v.performClick()
                            onClick()
                        }
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (pressDispatched) {
                        emulationActivity?.cancelMotion()
                        pressDispatched = false
                    }
                    applyFloatingWidgetsAppearance(isConfiguringControls)
                    dragging = false
                    true
                }

                else -> false
            }
        }
    }

    private fun updatePerfHudText() {
        val b = _binding ?: return
        val ctx = context ?: return
        val batteryIntent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tenths / 10.0f
        val speed = try {
            FloatSetting.MAIN_EMULATION_SPEED.float
        } catch (_: Throwable) {
            1.0f
        }
        val speedLabel = when {
            speed <= 0.05f -> "MAX"
            speed >= 2.5f -> "3x"
            speed >= 1.75f -> "2x"
            speed >= 1.25f -> "1.5x"
            else -> "1x"
        }
        b.haokePerfHudPill?.text = if (tenths > 0) {
            String.format(Locale.US, "%s · %.1f°C", speedLabel, tempC)
        } else {
            speedLabel
        }
    }

    fun captureSurfaceBitmap(preview: Boolean = false, onResult: (Bitmap?) -> Unit) {
        val b = _binding
        if (b == null) {
            onResult(null)
            return
        }
        val surfaceView = b.surfaceEmulation
        val w = surfaceView.width
        val h = surfaceView.height
        if (w <= 0 || h <= 0 || !surfaceView.holder.surface.isValid) {
            onResult(null)
            return
        }
        // PixelCopy scales to the supplied destination. Never allocate a full tablet frame
        // just to write a tiny save card. Gallery screenshots still use the native size.
        val (outWidth, outHeight) = if (preview)
            org.dolphinemu.dolphinemu.utils.HaokeDisplay.previewSize(w, h) else w to h
        val targetBitmap = try {
            Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            onResult(null)
            return
        }
        try {
            PixelCopy.request(
                surfaceView,
                targetBitmap,
                { copyResult ->
                    if (copyResult == PixelCopy.SUCCESS) {
                        onResult(targetBitmap)
                    } else {
                        targetBitmap.recycle()
                        onResult(null)
                    }
                },
                Handler(Looper.getMainLooper())
            )
        } catch (_: Throwable) {
            targetBitmap.recycle()
            onResult(null)
        }
    }

    fun refreshOverlayPointer() = inputOverlay?.refreshOverlayPointer()

    fun resetInputOverlay() {
        motionPad?.resetPositions()
        context?.let { HaokeOverlayLayoutStore.resetOrientation(it, isPortraitOrientation()) }
        inputOverlay?.resetButtonPlacement()
        updateHaokeOverlaysVisibility()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        // We purposely don't do anything here.
        // All work is done in surfaceChanged, which we are guaranteed to get even for surface creation.
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Log.debug("[EmulationFragment] Surface changed. Resolution: $width x $height")
        NativeLibrary.SurfaceChanged(holder.surface)
        if (runWhenSurfaceIsValid) {
            runWithValidSurface()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        cancelOverlayTouches()
        Log.debug("[EmulationFragment] Surface destroyed.")
        NativeLibrary.SurfaceDestroyed()
        runWhenSurfaceIsValid = true
    }

    fun stopEmulation() {
        Log.debug("[EmulationFragment] Stopping emulation.")
        NativeLibrary.StopEmulation()
    }

    fun startConfiguringControls() {
        cancelOverlayTouches()
        binding.doneControlConfig?.visibility = View.VISIBLE
        inputOverlay?.editMode = true
        updateHaokeOverlaysVisibility()
    }

    fun stopConfiguringControls() {
        cancelOverlayTouches()
        binding.doneControlConfig?.visibility = View.GONE
        inputOverlay?.editMode = false
        updateHaokeOverlaysVisibility()
    }

    val isConfiguringControls: Boolean
        get() = inputOverlay != null && inputOverlay!!.isInEditMode

    private fun run(isActivityRecreated: Boolean) {
        if (isActivityRecreated) {
            if (NativeLibrary.IsUninitialized()) {
                loadPreviousTemporaryState = true
            } else {
                loadPreviousTemporaryState = false
                deleteFile(temporaryStateFilePath)
            }
        } else {
            Log.debug("[EmulationFragment] activity resumed or fresh start")
            loadPreviousTemporaryState = false
            // activity resumed without being killed or this is the first run
            deleteFile(temporaryStateFilePath)
        }

        // If the surface is set, run now. Otherwise, wait for it to get set.
        if (NativeLibrary.HasSurface()) {
            runWithValidSurface()
        } else {
            runWhenSurfaceIsValid = true
        }
    }

    private fun runWithValidSurface() {
        runWhenSurfaceIsValid = false
        if (NativeLibrary.IsUninitialized()) {
            NativeLibrary.SetIsBooting()
            val emulationThread = Thread({
                // Don't load temporary saves when launching Netplay, this path can trigger
                // when a game starts due to orientation changes caused by a mismatch in menu
                // vs emulation activity orientations.
                val netplaySession = NetplayManager.activeSession
                if (loadPreviousTemporaryState && netplaySession?.isLaunching != true) {
                    Log.debug("[EmulationFragment] Starting emulation thread from previous state.")
                    val paths = requireNotNull(gamePaths) {
                        "Cannot start emulation without any game paths"
                    }
                    NativeLibrary.Run(paths, riivolution, temporaryStateFilePath, true)
                } else if (launchSystemMenu) {
                    Log.debug("[EmulationFragment] Starting emulation thread for the Wii Menu.")
                    NativeLibrary.RunSystemMenu()
                } else if (netplaySession?.isLaunching == true) {
                    Log.debug("[EmulationFragment] Starting emulation thread for Netplay.")
                    val paths = requireNotNull(gamePaths) {
                        "Cannot start emulation without any game paths"
                    }
                    lifecycleScope.launch {
                        netplaySession.stopGame.first()
                        stopEmulation()
                    }
                    netplaySession
                        .desyncMessages
                        .onEach { Toast.makeText(requireContext(), it.message(requireContext()), Toast.LENGTH_SHORT).show() }
                        .launchIn(lifecycleScope)
                    NativeLibrary.RunNetPlay(
                        paths,
                        riivolution,
                        netplaySession.consumeBootSessionData()
                    )
                } else {
                    Log.debug("[EmulationFragment] Starting emulation thread.")
                    val paths = requireNotNull(gamePaths) {
                        "Cannot start emulation without any game paths"
                    }
                    val autoState = initialSavestatePath
                    initialSavestatePath = null
                    if (!autoState.isNullOrBlank() && File(autoState).isFile) {
                        NativeLibrary.Run(paths, riivolution, autoState, false)
                    } else {
                        NativeLibrary.Run(paths, riivolution)
                    }
                }
                EmulationActivity.stopIgnoringLaunchRequests()
            }, "NativeEmulation")
            emulationThread.start()
        } else {
            if (!EmulationActivity.hasUserPausedEmulation && !NativeLibrary.IsShowingAlertMessage()) {
                Log.debug("[EmulationFragment] Resuming emulation.")
                NativeLibrary.UnPauseEmulation()
            }
        }
    }

    fun saveTemporaryState() = NativeLibrary.SaveStateAs(temporaryStateFilePath)

    private val temporaryStateFilePath: String
        get() = "${requireContext().filesDir}${File.separator}temp.sav"

    companion object {
        private const val KEY_GAMEPATHS = "gamepaths"
        private const val KEY_RIIVOLUTION = "riivolution"
        private const val KEY_SYSTEM_MENU = "systemMenu"
        private const val KEY_INITIAL_SAVESTATE = "initialSavestate"

        fun newInstance(
            gamePaths: Array<String>?,
            riivolution: Boolean,
            systemMenu: Boolean,
            initialSavestatePath: String? = null
        ): EmulationFragment {
            val args = Bundle()
            args.apply {
                putStringArray(KEY_GAMEPATHS, gamePaths)
                putBoolean(KEY_RIIVOLUTION, riivolution)
                putBoolean(KEY_SYSTEM_MENU, systemMenu)
                if (!initialSavestatePath.isNullOrBlank()) {
                    putString(KEY_INITIAL_SAVESTATE, initialSavestatePath)
                }
            }
            val fragment = EmulationFragment()
            fragment.arguments = args
            return fragment
        }

        private fun deleteFile(path: String) {
            try {
                val file = File(path)
                if (file.exists() && !file.delete()) {
                    Log.error("[EmulationFragment] Failed to delete ${file.absolutePath}")
                }
            } catch (ignored: Exception) {
            }
        }
    }
}
