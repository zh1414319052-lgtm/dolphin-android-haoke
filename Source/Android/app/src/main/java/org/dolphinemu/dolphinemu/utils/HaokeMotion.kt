// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator

/**
 * Haoke Scheme C 动效参数与交互反馈工具。
 * 参数与工作台导出的 MotionTokens（dolphin_scheme_c.haoke-ui.json）同源：
 * - quick = 140ms（物理按键按压反馈）
 * - normal = 260ms（平台切换、收藏台/网格切换、页面进退）
 * - sheet = 300ms（底部弹层开合）
 * 所有动效自动遵循系统“减少动态效果 / 动画时长缩放”设置，业务状态提交不依赖动画结束回调。
 */
object HaokeMotion {
    const val DURATION_QUICK_MS = 140L
    const val DURATION_NORMAL_MS = 260L
    const val DURATION_SHEET_MS = 300L
    const val DURATION_DRAWER_MS = 280L

    val EASE_OUT_CUBIC = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    val EASE_SPRING_SETTLE = PathInterpolator(0.2f, 0.9f, 0.2f, 1.0f)

    fun isReducedMotion(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Throwable) {
            false
        }
    }

    /** 为 2.5D 硬件物理按钮挂载细腻的按压阻尼缩放（仅视觉反馈，绝不拦截点击事件）。 */
    fun attachHardwarePress(view: View, pressedScale: Float = 0.96f) {
        view.setOnTouchListener { v, event ->
            if (!isReducedMotion(v.context)) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(pressedScale)
                            .scaleY(pressedScale)
                            .setDuration(DURATION_QUICK_MS)
                            .setInterpolator(EASE_OUT_CUBIC)
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(DURATION_QUICK_MS)
                            .setInterpolator(EASE_SPRING_SETTLE)
                            .start()
                    }
                }
            }
            false
        }
    }

    /** 跨视图切换（收藏台 <-> 网格）柔和淡入过渡，减少动态效果下立即切换。 */
    fun crossFadeSwitch(showView: View, hideView: View) {
        if (showView.visibility == View.VISIBLE && hideView.visibility != View.VISIBLE) return
        val reduced = isReducedMotion(showView.context)
        showView.animate().cancel()
        hideView.animate().cancel()
        if (reduced) {
            hideView.visibility = View.GONE
            hideView.alpha = 1f
            showView.alpha = 1f
            showView.visibility = View.VISIBLE
            return
        }
        hideView.visibility = View.GONE
        hideView.alpha = 1f
        showView.alpha = 0f
        showView.scaleX = 0.985f
        showView.scaleY = 0.985f
        showView.visibility = View.VISIBLE
        showView.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(DURATION_NORMAL_MS)
            .setInterpolator(EASE_OUT_CUBIC)
            .start()
    }
}
