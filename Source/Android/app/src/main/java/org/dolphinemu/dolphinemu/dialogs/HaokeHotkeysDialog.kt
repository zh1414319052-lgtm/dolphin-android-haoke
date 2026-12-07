// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.dialogs

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.DialogHaokeHotkeysBinding
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.features.settings.model.NativeConfig
import org.dolphinemu.dolphinemu.utils.AppLanguage
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager.HotkeyAction
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager.HotkeyBinding
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import org.dolphinemu.dolphinemu.utils.HaokeMotion
import kotlin.math.max

/**
 * 浩科版「快捷键与屏幕悬浮键设置」弹窗：
 * - 一键开关屏幕上的「快存 / 快读」虚拟按键；
 * - 选择快捷存读档目标槽位（默认原版快速槽位 10，也可选带缩略图的槽位 1~6）；
 * - 录制实体手柄 / 掌机 / 键盘 / 音量键的单键或双键组合快捷键（兼容纯模拟扳机 L2/R2）。
 */
object HaokeHotkeysDialog {
    private val slotIndices = intArrayOf(
        HaokeLibraryStore.DEFAULT_QUICK_STATE_SLOT,
        0, 1, 2, 3, 4, 5
    )

    private val speedOptions = floatArrayOf(1.5f, 2.0f, 3.0f, 0.0f)

    fun ensureSavestatesEnabledIfNeeded(context: Context): Boolean {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) return false
        return try {
            if (!BooleanSetting.MAIN_ENABLE_SAVESTATES.boolean) {
                BooleanSetting.MAIN_ENABLE_SAVESTATES.setBoolean(NativeConfig.LAYER_BASE, true)
                NativeConfig.save(NativeConfig.LAYER_BASE)
                Toast.makeText(
                    context,
                    R.string.haoke_toast_savestates_auto_enabled,
                    Toast.LENGTH_SHORT
                ).show()
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun show(context: Context, onChanged: (() -> Unit)? = null) {
        val inflater = LayoutInflater.from(context)
        val binding = DialogHaokeHotkeysBinding.inflate(inflater)
        val zh = isChineseUi(context)

        binding.switchQuickSaveOverlay.isChecked = HaokeLibraryStore.isQuickSaveOverlayEnabled(context)
        binding.switchQuickSaveOverlay.setOnCheckedChangeListener { _, isChecked ->
            HaokeLibraryStore.setQuickSaveOverlayEnabled(context, isChecked)
            if (isChecked) {
                ensureSavestatesEnabledIfNeeded(context)
            }
            onChanged?.invoke()
        }
        binding.rowQuickOverlayToggle.setOnClickListener {
            binding.switchQuickSaveOverlay.toggle()
        }

        binding.switchQuickSpeedOverlay.isChecked = HaokeLibraryStore.isQuickSpeedOverlayEnabled(context)
        binding.switchQuickSpeedOverlay.setOnCheckedChangeListener { _, isChecked ->
            HaokeLibraryStore.setQuickSpeedOverlayEnabled(context, isChecked)
            onChanged?.invoke()
        }
        binding.rowQuickSpeedToggle.setOnClickListener {
            binding.switchQuickSpeedOverlay.toggle()
        }

        fun refreshSlotLabel() {
            val slot = HaokeLibraryStore.getQuickStateSlot(context)
            binding.textQuickSlotValue.text = formatQuickSlotLabel(context, slot)
        }
        refreshSlotLabel()
        HaokeMotion.attachHardwarePress(binding.textQuickSlotValue, 0.94f)
        binding.rowQuickSlotPicker.setOnClickListener {
            showSlotPickerDialog(context) {
                refreshSlotLabel()
                onChanged?.invoke()
            }
        }

        fun refreshSpeedLabel() {
            val speed = HaokeLibraryStore.getFastForwardSpeed(context)
            binding.textSpeedMultiplierValue.text = HaokeLibraryStore.formatSpeedShort(speed)
        }
        refreshSpeedLabel()
        HaokeMotion.attachHardwarePress(binding.textSpeedMultiplierValue, 0.94f)
        binding.rowSpeedMultiplierPicker.setOnClickListener {
            showSpeedPickerDialog(context) {
                refreshSpeedLabel()
                onChanged?.invoke()
            }
        }

        val chipViews = LinkedHashMap<HotkeyAction, TextView>()
        val density = context.resources.displayMetrics.density
        val inkColor = ContextCompat.getColor(context, R.color.haoke_console_ink)
        val mutedColor = ContextCompat.getColor(context, R.color.haoke_console_muted)
        val dividerColor = ContextCompat.getColor(context, R.color.haoke_console_border_mid)

        fun refreshHotkeyRows() {
            for (action in HotkeyAction.entries) {
                val chip = chipViews[action] ?: continue
                val b = HaokeHotkeyManager.getBinding(context, action)
                if (b != null && b.isValid) {
                    chip.text = HaokeHotkeyManager.formatBinding(b, zh)
                    chip.setBackgroundResource(R.drawable.bg_console_chip_selected)
                    chip.setTextColor(Color.WHITE)
                } else {
                    chip.setText(R.string.haoke_hotkeys_unbound)
                    chip.setBackgroundResource(R.drawable.bg_console_chip_normal)
                    chip.setTextColor(mutedColor)
                }
            }
        }

        binding.layoutHotkeyRows.removeAllViews()
        HotkeyAction.entries.forEachIndexed { idx, action ->
            if (idx > 0) {
                val divider = View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        max(1, (1f * density).toInt())
                    )
                    setBackgroundColor(dividerColor)
                }
                binding.layoutHotkeyRows.addView(divider)
            }

            val row = LinearLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (42f * density).toInt()
                setPadding(0, (4f * density).toInt(), 0, (4f * density).toInt())
                isClickable = true
                isFocusable = true
            }

            val titleTv = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10f * density).toInt()
                }
                setText(actionLabelRes(action))
                setTextColor(inkColor)
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
            }

            val chipTv = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (30f * density).toInt()
                )
                minWidth = (76f * density).toInt()
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding((10f * density).toInt(), 0, (10f * density).toInt(), 0)
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
            }

            row.addView(titleTv)
            row.addView(chipTv)
            chipViews[action] = chipTv
            HaokeMotion.attachHardwarePress(chipTv, 0.94f)
            row.setOnClickListener {
                showCaptureDialog(context, action, zh) {
                    refreshHotkeyRows()
                    onChanged?.invoke()
                }
            }
            binding.layoutHotkeyRows.addView(row)
        }

        refreshHotkeyRows()
        HaokeFonts.applyTree(binding.root)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.haoke_hotkeys_dialog_title)
            .setView(binding.root)
            .setNeutralButton(R.string.haoke_hotkeys_clear_all) { _, _ ->
                HaokeHotkeyManager.clearAllBindings(context)
                Toast.makeText(context, R.string.haoke_hotkeys_cleared_all, Toast.LENGTH_SHORT).show()
                onChanged?.invoke()
            }
            .setPositiveButton(R.string.emulation_done, null)
            .create()
        dialog.show()
    }

    private fun showSpeedPickerDialog(context: Context, onSelected: () -> Unit) {
        val current = HaokeLibraryStore.getFastForwardSpeed(context)
        val labels = arrayOf(
            context.getString(R.string.haoke_speed_15x),
            context.getString(R.string.haoke_speed_2x),
            context.getString(R.string.haoke_speed_3x),
            context.getString(R.string.haoke_speed_max)
        )
        val checked = speedOptions.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
            .coerceAtLeast(1)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.haoke_hotkeys_speed_multiplier_title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                HaokeLibraryStore.setFastForwardSpeed(context, speedOptions[which])
                onSelected()
                d.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showSlotPickerDialog(context: Context, onSelected: () -> Unit) {
        val current = HaokeLibraryStore.getQuickStateSlot(context)
        val labels = slotIndices.map { formatQuickSlotLabel(context, it) }.toTypedArray()
        val checked = slotIndices.indexOf(current).coerceAtLeast(0)
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.haoke_hotkeys_quick_slot_title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                HaokeLibraryStore.setQuickStateSlot(context, slotIndices[which])
                onSelected()
                d.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCaptureDialog(
        context: Context,
        action: HotkeyAction,
        zh: Boolean,
        onUpdated: () -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        val inkColor = ContextCompat.getColor(context, R.color.haoke_console_ink)
        val mutedColor = ContextCompat.getColor(context, R.color.haoke_console_muted)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                (20f * density).toInt(),
                (14f * density).toInt(),
                (20f * density).toInt(),
                (8f * density).toInt()
            )
        }

        val descTv = TextView(context).apply {
            setText(R.string.haoke_hotkeys_capture_prompt)
            setTextColor(mutedColor)
            textSize = 13f
        }

        val currentBinding = HaokeHotkeyManager.getBinding(context, action)
        val previewTv = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (56f * density).toInt()
            ).apply {
                topMargin = (14f * density).toInt()
            }
            setBackgroundResource(R.drawable.bg_console_recessed_field)
            gravity = Gravity.CENTER
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(inkColor)
            text = if (currentBinding != null && currentBinding.isValid) {
                HaokeHotkeyManager.formatBinding(currentBinding, zh)
            } else {
                context.getString(R.string.haoke_hotkeys_capture_waiting)
            }
        }

        val subHintTv = TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8f * density).toInt()
            }
            gravity = Gravity.CENTER
            textSize = 11.5f
            setTextColor(mutedColor)
            setText(R.string.haoke_hotkeys_capture_combo_tip)
        }

        container.addView(descTv)
        container.addView(previewTv)
        container.addView(subHintTv)
        HaokeFonts.applyTree(container)

        val actionName = context.getString(actionLabelRes(action))
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.haoke_hotkeys_capture_title, actionName))
            .setView(container)
            .setNeutralButton(R.string.haoke_hotkeys_clear_one) { _, _ ->
                HaokeHotkeyManager.setBinding(context, action, null)
                onUpdated()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()

        var finished = false
        var firstKey = 0
        var analogL2Down = false
        var analogR2Down = false

        fun commitBinding(binding: HotkeyBinding) {
            if (finished) return
            finished = true
            val replaced = HaokeHotkeyManager.setBinding(context, action, binding)
            val label = HaokeHotkeyManager.formatBinding(binding, zh)
            val msg = if (replaced != null) {
                context.getString(
                    R.string.haoke_hotkeys_bound_replaced,
                    actionName,
                    label,
                    context.getString(actionLabelRes(replaced))
                )
            } else {
                context.getString(R.string.haoke_hotkeys_bound_ok, actionName, label)
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            onUpdated()
            dialog.dismiss()
        }

        fun handleCaptureKeyDown(keyCode: Int) {
            if (finished || !HaokeHotkeyManager.isBindableKeyCode(keyCode)) return
            if (firstKey == 0) {
                firstKey = keyCode
                previewTv.text = "${HaokeHotkeyManager.formatKeyCode(keyCode, zh)} + …"
                subHintTv.setText(R.string.haoke_hotkeys_capture_release_or_second)
            } else if (keyCode != firstKey) {
                commitBinding(HotkeyBinding(primaryKeyCode = keyCode, modifierKeyCode = firstKey))
            }
        }

        fun handleCaptureKeyUp(keyCode: Int) {
            if (finished) return
            if (firstKey != 0 && keyCode == firstKey) {
                commitBinding(HotkeyBinding(primaryKeyCode = firstKey))
            }
        }

        dialog.show()
        attachWindowInputInterceptor(
            dialog = dialog,
            onKey = { event ->
                if (!HaokeHotkeyManager.isBindableKeyCode(event.keyCode)) {
                    false
                } else if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount == 0) {
                        handleCaptureKeyDown(event.keyCode)
                    }
                    true
                } else if (event.action == KeyEvent.ACTION_UP) {
                    handleCaptureKeyUp(event.keyCode)
                    true
                } else {
                    true
                }
            },
            onGenericMotion = { event ->
                val left = max(
                    event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
                    event.getAxisValue(MotionEvent.AXIS_BRAKE)
                )
                val right = max(
                    event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
                    event.getAxisValue(MotionEvent.AXIS_GAS)
                )
                var handled = false
                if (!analogL2Down && left >= HaokeHotkeyManager.ANALOG_TRIGGER_PRESS_THRESHOLD) {
                    analogL2Down = true
                    handleCaptureKeyDown(KeyEvent.KEYCODE_BUTTON_L2)
                    handled = true
                } else if (analogL2Down && left <= HaokeHotkeyManager.ANALOG_TRIGGER_RELEASE_THRESHOLD) {
                    analogL2Down = false
                    handleCaptureKeyUp(KeyEvent.KEYCODE_BUTTON_L2)
                    handled = true
                }
                if (!analogR2Down && right >= HaokeHotkeyManager.ANALOG_TRIGGER_PRESS_THRESHOLD) {
                    analogR2Down = true
                    handleCaptureKeyDown(KeyEvent.KEYCODE_BUTTON_R2)
                    handled = true
                } else if (analogR2Down && right <= HaokeHotkeyManager.ANALOG_TRIGGER_RELEASE_THRESHOLD) {
                    analogR2Down = false
                    handleCaptureKeyUp(KeyEvent.KEYCODE_BUTTON_R2)
                    handled = true
                }
                handled
            }
        )
    }

    private fun attachWindowInputInterceptor(
        dialog: AlertDialog,
        onKey: (KeyEvent) -> Boolean,
        onGenericMotion: (MotionEvent) -> Boolean
    ) {
        val window = dialog.window ?: return
        val base = window.callback ?: return
        window.callback = object : Window.Callback by base {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (onKey(event)) return true
                return base.dispatchKeyEvent(event)
            }

            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                if (onGenericMotion(event)) return true
                return base.dispatchGenericMotionEvent(event)
            }
        }
    }

    @StringRes
    fun actionLabelRes(action: HotkeyAction): Int = when (action) {
        HotkeyAction.QUICK_SAVE -> R.string.haoke_hotkey_action_quick_save
        HotkeyAction.QUICK_LOAD -> R.string.haoke_hotkey_action_quick_load
        HotkeyAction.TOGGLE_FAST_FORWARD -> R.string.haoke_hotkey_action_fast_forward
        HotkeyAction.WII_SHAKE -> R.string.haoke_hotkey_action_wii_shake
        HotkeyAction.TAKE_SCREENSHOT -> R.string.haoke_hotkey_action_screenshot
        HotkeyAction.TOGGLE_MENU -> R.string.haoke_hotkey_action_toggle_menu
    }

    fun formatQuickSlotLabel(context: Context, slotIndex: Int): String =
        if (slotIndex == HaokeLibraryStore.DEFAULT_QUICK_STATE_SLOT) {
            context.getString(R.string.haoke_hotkeys_slot_quick_default)
        } else {
            context.getString(R.string.haoke_state_slot_number, slotIndex + 1)
        }

    private fun isChineseUi(context: Context): Boolean =
        AppLanguage.current(context) == AppLanguage.SIMPLIFIED_CHINESE
}
