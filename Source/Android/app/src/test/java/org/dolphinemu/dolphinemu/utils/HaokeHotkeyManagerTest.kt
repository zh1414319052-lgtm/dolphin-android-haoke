// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.view.KeyEvent
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager.HotkeyAction
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager.HotkeyBinding
import org.dolphinemu.dolphinemu.utils.HaokeHotkeyManager.RuntimeMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证浩科版实体快捷键（单键、双键组合、模拟扳机、菜单防护、序列化与双语名称）核心逻辑。 */
class HaokeHotkeyManagerTest {
    @Test
    fun serializeAndParseRoundTripAndValidation() {
        val single = HotkeyBinding(primaryKeyCode = KeyEvent.KEYCODE_BUTTON_THUMBL)
        assertFalse(single.isCombo)
        assertTrue(single.isValid)
        assertEquals(single, HotkeyBinding.parse(single.serialize()))

        val combo = HotkeyBinding(
            primaryKeyCode = KeyEvent.KEYCODE_BUTTON_R1,
            modifierKeyCode = KeyEvent.KEYCODE_BUTTON_SELECT
        )
        assertTrue(combo.isCombo)
        assertTrue(combo.isValid)
        assertEquals(combo, HotkeyBinding.parse(combo.serialize()))

        // 无序相等判定（Select + R1 与 R1 + Select 视为同一组合冲突）
        val reversed = HotkeyBinding(
            primaryKeyCode = KeyEvent.KEYCODE_BUTTON_SELECT,
            modifierKeyCode = KeyEvent.KEYCODE_BUTTON_R1
        )
        assertTrue(combo.sameCombinationAs(reversed))

        // 非法数据与重复自组合必须拒绝
        assertNull(HotkeyBinding.parse(""))
        assertNull(HotkeyBinding.parse("0"))
        assertNull(HotkeyBinding.parse("103+103"))
        assertNull(HotkeyBinding.parse("not-a-key"))
    }

    @Test
    fun comboTakesPriorityOverSingleAndConsumesTriggerRelease() {
        val matcher = RuntimeMatcher(
            mapOf(
                HotkeyAction.QUICK_SAVE to HotkeyBinding(
                    primaryKeyCode = KeyEvent.KEYCODE_BUTTON_R1,
                    modifierKeyCode = KeyEvent.KEYCODE_BUTTON_SELECT
                ),
                HotkeyAction.TOGGLE_FAST_FORWARD to HotkeyBinding(
                    primaryKeyCode = KeyEvent.KEYCODE_BUTTON_R1
                )
            )
        )

        // 先按 Select（仅作为修饰键，不消费、不触发）
        val modDown = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_SELECT)
        assertNull(modDown.triggeredAction)
        assertFalse(modDown.consumed)

        // 按住 Select 再按 R1 -> 必须命中组合键 QUICK_SAVE，而不是单键 TOGGLE_FAST_FORWARD
        val comboHit = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1)
        assertEquals(HotkeyAction.QUICK_SAVE, comboHit.triggeredAction)
        assertTrue(comboHit.consumed)

        // 长按重复事件必须继续消费，但绝不重复触发存档
        val repeat = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1, repeatCount = 1)
        assertNull(repeat.triggeredAction)
        assertTrue(repeat.consumed)

        // 释放 R1 同步消费，避免向游戏泄露孤立 UP 事件
        val r1Up = matcher.onKeyUp(KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(r1Up.consumed)
        val modUp = matcher.onKeyUp(KeyEvent.KEYCODE_BUTTON_SELECT)
        assertFalse(modUp.consumed)

        // 单独按 R1 时，正常命中单键 TOGGLE_FAST_FORWARD
        val singleHit = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_R1)
        assertEquals(HotkeyAction.TOGGLE_FAST_FORWARD, singleHit.triggeredAction)
        assertTrue(singleHit.consumed)
    }

    @Test
    fun analogTriggerSupportsComboAndDeduplicatesDualEvents() {
        val matcher = RuntimeMatcher(
            mapOf(
                HotkeyAction.QUICK_LOAD to HotkeyBinding(
                    primaryKeyCode = KeyEvent.KEYCODE_BUTTON_L2,
                    modifierKeyCode = KeyEvent.KEYCODE_BUTTON_SELECT
                )
            )
        )

        matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_SELECT)
        // 半按低于阈值不触发
        assertNull(matcher.onAnalogTriggers(0.4f, 0f).triggeredAction)
        // 拉满左扳机 -> 触发快速读档
        val hit = matcher.onAnalogTriggers(0.85f, 0f)
        assertEquals(HotkeyAction.QUICK_LOAD, hit.triggeredAction)
        assertTrue(hit.consumed)

        // 同一次按压如果手柄又补发数字 KEYCODE_BUTTON_L2，必须去重不双触发
        val dupKey = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_L2)
        assertNull(dupKey.triggeredAction)
        assertTrue(dupKey.consumed)

        // 松回低于释放阈值后，下次再次按压可正常触发
        matcher.onAnalogTriggers(0.1f, 0f)
        val secondHit = matcher.onAnalogTriggers(0.9f, 0f)
        assertEquals(HotkeyAction.QUICK_LOAD, secondHit.triggeredAction)
    }

    @Test
    fun menuVisibleBlocksSavestateHotkeysButAllowsToggleMenu() {
        val matcher = RuntimeMatcher(
            mapOf(
                HotkeyAction.QUICK_LOAD to HotkeyBinding(KeyEvent.KEYCODE_BUTTON_THUMBL),
                HotkeyAction.TOGGLE_MENU to HotkeyBinding(KeyEvent.KEYCODE_BUTTON_MODE)
            )
        )

        val blocked = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_THUMBL, menuVisible = true)
        assertNull(blocked.triggeredAction)
        assertFalse(blocked.consumed)

        val allowed = matcher.onKeyDown(KeyEvent.KEYCODE_BUTTON_MODE, menuVisible = true)
        assertEquals(HotkeyAction.TOGGLE_MENU, allowed.triggeredAction)
        assertTrue(allowed.consumed)
    }

    @Test
    fun formattingAndSlotNormalizationWorkForBothLanguages() {
        val combo = HotkeyBinding(
            primaryKeyCode = KeyEvent.KEYCODE_BUTTON_R1,
            modifierKeyCode = KeyEvent.KEYCODE_BUTTON_SELECT
        )
        assertEquals("Select + R1", HaokeHotkeyManager.formatBinding(combo, zh = true))
        assertEquals("Select + R1", HaokeHotkeyManager.formatBinding(combo, zh = false))

        assertEquals("音量+", HaokeHotkeyManager.formatKeyCode(KeyEvent.KEYCODE_VOLUME_UP, zh = true))
        assertEquals("Vol+", HaokeHotkeyManager.formatKeyCode(KeyEvent.KEYCODE_VOLUME_UP, zh = false))

        assertEquals(9, HaokeLibraryStore.normalizeQuickStateSlot(9))
        assertEquals(0, HaokeLibraryStore.normalizeQuickStateSlot(0))
        assertEquals(5, HaokeLibraryStore.normalizeQuickStateSlot(5))
        assertEquals(9, HaokeLibraryStore.normalizeQuickStateSlot(99))
    }
}
