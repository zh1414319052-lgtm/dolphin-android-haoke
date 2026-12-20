// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.utils

import kotlin.math.roundToInt

/** Dimensions are for this window, which can be smaller than the physical tablet. */
object HaokeDisplay {
    private fun cellWidth(density: Float, fontScale: Float, tablet: Boolean) =
        (if (tablet) 164f else 144f) * density * fontScale.coerceIn(1f, 1.5f)

    // The panel has 16 dp outer margins and 14 dp inner padding on both sides.
    // Drop the menu before it would squeeze the six cards into one tall column.
    fun singlePane(
        width: Int, menuWidth: Int, density: Float, fontScale: Float = 1f, tablet: Boolean = false
    ): Boolean = width - menuWidth < 60f * density + 2 * cellWidth(density, fontScale, tablet)

    // Keep the six slots in complete rows. With large fonts, give the time label more room.
    fun slotColumns(widthPx: Int, density: Float, fontScale: Float, tablet: Boolean): Int {
        val cell = cellWidth(density, fontScale, tablet)
        return when {
            widthPx >= 3 * cell -> 3
            widthPx >= 2 * cell -> 2
            else -> 1
        }
    }

    fun previewSize(width: Int, height: Int): Pair<Int, Int> {
        require(width > 0 && height > 0)
        val scale = minOf(1f, 320f / width, 240f / height)
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    // A first launch during rotation can pair portrait keys with landscape measurements.
    // The key identifies the coordinate system even before the new window is laid out.
    fun controlReference(
        portrait: Boolean, refX: Float, refY: Float, fallbackWidth: Int, fallbackHeight: Int
    ): Pair<Float, Float> {
        val valid = refX.isFinite() && refY.isFinite() && refX > 0f && refY > 0f
        val x = if (valid) refX else fallbackWidth.coerceAtLeast(1).toFloat()
        val y = if (valid) refY else fallbackHeight.coerceAtLeast(1).toFloat()
        return if ((x < y) == portrait) x to y else y to x
    }

    fun coordinate(raw: Float, reference: Float, extent: Int, control: Int,
                   startInset: Int = 0, endInset: Int = 0): Int {
        val min = startInset.coerceIn(0, (extent - control).coerceAtLeast(0))
        val max = (extent - control - endInset).coerceAtLeast(min)
        val value = if (reference > 0f) raw * extent / reference else raw
        return if (value.isFinite()) value.roundToInt().coerceIn(min, max) else min
    }
}
