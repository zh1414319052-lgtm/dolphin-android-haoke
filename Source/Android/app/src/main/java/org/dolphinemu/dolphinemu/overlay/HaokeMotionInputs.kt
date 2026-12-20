// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.overlay

import org.dolphinemu.dolphinemu.features.input.model.InputOverrider.ControlId

/** Independent actions can share axes. Removing one finger must recompute, not zero, that axis. */
class HaokeMotionInputs(private val write: (Int, Int, Double?) -> Unit) {
    enum class Action(val axis: Int = -1, val amount: Int = 0) {
        SHAKE, CENTER,
        SWING_LEFT(0, -1), SWING_RIGHT(0, 1), SWING_UP(1, 1), SWING_DOWN(1, -1),
        TILT_LEFT(2, -1), TILT_RIGHT(2, 1), TILT_FORWARD(3, 1), TILT_BACK(3, -1)
    }

    data class Key(val nunchuk: Boolean, val action: Action) {
        val token: String get() = (if (nunchuk) "n." else "w.") + action.name
        val pulseMs: Long get() = when {
            action == Action.SHAKE -> 300L
            action.axis in 0..1 -> 175L
            else -> 0L
        }
    }

    private val held = Array(4) { mutableSetOf<Key>() }
    private val combined = BooleanArray(4)

    fun set(index: Int, key: Key, pressed: Boolean) {
        if (index !in held.indices || key.action == Action.CENTER) return
        val keys = held[index]
        if (pressed) keys.add(key) else keys.remove(key)
        val axis = key.action.axis
        if (axis < 0) {
            refreshShake(index, key.nunchuk)
            return
        }
        val base = if (key.nunchuk) ControlId.NUNCHUK_SWING_X else ControlId.WIIMOTE_SWING_X
        val active = keys.filter { it.nunchuk == key.nunchuk && it.action.axis == axis }
        val amount = if (active.isEmpty()) null else active.sumOf { it.action.amount }.toDouble()
        write(index, base + axis, amount)
    }

    fun setCombined(index: Int, pressed: Boolean) {
        if (index !in held.indices) return
        combined[index] = pressed
        refreshShake(index, false)
        refreshShake(index, true)
    }

    private fun refreshShake(index: Int, nunchuk: Boolean) {
        val base = if (nunchuk) ControlId.NUNCHUK_SHAKE_X else ControlId.WIIMOTE_SHAKE_X
        val on = combined[index] || Key(nunchuk, Action.SHAKE) in held[index]
        for (i in 0..2) write(index, base + i, if (on) 1.0 else null)
    }

    fun cancelTouches() {
        for (port in held.indices) {
            for (key in held[port].toList()) set(port, key, false)
        }
    }
}
