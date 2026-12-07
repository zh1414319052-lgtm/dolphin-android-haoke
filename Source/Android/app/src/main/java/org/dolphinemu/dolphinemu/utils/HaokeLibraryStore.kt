// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/**
 * 浩科版扩展状态与元数据管理：
 * - 游戏收藏、最近游玩记录、首页筛选模式
 * - 退出自动存档路径、即时存档缩略图路径、相册自定义封面路径（独立于 SAF 权限）
 * - 游戏内快捷工具与操控偏好（外接手柄自动隐匿触屏、按键线性震动、性能温度浮窗、每游戏 Wii 预设）
 */
object HaokeLibraryStore {
    const val PREFS_NAME = "haoke_library_store_v1"

    enum class LibraryFilter {
        ALL,
        FAVORITES,
        RECENT
    }

    enum class WiiControlPreset(val code: String) {
        CUSTOM("custom"),
        SIDEWAYS("sideways"),
        NUNCHUK("nunchuk"),
        CLASSIC("classic");

        companion object {
            fun fromCode(code: String?): WiiControlPreset =
                entries.firstOrNull { it.code == code } ?: CUSTOM
        }
    }

    private const val KEY_FAVORITES = "favorites_set"
    private const val KEY_RECENT_PREFIX = "recent_ts_"
    private const val KEY_WII_PRESET_PREFIX = "wii_preset_"
    private const val KEY_AUTO_SAVE_ON_EXIT = "auto_save_on_exit"
    private const val KEY_AUTO_HIDE_OVERLAY_GAMEPAD = "auto_hide_overlay_on_gamepad"
    private const val KEY_TOUCH_HAPTIC = "touch_haptic_enabled"
    private const val KEY_PERF_HUD = "perf_temp_hud_enabled"
    private const val KEY_SHAKE_SHORTCUT = "wii_shake_shortcut_enabled"
    private const val KEY_QUICK_SAVE_OVERLAY = "quick_save_overlay_enabled"
    private const val KEY_QUICK_SPEED_OVERLAY = "quick_speed_overlay_enabled"
    private const val KEY_FAST_FORWARD_SPEED = "fast_forward_speed_multiplier"
    private const val KEY_QUICK_STATE_SLOT = "quick_state_slot"

    /** 默认快进倍率（2.0x；支持 1.5f / 2.0f / 3.0f / 0.0f 不限速）。 */
    const val DEFAULT_FAST_FORWARD_SPEED = 2.0f

    /** 默认快捷存读档槽位（索引 9，对应原版菜单「快速存档 / 快速读档」槽位 10）。 */
    const val DEFAULT_QUICK_STATE_SLOT = 9

    const val DIR_COVERS = "HaokeCovers"
    const val DIR_STATE_THUMBS = "HaokeStateThumbs"
    const val DIR_STATES = "StateSaves"
    const val DIR_META = "HaokeMeta"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun normalizeGameKey(gameId: String?, path: String?): String {
        val cleanId = gameId?.trim().orEmpty()
        if (cleanId.isNotEmpty()) return cleanId.uppercase()
        return path?.trim().orEmpty()
    }

    fun sanitizeFileToken(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (cleaned.isBlank()) "unknown" else cleaned.take(64)
    }

    // ---- 收藏与最近游玩 ----

    fun isFavorite(context: Context, gameId: String?, path: String?): Boolean {
        val key = normalizeGameKey(gameId, path)
        if (key.isEmpty()) return false
        return getFavoriteKeys(context).contains(key)
    }

    fun getFavoriteKeys(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun toggleFavorite(context: Context, gameId: String?, path: String?): Boolean {
        val key = normalizeGameKey(gameId, path)
        if (key.isEmpty()) return false
        val current = getFavoriteKeys(context).toMutableSet()
        val nowFavorite = if (current.contains(key)) {
            current.remove(key)
            false
        } else {
            current.add(key)
            true
        }
        prefs(context).edit().putStringSet(KEY_FAVORITES, current).apply()
        return nowFavorite
    }

    fun recordLastPlayed(
        context: Context,
        gameId: String?,
        path: String?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = normalizeGameKey(gameId, path)
        if (key.isEmpty()) return
        prefs(context).edit().putLong(KEY_RECENT_PREFIX + key, nowMs).apply()
    }

    fun getLastPlayedMs(context: Context, gameId: String?, path: String?): Long {
        val key = normalizeGameKey(gameId, path)
        if (key.isEmpty()) return 0L
        return prefs(context).getLong(KEY_RECENT_PREFIX + key, 0L)
    }

    /**
     * 纯函数筛选与排序（便于 JVM 单元测试），不依赖 Android/JNI。
     */
    fun <T> filterAndSortItems(
        items: List<T>,
        query: String,
        filter: LibraryFilter,
        keyExtractor: (T) -> String,
        searchableTextExtractor: (T) -> String,
        favoriteKeys: Set<String>,
        recentTimestamps: Map<String, Long>
    ): List<T> {
        val trimmedQuery = query.trim().lowercase()
        val filtered = items.filter { item ->
            val key = keyExtractor(item)
            val passFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.FAVORITES -> favoriteKeys.contains(key)
                LibraryFilter.RECENT -> (recentTimestamps[key] ?: 0L) > 0L
            }
            if (!passFilter) return@filter false
            if (trimmedQuery.isEmpty()) return@filter true
            searchableTextExtractor(item).lowercase().contains(trimmedQuery)
        }
        return if (filter == LibraryFilter.RECENT) {
            filtered.sortedByDescending { recentTimestamps[keyExtractor(it)] ?: 0L }
        } else {
            filtered
        }
    }

    // ---- 自定义相册封面（独立存放于用户目录 HaokeCovers，不受 SAF 权限限制） ----

    fun getCustomCoverFile(userDir: String, gameId: String?, path: String?): File {
        val token = sanitizeFileToken(normalizeGameKey(gameId, path))
        return File(File(userDir, DIR_COVERS), "$token.png")
    }

    fun hasCustomCover(userDir: String, gameId: String?, path: String?): Boolean {
        if (userDir.isBlank()) return false
        val file = getCustomCoverFile(userDir, gameId, path)
        return file.isFile && file.length() > 0L
    }

    fun deleteCustomCover(userDir: String, gameId: String?, path: String?): Boolean {
        if (userDir.isBlank()) return false
        val file = getCustomCoverFile(userDir, gameId, path)
        return !file.exists() || file.delete()
    }

    // ---- 即时存档缩略图 & 退出自动存档 ----

    fun getSavestateThumbFile(userDir: String, gameId: String, slotIndex: Int): File {
        val token = sanitizeFileToken(gameId.ifBlank { "default" })
        return File(File(userDir, DIR_STATE_THUMBS), "${token}_slot_${slotIndex}.jpg")
    }

    fun getAutoSaveFile(userDir: String, gameId: String): File {
        val token = sanitizeFileToken(gameId.ifBlank { "default" })
        return File(File(userDir, DIR_STATES), "${token}.haoke_auto.sav")
    }

    fun getAutoSaveThumbFile(userDir: String, gameId: String): File {
        val token = sanitizeFileToken(gameId.ifBlank { "default" })
        return File(File(userDir, DIR_STATE_THUMBS), "${token}_auto.jpg")
    }

    fun hasAutoSave(userDir: String, gameId: String?): Boolean {
        if (userDir.isBlank() || gameId.isNullOrBlank()) return false
        val file = getAutoSaveFile(userDir, gameId)
        return file.isFile && file.length() > 0L
    }

    // ---- 玩家偏好开关 ----

    fun isAutoSaveOnExitEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SAVE_ON_EXIT, true)

    fun setAutoSaveOnExitEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SAVE_ON_EXIT, enabled).apply()
    }

    fun isAutoHideOverlayOnGamepadEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_HIDE_OVERLAY_GAMEPAD, true)

    fun setAutoHideOverlayOnGamepadEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_HIDE_OVERLAY_GAMEPAD, enabled).apply()
    }

    fun isTouchHapticEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TOUCH_HAPTIC, true)

    fun setTouchHapticEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TOUCH_HAPTIC, enabled).apply()
    }

    fun isPerfHudEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PERF_HUD, false)

    fun setPerfHudEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PERF_HUD, enabled).apply()
    }

    fun isShakeShortcutEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHAKE_SHORTCUT, true)

    fun setShakeShortcutEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHAKE_SHORTCUT, enabled).apply()
    }

    /** 屏幕快速存档/读档悬浮虚拟按键开关（默认开启，方便触屏玩家一键存读档，可随时在屏幕按键菜单关闭）。 */
    fun isQuickSaveOverlayEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_QUICK_SAVE_OVERLAY, true)

    fun setQuickSaveOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_QUICK_SAVE_OVERLAY, enabled).apply()
    }

    /** 屏幕虚拟「加速 / 快进」悬浮按键开关（默认开启，支持点按切换快进，可随时关闭或编辑拖拽）。 */
    fun isQuickSpeedOverlayEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_QUICK_SPEED_OVERLAY, true)

    fun setQuickSpeedOverlayEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_QUICK_SPEED_OVERLAY, enabled).apply()
    }

    /** 加速倍率：1.5f / 2.0f / 3.0f / 0.0f（不限速 MAX）。 */
    fun getFastForwardSpeed(context: Context): Float =
        normalizeFastForwardSpeed(prefs(context).getFloat(KEY_FAST_FORWARD_SPEED, DEFAULT_FAST_FORWARD_SPEED))

    fun setFastForwardSpeed(context: Context, speed: Float) {
        prefs(context).edit().putFloat(KEY_FAST_FORWARD_SPEED, normalizeFastForwardSpeed(speed)).apply()
    }

    fun normalizeFastForwardSpeed(speed: Float): Float = when {
        speed <= 0.05f -> 0.0f
        speed < 1.75f -> 1.5f
        speed < 2.5f -> 2.0f
        else -> 3.0f
    }

    fun formatSpeedShort(speed: Float): String = when {
        speed <= 0.05f -> "MAX"
        speed < 1.75f -> "1.5x"
        speed < 2.5f -> "2x"
        else -> "3x"
    }

    /** 快捷存读档使用的槽位索引：默认 9（对应原版菜单「快速存档/读档」槽位 10），也可设为 0..5（槽位 1..6）。 */
    fun getQuickStateSlot(context: Context): Int =
        normalizeQuickStateSlot(prefs(context).getInt(KEY_QUICK_STATE_SLOT, DEFAULT_QUICK_STATE_SLOT))

    fun setQuickStateSlot(context: Context, slotIndex: Int) {
        prefs(context).edit().putInt(KEY_QUICK_STATE_SLOT, normalizeQuickStateSlot(slotIndex)).apply()
    }

    fun normalizeQuickStateSlot(slotIndex: Int): Int =
        if (slotIndex in 0..5 || slotIndex == DEFAULT_QUICK_STATE_SLOT) slotIndex else DEFAULT_QUICK_STATE_SLOT

    fun getWiiPresetForGame(context: Context, gameId: String?): WiiControlPreset {
        if (gameId.isNullOrBlank()) return WiiControlPreset.CUSTOM
        val code = prefs(context).getString(KEY_WII_PRESET_PREFIX + gameId.uppercase(), null)
        return WiiControlPreset.fromCode(code)
    }

    fun setWiiPresetForGame(context: Context, gameId: String?, preset: WiiControlPreset) {
        if (gameId.isNullOrBlank()) return
        prefs(context).edit().putString(KEY_WII_PRESET_PREFIX + gameId.uppercase(), preset.code).apply()
    }
}
