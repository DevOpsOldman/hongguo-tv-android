package com.yellowcow.hongguotv.ui.detail

import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.leanback.widget.Presenter
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.model.EpisodeItem

/** Chip-style episode buttons, aligned with web 「选集」 pills. */
class EpisodePresenter : Presenter() {
    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val density = parent.resources.displayMetrics.density
        val minW = (112 * density).toInt()
        val padH = (20 * density).toInt()
        val padV = (14 * density).toInt()
        val view = TextView(parent.context).apply {
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).also { lp ->
                val gap = (10 * density).toInt()
                lp.setMargins(gap, gap, gap, gap)
            }
            minWidth = minW
            gravity = Gravity.CENTER
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(padH, padV, padH, padV)
            textSize = 16f
            setTextColor(Color.WHITE)
            background = ContextCompat.getDrawable(context, R.drawable.bg_episode_chip)
            // Scale up slightly when focused so D-pad selection is obvious.
            setOnFocusChangeListener { v, hasFocus ->
                v.animate()
                    .scaleX(if (hasFocus) 1.08f else 1f)
                    .scaleY(if (hasFocus) 1.08f else 1f)
                    .setDuration(120)
                    .start()
                (v as TextView).setTextColor(
                    if (hasFocus) Color.WHITE else Color.parseColor("#FFE8E8E8"),
                )
            }
        }
        return ViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val ep = item as EpisodeItem
        (viewHolder.view as TextView).text = ep.name.ifBlank { "第 ${ep.index + 1} 集" }
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {
        (viewHolder.view as TextView).text = ""
    }
}
