// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent

/**
 * 浩科版实体按键 / 手柄 / 键盘快捷键管理器：
 * - 支持「单键」与「双键组合（如 Select + R1、L3 + R3）」绑定；
 * - 组合键采用无序匹配且优先级高于单键，避免触发组合键时误触发单键；
 * - 兼容只发送模拟轴值（AXIS_LTRIGGER / AXIS_RTRIGGER）的蓝牙手柄扳机；
 * - 纯状态机逻辑与 SharedPreferences 解耦，便于 JVM 单元测试完整覆盖。
 */
object HaokeHotkeyManager {
    const val PREFS_NAME = "haoke_hotkeys_v1"

    const val ANALOG_TRIGGER_PRESS_THRESHOLD = 0.60f
    const val ANALOG_TRIGGER_RELEASE_THRESHOLD = 0.30f

    enum class HotkeyAction(val key: String) {
        QUICK_SAVE("quick_save"),
        QUICK_LOAD("quick_load"),
        TOGGLE_FAST_FORWARD("toggle_fast_forward"),
        WII_SHAKE("wii_shake"),
        TAKE_SCREENSHOT("take_screenshot"),
        TOGGLE_MENU("toggle_menu")
    }

    /**
     * 一条快捷键绑定：
     * - 单键：primaryKeyCode > 0, modifierKeyCode == 0
     * - 双键组合：primaryKeyCode > 0, modifierKeyCode > 0, 两者互不相等
     */
    data class HotkeyBinding(
        val primaryKeyCode: Int,
        val modifierKeyCode: Int = 0
    ) {
        val isCombo: Boolean
            get() = modifierKeyCode > 0 && primaryKeyCode > 0 && modifierKeyCode != primaryKeyCode

        val isValid: Boolean
            get() = primaryKeyCode > 0 && modifierKeyCode >= 0 && modifierKeyCode != primaryKeyCode

        fun keySet(): Set<Int> =
            if (isCombo) setOf(modifierKeyCode, primaryKeyCode) else setOf(primaryKeyCode)

        fun sameCombinationAs(other: HotkeyBinding?): Boolean =
            other != null && isValid && other.isValid && keySet() == other.keySet()

        fun serialize(): String =
            if (!isValid) ""
            else if (isCombo) "$modifierKeyCode+$primaryKeyCode"
            else "$primaryKeyCode"

        companion object {
            fun parse(raw: String?): HotkeyBinding? {
                val trimmed = raw?.trim().orEmpty()
                if (trimmed.isEmpty()) return null
                val parts = trimmed.split('+').mapNotNull { it.trim().toIntOrNull() }
                return when (parts.size) {
                    1 -> {
                        val key = parts[0]
                        if (key > 0) HotkeyBinding(primaryKeyCode = key) else null
                    }
                    2 -> {
                        val mod = parts[0]
                        val pri = parts[1]
                        if (mod > 0 && pri > 0 && mod != pri) {
                            HotkeyBinding(primaryKeyCode = pri, modifierKeyCode = mod)
                        } else {
                            null
                        }
                    }
                    else -> null
                }
            }
        }
    }

    data class KeyMatchResult(
        val triggeredAction: HotkeyAction? = null,
        val consumed: Boolean = false
    )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isBindableKeyCode(keyCode: Int): Boolean {
        if (keyCode <= 0) return false
        return when (keyCode) {
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_SOFT_SLEEP,
            KeyEvent.KEYCODE_ASSIST,
            KeyEvent.KEYCODE_VOICE_ASSIST -> false
            else -> true
        }
    }

    fun getBinding(context: Context, action: HotkeyAction): HotkeyBinding? =
        HotkeyBinding.parse(prefs(context).getString(action.key, null))

    fun getAllBindings(context: Context): Map<HotkeyAction, HotkeyBinding> {
        val sp = prefs(context)
        val result = LinkedHashMap<HotkeyAction, HotkeyBinding>()
        for (action in HotkeyAction.entries) {
            val binding = HotkeyBinding.parse(sp.getString(action.key, null))
            if (binding != null && binding.isValid) {
                result[action] = binding
            }
        }
        return result
    }

    /**
     * 保存绑定并自动处理键位冲突：若已有其他动作占用相同键位组合，会清除旧动作绑定并返回被替换的动作。
     */
    fun setBinding(
        context: Context,
        action: HotkeyAction,
        binding: HotkeyBinding?
    ): HotkeyAction? {
        val sp = prefs(context)
        val editor = sp.edit()
        var replaced: HotkeyAction? = null
        if (binding != null && binding.isValid) {
            for (other in HotkeyAction.entries) {
                if (other == action) continue
                val existing = HotkeyBinding.parse(sp.getString(other.key, null))
                if (binding.sameCombinationAs(existing)) {
                    editor.remove(other.key)
                    replaced = other
                }
            }
            editor.putString(action.key, binding.serialize())
        } else {
            editor.remove(action.key)
        }
        editor.apply()
        return replaced
    }

    fun clearAllBindings(context: Context) {
        val editor = prefs(context).edit()
        for (action in HotkeyAction.entries) {
            editor.remove(action.key)
        }
        editor.apply()
    }

    /**
     * 将 Android KeyEvent.KEYCODE_* 格式化为易懂的玩家按键名（手柄/键盘/实体键）。
     * zh=true 输出简体中文友好名（如「音量+」），zh=false 输出英文友好名（如「Vol+」）。
     */
    fun formatKeyCode(keyCode: Int, zh: Boolean): String = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"
        KeyEvent.KEYCODE_BUTTON_B -> "B"
        KeyEvent.KEYCODE_BUTTON_C -> "C"
        KeyEvent.KEYCODE_BUTTON_X -> "X"
        KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_Z -> "Z"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
        KeyEvent.KEYCODE_BUTTON_L2 -> "L2"
        KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
        KeyEvent.KEYCODE_BUTTON_START -> "Start"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "Select"
        KeyEvent.KEYCODE_BUTTON_MODE -> "Mode"
        KeyEvent.KEYCODE_DPAD_UP -> "D-Pad ↑"
        KeyEvent.KEYCODE_DPAD_DOWN -> "D-Pad ↓"
        KeyEvent.KEYCODE_DPAD_LEFT -> "D-Pad ←"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "D-Pad →"
        KeyEvent.KEYCODE_DPAD_CENTER -> "D-Pad Center"
        KeyEvent.KEYCODE_VOLUME_UP -> if (zh) "音量+" else "Vol+"
        KeyEvent.KEYCODE_VOLUME_DOWN -> if (zh) "音量-" else "Vol-"
        KeyEvent.KEYCODE_BACK -> if (zh) "返回键" else "Back"
        KeyEvent.KEYCODE_MENU -> if (zh) "菜单键" else "Menu"
        KeyEvent.KEYCODE_SPACE -> if (zh) "空格" else "Space"
        KeyEvent.KEYCODE_ENTER -> "Enter"
        KeyEvent.KEYCODE_ESCAPE -> "Esc"
        KeyEvent.KEYCODE_TAB -> "Tab"
        else -> {
            val raw = try {
                KeyEvent.keyCodeToString(keyCode)
            } catch (_: Throwable) {
                ""
            }
            if (raw.startsWith("KEYCODE_BUTTON_")) {
                "Btn " + raw.removePrefix("KEYCODE_BUTTON_")
            } else if (raw.startsWith("KEYCODE_")) {
                raw.removePrefix("KEYCODE_").replace('_', ' ')
            } else {
                "Key#$keyCode"
            }
        }
    }

    fun formatBinding(binding: HotkeyBinding?, zh: Boolean): String {
        if (binding == null || !binding.isValid) return ""
        return if (binding.isCombo) {
            "${formatKeyCode(binding.modifierKeyCode, zh)} + ${formatKeyCode(binding.primaryKeyCode, zh)}"
        } else {
            formatKeyCode(binding.primaryKeyCode, zh)
        }
    }

    /**
     * 运行时按键匹配状态机：
     * - 维护当前按下键集合、已消费按键集合及模拟扳机滞回状态；
     * - 双键组合优先于单键匹配；
     * - 同一次按压（或 KeyEvent + 模拟扳机轴双发）严格只触发一次。
     */
    class RuntimeMatcher(
        private var bindings: Map<HotkeyAction, HotkeyBinding> = emptyMap()
    ) {
        private val pressedKeys = LinkedHashSet<Int>()
        private val consumedKeys = HashSet<Int>()
        private var analogL2Pressed = false
        private var analogR2Pressed = false

        fun updateBindings(newBindings: Map<HotkeyAction, HotkeyBinding>) {
            bindings = newBindings.filterValues { it.isValid }
        }

        fun hasAnyBinding(): Boolean = bindings.isNotEmpty()

        fun reset() {
            pressedKeys.clear()
            consumedKeys.clear()
            analogL2Pressed = false
            analogR2Pressed = false
        }

        fun onKeyDown(
            keyCode: Int,
            repeatCount: Int = 0,
            menuVisible: Boolean = false
        ): KeyMatchResult {
            if (keyCode <= 0 || bindings.isEmpty()) return KeyMatchResult()

            // 长按重复或已被同一次按压触发消费
            if (repeatCount > 0 || pressedKeys.contains(keyCode)) {
                return KeyMatchResult(consumed = consumedKeys.contains(keyCode))
            }

            pressedKeys.add(keyCode)

            // 1. 先检查所有双键组合（组合键优先，避免触发组合键时误命中单键）
            for ((action, binding) in bindings) {
                if (!binding.isCombo) continue
                if (!isActionAllowed(action, menuVisible)) continue
                if (binding.keySet().contains(keyCode) && pressedKeys.containsAll(binding.keySet())) {
                    consumedKeys.add(keyCode)
                    return KeyMatchResult(triggeredAction = action, consumed = true)
                }
            }

            // 2. 再检查单键绑定
            for ((action, binding) in bindings) {
                if (binding.isCombo) continue
                if (!isActionAllowed(action, menuVisible)) continue
                if (binding.primaryKeyCode == keyCode) {
                    consumedKeys.add(keyCode)
                    return KeyMatchResult(triggeredAction = action, consumed = true)
                }
            }

            return KeyMatchResult()
        }

        fun onKeyUp(keyCode: Int): KeyMatchResult {
            pressedKeys.remove(keyCode)
            val wasConsumed = consumedKeys.remove(keyCode)
            return KeyMatchResult(consumed = wasConsumed)
        }

        /**
         * 处理手柄模拟扳机（L2 / R2 轴值），返回是否触发快捷动作。
         */
        fun onAnalogTriggers(
            leftValue: Float,
            rightValue: Float,
            menuVisible: Boolean = false
        ): KeyMatchResult {
            if (bindings.isEmpty()) return KeyMatchResult()

            var result = KeyMatchResult()
            if (!analogL2Pressed && leftValue >= ANALOG_TRIGGER_PRESS_THRESHOLD) {
                analogL2Pressed = true
                result = onKeyDown(KeyEvent.KEYCODE_BUTTON_L2, 0, menuVisible)
            } else if (analogL2Pressed && leftValue <= ANALOG_TRIGGER_RELEASE_THRESHOLD) {
                analogL2Pressed = false
                onKeyUp(KeyEvent.KEYCODE_BUTTON_L2)
            }

            if (result.triggeredAction != null) return result

            if (!analogR2Pressed && rightValue >= ANALOG_TRIGGER_PRESS_THRESHOLD) {
                analogR2Pressed = true
                result = onKeyDown(KeyEvent.KEYCODE_BUTTON_R2, 0, menuVisible)
            } else if (analogR2Pressed && rightValue <= ANALOG_TRIGGER_RELEASE_THRESHOLD) {
                analogR2Pressed = false
                onKeyUp(KeyEvent.KEYCODE_BUTTON_R2)
            }

            return result
        }

        private fun isActionAllowed(action: HotkeyAction, menuVisible: Boolean): Boolean {
            if (!menuVisible) return true
            // 游戏内菜单打开时，仅允许「切换菜单」快捷键用于关闭菜单，避免手柄导航误触存读档
            return action == HotkeyAction.TOGGLE_MENU
        }
    }
}
