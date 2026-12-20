// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.dolphinemu.dolphinemu.utils.HaokeOverlayLayoutStore.FloatingWidget
import org.dolphinemu.dolphinemu.utils.HaokeOverlayLayoutStore.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证温度/倍速胶囊与原生右上角 FPS 彻底分离、屏幕快存/快读键零重叠及拖拽归一化边界。 */
class HaokeOverlayLayoutStoreTest {
    private data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun overlaps(other: Box): Boolean =
            left < other.right && right > other.left && top < other.bottom && bottom > other.top
    }

    private fun boxFor(
        containerW: Int,
        containerH: Int,
        viewW: Int,
        viewH: Int,
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
        marginPx: Int,
        point: NormalizedPoint
    ): Box {
        val pos = HaokeOverlayLayoutStore.computeClampedPosition(
            containerWidth = containerW,
            containerHeight = containerH,
            viewWidth = viewW,
            viewHeight = viewH,
            insetLeft = insetLeft,
            insetTop = insetTop,
            insetRight = insetRight,
            insetBottom = insetBottom,
            marginPx = marginPx,
            point = point
        )
        return Box(pos.x, pos.y, pos.x + viewW, pos.y + viewH)
    }

    @Test
    fun portraitShakeClearsTheWiiButtonsAndQuickLoadRow() {
        for ((width, height) in listOf(360 to 640, 480 to 768, 640 to 1408, 800 to 1280, 960 to 1280)) {
            val tablet = width >= 600
            val size = if (tablet) 60 else 50
            val shake = boxFor(
                width, height, size, size, 0, 0, 0, 0, 8,
                HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.WII_SHAKE, true)
            )
            val load = boxFor(
                width, height, 56, if (tablet) 48 else 32, 0, 0, 0, 0, 8,
                HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_LOAD, true)
            )
            assertFalse(shake.overlaps(load))
            // In portrait the C, A and 2 controls occupy the right edge above 77% height.
            assertTrue("shake at ${width}x$height", shake.top >= height * 0.77f)
            assertTrue(shake.left > width * 0.80f)
        }
    }

    @Test
    fun defaultLandscapeLayoutNeverOverlapsTopRightFpsOrEachOther() {
        val resolutions = listOf(
            2400 to 1080, // 20:9 常见手机横屏
            1920 to 1080, // 16:9 横屏
            1280 to 720   // 紧凑横屏
        )
        for ((w, h) in resolutions) {
            val scale = h / 360f
            val margin = (8f * scale).toInt()
            val hudBox = boxFor(
                w, h, (96 * scale).toInt(), (28 * scale).toInt(),
                0, 0, 0, 0, margin,
                HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.PERF_HUD, portrait = false)
            )
            val saveBox = boxFor(
                w, h, (60 * scale).toInt(), (32 * scale).toInt(),
                0, 0, 0, 0, margin,
                HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_SAVE, portrait = false)
            )
            val loadBox = boxFor(
                w, h, (60 * scale).toInt(), (32 * scale).toInt(),
                0, 0, 0, 0, margin,
                HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_LOAD, portrait = false)
            )
            val speedBox = boxFor(
                w, h, (64 * scale).toInt(), (32 * scale).toInt(),
                0, 0, 0, 0, margin,
                HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_SPEED, portrait = false)
            )
            // Dolphin 原生右上角 FPS/Speed 统计框（约占右侧 115dp 宽、64dp 高）
            val nativeFpsBox = Box(
                left = w - 115f * scale,
                top = 8f * scale,
                right = w - 8f * scale,
                bottom = 72f * scale
            )
            // Dolphin 原生左上角 OSD 提示区（约占左侧 160dp 宽）
            val nativeOsdBox = Box(
                left = 8f * scale,
                top = 8f * scale,
                right = 168f * scale,
                bottom = 48f * scale
            )

            assertFalse("HUD should not overlap native FPS at ${w}x${h}", hudBox.overlaps(nativeFpsBox))
            assertFalse("HUD should not overlap native OSD at ${w}x${h}", hudBox.overlaps(nativeOsdBox))
            assertFalse("Quick Save should not overlap HUD at ${w}x${h}", saveBox.overlaps(hudBox))
            assertFalse("Quick Load should not overlap HUD at ${w}x${h}", loadBox.overlaps(hudBox))
            assertFalse("Quick Save and Load should stay separated at ${w}x${h}", saveBox.overlaps(loadBox))
            assertFalse("Quick Load should not overlap native FPS at ${w}x${h}", loadBox.overlaps(nativeFpsBox))
            assertFalse("Quick Speed should not overlap native OSD at ${w}x${h}", speedBox.overlaps(nativeOsdBox))
            assertFalse("Quick Speed should not overlap native FPS at ${w}x${h}", speedBox.overlaps(nativeFpsBox))
            assertFalse("Quick Speed should not overlap Save at ${w}x${h}", speedBox.overlaps(saveBox))
            assertFalse("Quick Speed should not overlap Load at ${w}x${h}", speedBox.overlaps(loadBox))
            assertFalse("Quick Speed should not overlap HUD at ${w}x${h}", speedBox.overlaps(hudBox))
        }
    }

    @Test
    fun defaultPortraitLayoutRespectsCutoutAndSeparatesControls() {
        val w = 1080
        val h = 2400
        val cutoutTop = 108
        val margin = 24
        val hudBox = boxFor(
            w, h, 280, 84, 0, cutoutTop, 0, 0, margin,
            HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.PERF_HUD, portrait = true)
        )
        val saveBox = boxFor(
            w, h, 180, 96, 0, cutoutTop, 0, 0, margin,
            HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_SAVE, portrait = true)
        )
        val loadBox = boxFor(
            w, h, 180, 96, 0, cutoutTop, 0, 0, margin,
            HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_LOAD, portrait = true)
        )
        val speedBox = boxFor(
            w, h, 180, 96, 0, cutoutTop, 0, 0, margin,
            HaokeOverlayLayoutStore.defaultPosition(FloatingWidget.QUICK_SPEED, portrait = true)
        )

        assertTrue("Portrait HUD must stay below display cutout", hudBox.top >= cutoutTop + margin)
        assertFalse("Portrait Save/Load must stay separated", saveBox.overlaps(loadBox))
        assertFalse("Portrait Speed/Save must stay separated", speedBox.overlaps(saveBox))
        assertFalse("Portrait Speed/Load must stay separated", speedBox.overlaps(loadBox))
        assertTrue("Portrait Save/Load/Speed live in bottom half", saveBox.top > h / 2f && loadBox.top > h / 2f && speedBox.top > h / 2f)
    }

    @Test
    fun pixelAndNormalizedRoundTripClampsWithinSafeArea() {
        val normalized = HaokeOverlayLayoutStore.pixelToNormalized(
            containerWidth = 2400,
            containerHeight = 1080,
            viewWidth = 240,
            viewHeight = 80,
            insetLeft = 90,
            insetTop = 30,
            insetRight = 40,
            insetBottom = 20,
            marginPx = 24,
            pixelX = 1200f,
            pixelY = 400f
        )
        val restored = HaokeOverlayLayoutStore.computeClampedPosition(
            containerWidth = 2400,
            containerHeight = 1080,
            viewWidth = 240,
            viewHeight = 80,
            insetLeft = 90,
            insetTop = 30,
            insetRight = 40,
            insetBottom = 20,
            marginPx = 24,
            point = normalized
        )
        assertEquals(1200f, restored.x, 0.5f)
        assertEquals(400f, restored.y, 0.5f)

        // 越界拖动必须严格回夹到安全区内
        val clampedEdge = HaokeOverlayLayoutStore.pixelToNormalized(
            containerWidth = 2400,
            containerHeight = 1080,
            viewWidth = 240,
            viewHeight = 80,
            insetLeft = 90,
            insetTop = 30,
            insetRight = 40,
            insetBottom = 20,
            marginPx = 24,
            pixelX = -500f,
            pixelY = 9999f
        )
        assertEquals(0f, clampedEdge.xRatio, 0.0001f)
        assertEquals(1f, clampedEdge.yRatio, 0.0001f)
    }
}
