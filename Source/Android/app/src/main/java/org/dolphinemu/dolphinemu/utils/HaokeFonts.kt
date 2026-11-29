// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap

/**
 * Haoke Scheme C 字体管理器：统一加载随包发布的免费可商用字体
 * Noto Sans SC（SIL OFL 1.1，assets/fonts/NotoSansSC-VF.ttf，许可位于 LICENSES/NotoSansSC-OFL.txt）。
 * 在 Android 8.0+ (API 26+) 通过 Typeface.Builder + wght 轴精确实例化真实字重并缓存，
 * 避免系统默认字体回退或伪粗体造成的字形偏移。
 */
object HaokeFonts {
    private const val FONT_ASSET = "fonts/NotoSansSC-VF.ttf"
    private val cache = ConcurrentHashMap<Int, Typeface>()

    fun typeface(context: Context, weight: Int = 400): Typeface {
        val clamped = weight.coerceIn(300, 900)
        return cache.getOrPut(clamped) {
            val appCtx = context.applicationContext
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val builder = Typeface.Builder(appCtx.assets, FONT_ASSET)
                        .setFontVariationSettings("'wght' $clamped")
                        .setWeight(clamped)
                    builder.build() ?: Typeface.DEFAULT
                } else {
                    val base = Typeface.createFromAsset(appCtx.assets, FONT_ASSET)
                    if (clamped >= 600) Typeface.create(base, Typeface.BOLD) else base
                }
            } catch (_: Throwable) {
                if (clamped >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
    }

    fun apply(textView: TextView, weight: Int = 500) {
        textView.typeface = typeface(textView.context, weight)
    }

    /** 递归为整棵 View 树统一挂载 Noto Sans SC，保留粗体语义字重（700）与常规字重（500）。 */
    fun applyTree(root: View) {
        when (root) {
            is TextView -> {
                val style = root.typeface?.style ?: Typeface.NORMAL
                val weight = if ((style and Typeface.BOLD) != 0) 700 else 500
                root.typeface = typeface(root.context, weight)
            }
            is ViewGroup -> {
                for (i in 0 until root.childCount) {
                    applyTree(root.getChildAt(i))
                }
            }
        }
    }
}
