// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.utils

import org.dolphinemu.dolphinemu.utils.HaokeLibraryScan.Entry
import org.dolphinemu.dolphinemu.utils.HaokeLibraryScan.Problem
import org.dolphinemu.dolphinemu.utils.HaokeLibraryScan.Result
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class HaokeDisplayTest {
    @Test fun phoneFoldAndDesktopChoosePanesUsingActualWindow() {
        assertTrue(HaokeDisplay.singlePane(1080, 804, 3f))
        assertTrue(HaokeDisplay.singlePane(1200, 600, 2f))
        assertTrue(HaokeDisplay.singlePane(1280, 600, 2f, 1f, true))
        assertFalse(HaokeDisplay.singlePane(1600, 600, 2f, 1f, true))
        assertTrue(HaokeDisplay.singlePane(1600, 600, 2f, 1.5f, true))
        for (width in 600..1600 step 7) {
            if (!HaokeDisplay.singlePane(width, 300, 1f, 1.2f, true)) {
                assertTrue(HaokeDisplay.slotColumns(width - 300 - 60, 1f, 1.2f, true) >= 2)
            }
        }
        assertFalse(HaokeDisplay.singlePane(1600, 600, 2f))
        assertFalse(HaokeDisplay.singlePane(2560, 660, 2f))
    }

    @Test fun sixSlotsRemainInCompleteRowsWhenResizing() {
        assertEquals(1, HaokeDisplay.slotColumns(310, 1.5f, 1f, false))
        assertEquals(2, HaokeDisplay.slotColumns(600, 1.5f, 1f, true))
        assertEquals(3, HaokeDisplay.slotColumns(1450, 1.5f, 1f, true))
        assertEquals(2, HaokeDisplay.slotColumns(880, 1.5f, 1.6f, true))
        for (w in 1..4000 step 17) {
            assertEquals(0, 6 % HaokeDisplay.slotColumns(w, 2.625f, 1.3f, true))
        }
    }

    @Test fun legacyPortraitDuringRotationUsesPortraitAxesWithoutResettingButtons() {
        val (x, y) = HaokeDisplay.controlReference(true, 2780f, 1264f, 1600, 2560)
        assertEquals(1264f to 2780f, x to y)
        assertEquals(1230, HaokeDisplay.coordinate(972.016f, x, 1600, 130))
        assertEquals(1495, HaokeDisplay.coordinate(1623.52f, y, 2560, 130))
        assertEquals(1264f to 2780f, HaokeDisplay.controlReference(true, 0f, 0f, 2780, 1264))
        assertEquals(2780f to 1264f, HaokeDisplay.controlReference(false, 1264f, 2780f, 1536, 960))
        assertEquals(900f to 900f, HaokeDisplay.controlReference(true, 900f, 900f, 1234, 2222))
    }

    @Test fun narrowWindowsAndLargerTextKeepEnoughRoomForSlotDates() {
        assertEquals(2, HaokeDisplay.slotColumns(850, 2f, 1f, false))
        assertEquals(3, HaokeDisplay.slotColumns(1560, 2f, 1f, true))
        assertEquals(2, HaokeDisplay.slotColumns(1040, 2f, 2f, true))
        assertEquals(800f to 1280f, HaokeDisplay.controlReference(true, Float.NaN, 16f, 800, 1280))
    }

    @Test fun previewLimitsPixelCopyWithoutStretchingPortraitScreens() {
        assertEquals(320 to 200, HaokeDisplay.previewSize(2560, 1600))
        assertEquals(180 to 240, HaokeDisplay.previewSize(1536, 2048))
        assertEquals(320 to 240, HaokeDisplay.previewSize(2048, 1536))
        assertEquals(320 to 145, HaokeDisplay.previewSize(2780, 1264))
        assertEquals(160 to 90, HaokeDisplay.previewSize(160, 90))
    }

    @Test fun overlayResizesAndClampsWithCutoutsAndLegacyCoordinates() {
        assertEquals(800, HaokeDisplay.coordinate(1600f, 2560f, 1280, 124))
        assertEquals(1440, HaokeDisplay.coordinate(1440f, 0f, 1920, 96))
        assertEquals(18, HaokeDisplay.coordinate(-80f, 0f, 1200, 80, 18, 32))
        assertEquals(1088, HaokeDisplay.coordinate(1500f, 0f, 1200, 80, 18, 32))
        assertEquals(0, HaokeDisplay.coordinate(Float.NaN, 1200f, 100, 180))
        assertEquals(0, HaokeDisplay.coordinate(82f, 100f, 100, 180, 30, 10))
    }

    @Test fun permissionLossPreservesOnlyThatRootAndNoLookalikes() {
        val previous = listOf("a/old.dol", "ab/remove.dol", "b/old.dol", "c/old.dol")
        val result = HaokeLibraryScan.merge(arrayOf("a", "b", "c"), previous) {
            when (it) {
                "a" -> throw SecurityException()
                "b" -> throw IOException()
                else -> Result(listOf("c/new.dol"))
            }
        }
        assertEquals(Problem.PERMISSION, result.problem)
        assertEquals(listOf("a/old.dol", "b/old.dol", "c/new.dol"), result.paths)
        val empty = HaokeLibraryScan.merge(arrayOf("a"), previous) { Result(emptyList(), Problem.EMPTY) }
        assertTrue(empty.paths.isEmpty())
    }

    @Test fun scanTerminatesOnCyclesAndReportsCompressedAndNestedFiles() {
        fun scan(recurse: Boolean, files: List<Entry>) =
            HaokeLibraryScan.scan("a", "root", recurse, setOf("dol")) {
                if (it == "root") files else listOf(Entry("back", "root", true), Entry("a.DOL", "game", false))
            }
        val branch = listOf(Entry("child", "branch", true))
        assertEquals(Problem.SUBFOLDERS, scan(false, branch).problem)
        assertEquals(listOf("a/child/a.DOL"), scan(true, branch).paths)
        assertEquals(Problem.PACKED, scan(true, listOf(Entry("x.7z", "x", false))).problem)
        assertEquals(Problem.UNSUPPORTED, scan(true, listOf(Entry("x.txt", "x", false))).problem)
        assertEquals(Problem.EMPTY, scan(true, emptyList()).problem)
    }
}
