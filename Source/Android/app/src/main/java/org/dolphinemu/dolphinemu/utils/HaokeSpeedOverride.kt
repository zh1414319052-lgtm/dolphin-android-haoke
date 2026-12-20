// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.utils

/** Only own the temporary layer. Null restores inheritance from game/base settings. */
class HaokeSpeedOverride {
    private var original: Float? = null
    private var applied: Float? = null
    val enabled: Boolean get() = applied != null

    fun enable(current: Float?, speed: Float, write: (Float?) -> Unit) {
        if (!enabled || current != applied) original = current
        write(speed)
        applied = speed
    }

    fun clear(current: Float?, write: (Float?) -> Unit) {
        // Do not undo an explicit speed change made in Settings in the meantime.
        if (enabled && current == applied) write(original)
        original = null
        applied = null
    }
}
