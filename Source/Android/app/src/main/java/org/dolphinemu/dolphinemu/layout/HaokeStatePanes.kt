// SPDX-License-Identifier: GPL-2.0-or-later
package org.dolphinemu.dolphinemu.layout

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.utils.HaokeDisplay

/** Resolve the two panes together before laying out children, even while resizing an open wall. */
class HaokeStatePanes(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    var stateOpen: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val menu = getChildAt(0)
        val remaining = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val compact = HaokeDisplay.singlePane(
            remaining, menu.layoutParams.width, resources.displayMetrics.density,
            resources.configuration.fontScale, resources.configuration.smallestScreenWidthDp >= 600
        )
        val visibility = if (stateOpen && compact) View.GONE else View.VISIBLE
        if (menu.visibility != visibility) menu.visibility = visibility
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/** The host already accounts for the side menu, insets and this card's margins. */
class HaokeStatePanel(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cap = resources.getDimensionPixelSize(R.dimen.haoke_state_max_width)
        val available = MeasureSpec.getSize(widthMeasureSpec)
        val spec = if (cap > 0 && available > cap)
            MeasureSpec.makeMeasureSpec(cap, MeasureSpec.EXACTLY)
        else widthMeasureSpec
        super.onMeasure(spec, heightMeasureSpec)
    }
}
