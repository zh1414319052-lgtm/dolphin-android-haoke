// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.content.SharedPreferences

/**
 * 浩科版游戏内悬浮控件（倍速/温度胶囊、屏幕快存/快读键、Wii 摇晃键）的统一布局定位存储。
 *
 * - 使用相对于安全可视区的归一化坐标 (0f..1f)，横屏与竖屏分开保存，旋转或不同分辨率下均不会越界。
 * - 默认位置经过横竖屏避让计算：温度胶囊默认在顶部正中，彻底避开右上角原生 FPS/VPS/速度统计与左上角 OSD 提示；
 *   快存/快读键对称分列两侧，防止误触，且在「编辑布局」模式下均可自由拖拽微调并支持「重置布局」。
 */
object HaokeOverlayLayoutStore {
    const val PREFS_NAME = "haoke_overlay_layout_v1"

    enum class FloatingWidget(val key: String) {
        PERF_HUD("perf_hud"),
        QUICK_SAVE("quick_save"),
        QUICK_LOAD("quick_load"),
        QUICK_SPEED("quick_speed"),
        WII_SHAKE("wii_shake")
    }

    data class NormalizedPoint(val xRatio: Float, val yRatio: Float)

    data class PixelPosition(val x: Float, val y: Float)

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun orientSuffix(portrait: Boolean): String = if (portrait) "_port" else "_land"

    private fun xKey(widget: FloatingWidget, portrait: Boolean): String =
        "${widget.key}${orientSuffix(portrait)}_x"

    private fun yKey(widget: FloatingWidget, portrait: Boolean): String =
        "${widget.key}${orientSuffix(portrait)}_y"

    /**
     * 各悬浮控件的默认归一化位置（0f = 左/顶安全边，0.5f = 居中，1f = 右/底安全边）。
     */
    fun defaultPosition(widget: FloatingWidget, portrait: Boolean): NormalizedPoint =
        when (widget) {
            FloatingWidget.PERF_HUD ->
                // 顶部正中，与右上角原生 FPS 统计及左上角 OSD 提示彻底分开
                NormalizedPoint(0.50f, 0.0f)

            FloatingWidget.QUICK_SAVE ->
                if (portrait) NormalizedPoint(0.16f, 0.96f) else NormalizedPoint(0.30f, 0.0f)

            FloatingWidget.QUICK_LOAD ->
                if (portrait) NormalizedPoint(0.84f, 0.96f) else NormalizedPoint(0.70f, 0.0f)

            FloatingWidget.QUICK_SPEED ->
                if (portrait) NormalizedPoint(0.50f, 0.96f) else NormalizedPoint(0.02f, 0.24f)

            FloatingWidget.WII_SHAKE ->
                // Leave C and A free on narrow portrait windows, above the quick-load row.
                if (portrait) NormalizedPoint(0.97f, 0.86f) else NormalizedPoint(0.98f, 0.50f)
        }

    fun getPosition(context: Context, widget: FloatingWidget, portrait: Boolean): NormalizedPoint {
        val sp = prefs(context)
        val xk = xKey(widget, portrait)
        val yk = yKey(widget, portrait)
        val def = defaultPosition(widget, portrait)
        if (!sp.contains(xk) || !sp.contains(yk)) {
            return def
        }
        val x = sp.getFloat(xk, def.xRatio).coerceIn(0f, 1f)
        val y = sp.getFloat(yk, def.yRatio).coerceIn(0f, 1f)
        return NormalizedPoint(x, y)
    }

    fun savePosition(
        context: Context,
        widget: FloatingWidget,
        portrait: Boolean,
        point: NormalizedPoint
    ) {
        prefs(context).edit()
            .putFloat(xKey(widget, portrait), point.xRatio.coerceIn(0f, 1f))
            .putFloat(yKey(widget, portrait), point.yRatio.coerceIn(0f, 1f))
            .apply()
    }

    fun resetOrientation(context: Context, portrait: Boolean) {
        val editor = prefs(context).edit()
        for (widget in FloatingWidget.entries) {
            editor.remove(xKey(widget, portrait))
            editor.remove(yKey(widget, portrait))
        }
        editor.apply()
    }

    /**
     * 纯函数：根据容器尺寸、控件尺寸、刘海/系统栏安全边距与归一化坐标，计算严格防越界的像素左上角坐标。
     */
    fun computeClampedPosition(
        containerWidth: Int,
        containerHeight: Int,
        viewWidth: Int,
        viewHeight: Int,
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
        marginPx: Int,
        point: NormalizedPoint
    ): PixelPosition {
        val minX = (insetLeft + marginPx).toFloat()
        val maxX = (containerWidth - insetRight - marginPx - viewWidth).toFloat().coerceAtLeast(minX)
        val minY = (insetTop + marginPx).toFloat()
        val maxY = (containerHeight - insetBottom - marginPx - viewHeight).toFloat().coerceAtLeast(minY)
        val x = minX + (maxX - minX) * point.xRatio.coerceIn(0f, 1f)
        val y = minY + (maxY - minY) * point.yRatio.coerceIn(0f, 1f)
        return PixelPosition(x, y)
    }

    /**
     * 纯函数：将拖动后的像素左上角坐标限制在安全区内并反向换算为归一化比例。
     */
    fun pixelToNormalized(
        containerWidth: Int,
        containerHeight: Int,
        viewWidth: Int,
        viewHeight: Int,
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
        marginPx: Int,
        pixelX: Float,
        pixelY: Float
    ): NormalizedPoint {
        val minX = (insetLeft + marginPx).toFloat()
        val maxX = (containerWidth - insetRight - marginPx - viewWidth).toFloat().coerceAtLeast(minX)
        val minY = (insetTop + marginPx).toFloat()
        val maxY = (containerHeight - insetBottom - marginPx - viewHeight).toFloat().coerceAtLeast(minY)
        val clampedX = pixelX.coerceIn(minX, maxX)
        val clampedY = pixelY.coerceIn(minY, maxY)
        val spanX = maxX - minX
        val spanY = maxY - minY
        val rx = if (spanX > 0.5f) (clampedX - minX) / spanX else 0.5f
        val ry = if (spanY > 0.5f) (clampedY - minY) / spanY else 0.5f
        return NormalizedPoint(rx.coerceIn(0f, 1f), ry.coerceIn(0f, 1f))
    }
}
