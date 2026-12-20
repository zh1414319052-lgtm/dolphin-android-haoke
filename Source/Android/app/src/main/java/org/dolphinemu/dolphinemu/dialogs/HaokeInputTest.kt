// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.dialogs

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import android.widget.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Observer
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.features.input.model.ControllerInterface
import org.dolphinemu.dolphinemu.features.input.model.CoreDevice
import org.dolphinemu.dolphinemu.features.input.model.controlleremu.EmulatedController
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import kotlin.math.abs

object HaokeInputTest {
    private fun column(name: String): Int {
        val s = name.lowercase()
        return when {
            s.contains("gyro") || s.contains("accel") || s.contains("rotation") ||
                s.contains("tilt") || s.contains("pitch") || s.contains("yaw") || s.startsWith("roll") || s.contains(" roll") -> 3
            s.contains("cursor") || s.startsWith("ir ") || s.startsWith("mouse ") ||
                s.startsWith("relative ") || s.startsWith("pointer") -> 2
            s.contains("axis") || s.contains("stick") || s.contains("trigger") ||
                s.contains("thumb") -> 1
            else -> 0
        }
    }

    fun show(activity: FragmentActivity) {
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val wii = !NativeLibrary.IsGameMetadataValid() || NativeLibrary.IsEmulatingWii()
        val initial = if (wii) (IntSetting.MAIN_OVERLAY_WII_CONTROLLER.int - 4).coerceIn(0, 3)
            else 4 + IntSetting.MAIN_OVERLAY_GC_CONTROLLER.int.coerceIn(0, 3)
        val port = Spinner(activity).apply {
            val ports = List(8) { (if (it < 4) "Wii  " else "GameCube  ") + (it % 4 + 1) + "P" }
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, ports)
            setSelection(initial)
        }
        root.addView(port)
        val status = TextView(activity).apply { setPadding(0, pad / 2, 0, pad / 2) }
        root.addView(status)
        val titles = listOf(R.string.haoke_probe_keys, R.string.haoke_probe_sticks,
            R.string.haoke_probe_ir, R.string.haoke_probe_motion)
        val captions = titles.map { TextView(activity) }
        val bars = List(4) { i ->
            root.addView(captions[i])
            ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).also {
                root.addView(it, LinearLayout.LayoutParams(-1, pad))
            }
        }
        root.addView(TextView(activity).apply { setText(R.string.haoke_probe_help) })
        HaokeFonts.applyTree(root)
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.haoke_probe_title)
            .setView(ScrollView(activity).apply { addView(root) })
            .setNegativeButton(android.R.string.ok, null)
            .setNeutralButton(R.string.haoke_probe_zero, null).show()

        // Sample device controls directly. Never evaluate a user's toggle expressions.
        var previous = -1
        var inputs = emptyArray<CoreDevice.Control>()
        var groups = intArrayOf()
        var neutral = doubleArrayOf()
        val values = IntArray(4)
        val window = checkNotNull(dialog.window)
        val original = checkNotNull(window.callback)
        window.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.isFromSource(InputDevice.SOURCE_GAMEPAD) && event.keyCode != KeyEvent.KEYCODE_BACK) {
                    ControllerInterface.dispatchKeyEvent(event)
                    return true
                }
                return original.dispatchKeyEvent(event)
            }

            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
                    ControllerInterface.dispatchGenericMotionEvent(event)
                    return true
                }
                return original.dispatchGenericMotionEvent(event)
            }
        }
        val changes = Observer<Int> { previous = -1 }
        ControllerInterface.devicesChanged.observe(activity, changes)
        dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener { previous = -1 }
        val poll = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                if (window.decorView.hasWindowFocus()) {
                    val n = port.selectedItemPosition
                    if (previous != n && n in 0..7) {
                        previous = n
                        val index = n % 4
                        val remote = n < 4
                        val source = if (remote) IntSetting.getSettingForWiimoteSource(index).int
                            else IntSetting.getSettingForSIDevice(index).int
                        val controller = if (remote) EmulatedController.getWiimote(index)
                            else EmulatedController.getGcPad(index)
                        val name = controller.getDefaultDevice()
                        val device = if (name.isEmpty()) null else ControllerInterface.getDevice(name)
                        val kind = when {
                            source == 0 -> R.string.haoke_probe_disabled
                            !remote -> R.string.haoke_probe_gc
                            source == 2 -> R.string.haoke_probe_real
                            EmulatedController.getSelectedWiimoteAttachment(index) == 1 -> R.string.haoke_wii_preset_nunchuk
                            EmulatedController.getSelectedWiimoteAttachment(index) == 2 -> R.string.haoke_wii_preset_classic
                            EmulatedController.getSidewaysWiimoteSetting(index).getBooleanValue() -> R.string.haoke_wii_preset_sideways
                            else -> R.string.haoke_probe_remote
                        }
                        val caption = activity.getString(kind)
                        status.text = caption + "\n" + (name.ifBlank { activity.getString(R.string.haoke_probe_unset) }) +
                            if (device == null) " · " + activity.getString(R.string.haoke_probe_missing) else ""
                        inputs = device?.getInputs() ?: emptyArray()
                        groups = IntArray(inputs.size) { column(inputs[it].getName()) }
                        neutral = DoubleArray(inputs.size) { inputs[it].getState() }
                        for (i in titles.indices) captions[i].text = activity.getString(titles[i]) +
                            if (i !in groups) " · " + activity.getString(R.string.haoke_probe_missing) else ""
                    }
                    values.fill(0)
                    for (i in inputs.indices) {
                        val delta = abs(inputs[i].getState() - neutral[i])
                        if (delta.isFinite()) values[groups[i]] =
                            maxOf(values[groups[i]], (delta * 100).toInt().coerceIn(0, 100))
                    }
                    for (i in values.indices) bars[i].progress = values[i]
                }
                root.postDelayed(this, 70L)
            }
        }
        dialog.setOnDismissListener {
            root.removeCallbacks(poll)
            ControllerInterface.devicesChanged.removeObserver(changes)
            window.callback = original
        }
        root.post(poll)
    }
}
