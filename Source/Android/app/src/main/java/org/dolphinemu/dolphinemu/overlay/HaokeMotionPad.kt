// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.overlay.HaokeMotionInputs.Action
import org.dolphinemu.dolphinemu.overlay.HaokeMotionInputs.Key
import org.dolphinemu.dolphinemu.utils.HaokeFonts
import org.dolphinemu.dolphinemu.utils.HaokeLibraryStore
import kotlin.math.roundToInt

/** Split motion events route each finger either to a key or to the existing touch overlay. */
class HaokeMotionPad(
    private val root: FrameLayout,
    private val inputs: HaokeMotionInputs,
    private val center: () -> Unit
) {
    private val context = root.context
    private val prefs = context.getSharedPreferences("haoke_motion_v1", Context.MODE_PRIVATE)
    private val buttons = linkedMapOf<Key, TextView>()
    private val pulses = Handler(Looper.getMainLooper())
    private val releases = mutableMapOf<Key, Runnable>()
    private var game = ""
    private var port = -1
    private var nunchuk = false
    private var editing = false
    private var menu: AlertDialog? = null
    private var ready = false
    private var scale = 1f
    private var opacity = 1f
    private fun dp(size: Int) = (size * context.resources.displayMetrics.density).roundToInt()
    private val add = TextView(context).apply {
        text = context.getString(R.string.haoke_motion_edit)
        setTextColor(Color.WHITE)
        HaokeFonts.apply(this, 700)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(16), 0, dp(16), 0)
        background = surface(true)
        visibility = View.GONE
        isFocusable = true
        setOnClickListener { choose() }
    }

    init {
        root.isMotionEventSplittingEnabled = true
        root.addView(add, FrameLayout.LayoutParams(-2, dp(44), Gravity.CENTER).apply {
            topMargin = dp(116)
        })
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
    }

    private fun surface(active: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        setColor(if (active) 0xEE006F80.toInt() else 0xCC102C42.toInt())
        setStroke(dp(1).coerceAtLeast(1), if (active) 0xFF9AFAEE.toInt() else 0xCC8DDCE4.toInt())
    }

    private fun choices() = buildList {
        Action.entries.forEach { add(Key(false, it)) }
        if (nunchuk) Action.entries.filterNot { it == Action.CENTER }.forEach { add(Key(true, it)) }
    }

    private fun label(key: Key, full: Boolean): String {
        fun str(id: Int) = context.getString(id)
        val type = when (key.action) {
            Action.SHAKE -> R.string.haoke_motion_shake
            Action.CENTER -> R.string.haoke_motion_center
            else -> if (key.action.axis < 2) R.string.haoke_motion_swing else R.string.haoke_motion_tilt
        }
        val direction = when (key.action) {
            Action.SWING_LEFT, Action.TILT_LEFT -> "←" to R.string.haoke_motion_left
            Action.SWING_RIGHT, Action.TILT_RIGHT -> "→" to R.string.haoke_motion_right
            Action.SWING_UP -> "↑" to R.string.haoke_motion_up
            Action.SWING_DOWN -> "↓" to R.string.haoke_motion_down
            Action.TILT_FORWARD -> "↑" to R.string.haoke_motion_forward
            Action.TILT_BACK -> "↓" to R.string.haoke_motion_back
            else -> null
        }
        val suffix = direction?.let { " " + if (full) str(it.second) else it.first } ?: ""
        val text = str(type) + suffix
        if (full) return str(if (key.nunchuk) R.string.haoke_motion_nunchuk else R.string.haoke_motion_remote) +
            " · " + text
        return if (key.nunchuk) context.getString(R.string.haoke_motion_badge, text) else text
    }

    fun choose() {
        if (!ready) {
            Toast.makeText(context, R.string.haoke_motion_inactive, Toast.LENGTH_LONG).show()
            return
        }
        if (menu?.isShowing == true) return
        cancel()
        val choices = choices()
        val selected = prefs.getStringSet(game, emptySet()).orEmpty().toMutableSet()
        val checked = BooleanArray(choices.size) { choices[it].token in selected }
        val current = game
        menu = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.haoke_motion_title, game))
            .setMultiChoiceItems(choices.map { label(it, true) }.toTypedArray(), checked) { _, i, on ->
                if (on) selected.add(choices[i].token) else selected.remove(choices[i].token)
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (current == game && ready) {
                    prefs.edit().putStringSet(current, selected).apply()
                    rebuild()
                    Toast.makeText(context, R.string.haoke_motion_tip, Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton(R.string.haoke_motion_reset) { _, _ -> resetPositions() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun update(id: String, controller: Int, visible: Boolean, hasNunchuk: Boolean,
               edit: Boolean, size: Float, alpha: Float) {
        val show = visible && controller in 0..3 && id.isNotBlank()
        if (game == id && controller == port && show == ready && editing == edit &&
            hasNunchuk == nunchuk && size.coerceIn(0.8f, 1.45f) == scale && opacity == alpha.coerceIn(0.35f, 1f)) return
        cancel()
        menu?.dismiss()
        game = id
        port = controller
        ready = show
        nunchuk = hasNunchuk
        editing = edit
        scale = size.coerceIn(0.8f, 1.45f)
        opacity = alpha.coerceIn(0.35f, 1f)
        rebuild()
    }

    private fun rebuild() {
        cancel()
        buttons.values.forEach { root.removeView(it) }
        buttons.clear()
        add.visibility = if (ready && editing) View.VISIBLE else View.GONE
        if (!ready) return
        val saved = prefs.getStringSet(game, emptySet()).orEmpty()
        for (key in choices().filter { it.token in saved }) {
            val button = TextView(context).apply {
                text = label(key, false)
                contentDescription = label(key, true)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                isSingleLine = true
                textSize = 13f * scale
                HaokeFonts.apply(this, 700)
                background = surface(editing)
                alpha = if (editing) 1f else opacity
                setPadding(dp(8), 0, dp(8), 0)
                isClickable = true
                minWidth = (dp(62) * scale).roundToInt()
            }
            buttons[key] = button
            attach(key, button)
            root.addView(button, FrameLayout.LayoutParams(-2, (dp(48) * scale).roundToInt()))
        }
        add.bringToFront()
        if (editing) root.findViewById<View>(R.id.done_control_config)?.bringToFront()
        root.post { place() }
    }

    private fun prefix() = "pos." + game + (if (root.width < root.height) ".port." else ".land.")

    fun resetPositions() {
        if (game.isBlank()) return
        val keys = prefs.all.keys.filter { it.startsWith(prefix()) }
        prefs.edit().apply { keys.forEach { remove(it) } }.apply()
        place()
    }

    private fun bounds(v: View): FloatArray {
        val cut = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.displayCutout())
        val minX = dp(6) + (cut?.left ?: 0)
        val minY = dp(6) + (cut?.top ?: 0)
        val maxX = root.width - v.width - dp(6) - (cut?.right ?: 0)
        val maxY = root.height - v.height - dp(6) - (cut?.bottom ?: 0)
        return floatArrayOf(minX.toFloat(), minY.toFloat(), (maxX - minX).coerceAtLeast(1).toFloat(),
            (maxY - minY).coerceAtLeast(1).toFloat())
    }

    fun place() {
        if (root.width == 0 || root.height == 0) return
        val portrait = root.width < root.height
        val wide = context.resources.configuration.smallestScreenWidthDp >= 600
        // Two thumb groups leave the center of a big tablet usable for the Wii pointer.
        val grouped = wide && buttons.size <= 8
        val columns = if (grouped) 4 else if (portrait) 3 else 5
        val rows = (buttons.size + columns - 1) / columns
        buttons.entries.forEachIndexed { i, (key, view) ->
            val base = prefix() + key.token
            val bounds = bounds(view)
            val defaultX = when {
                grouped -> floatArrayOf(0.78f, 0.61f, 0.22f, 0.39f)[i % columns]
                portrait -> 0.85f - (i % columns) * 0.34f
                else -> 0.76f - (i % columns) * 0.13f
            }
            val defaultY = when {
                portrait -> {
                    // Keep the last row above the Remote's minus, home and plus controls (42%).
                    val lastTop = root.height * 0.41f - view.height
                    val step = minOf(view.height + dp(6).toFloat(),
                        (lastTop - bounds[1]) / (rows - 1).coerceAtLeast(1))
                    (lastTop - (rows - 1 - i / columns) * step - bounds[1]) / bounds[3]
                }
                grouped -> 0.16f + (i / columns) * 0.16f
                else -> 0.18f + (i / columns) * 0.19f
            }
            val x = prefs.getFloat("$base.x", defaultX)
            val y = prefs.getFloat("$base.y", defaultY)
            view.x = bounds[0] + bounds[2] * x.coerceIn(0f, 1f)
            view.y = bounds[1] + bounds[3] * y.coerceIn(0f, 1f)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attach(key: Key, view: TextView) {
        var dx = 0f
        var dy = 0f
        var start = 0L
        var owner = -1
        val idle = surface(editing)
        val active = surface(true)
        fun down() {
            releases.remove(key)?.let(pulses::removeCallbacks)
            start = SystemClock.uptimeMillis()
            view.background = active
            if (HaokeLibraryStore.isTouchHapticEnabled(context))
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (key.action == Action.CENTER) center() else inputs.set(port, key, true)
        }
        fun release(now: Boolean) {
            releases.remove(key)?.let(pulses::removeCallbacks)
            val remaining = key.pulseMs - (SystemClock.uptimeMillis() - start)
            val end = Runnable {
                releases.remove(key)
                view.background = idle
                inputs.set(port, key, false)
            }
            if (now || remaining <= 0) end.run() else {
                releases[key] = end
                pulses.postDelayed(end, remaining)
            }
        }
        view.setOnClickListener {
            if (!editing && ready && owner == -1) { down(); release(false) }
        }
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    owner = event.getPointerId(0)
                    dx = event.rawX - view.x
                    dy = event.rawY - view.y
                    if (!editing) down()
                }
                MotionEvent.ACTION_MOVE -> if (owner != -1 && editing) {
                    val b = bounds(view)
                    view.x = (event.rawX - dx).coerceIn(b[0], b[0] + b[2])
                    view.y = (event.rawY - dy).coerceIn(b[1], b[1] + b[3])
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(event.actionIndex) != owner) return@setOnTouchListener true
                    owner = -1
                    if (editing) {
                        val b = bounds(view)
                        val base = prefix() + key.token
                        prefs.edit().putFloat("$base.x", (view.x - b[0]) / b[2])
                            .putFloat("$base.y", (view.y - b[1]) / b[3]).apply()
                    } else release(false)
                }
                MotionEvent.ACTION_CANCEL -> {
                    owner = -1
                    if (editing) place() else release(true)
                }
            }
            true
        }
    }

    fun cancel() {
        pulses.removeCallbacksAndMessages(null)
        releases.clear()
        inputs.cancelTouches()
        buttons.values.forEach { it.background = surface(editing) }
    }

    fun destroy() {
        cancel()
        menu?.dismiss()
        menu = null
        ready = false
    }
}
