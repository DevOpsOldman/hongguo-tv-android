package com.yellowcow.hongguotv.ui.browse

import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.leanback.widget.Presenter
import com.yellowcow.hongguotv.R

/** Wide focusable setting row for the TV settings page. */
class SettingItemPresenter : Presenter() {
    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val density = parent.resources.displayMetrics.density
        val padH = (28 * density).toInt()
        val padV = (20 * density).toInt()
        val root = LinearLayout(parent.context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.MarginLayoutParams(
                (560 * density).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).also { lp ->
                val g = (12 * density).toInt()
                lp.setMargins(g, g, g, g)
            }
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setPadding(padH, padV, padH, padV)
            background = ContextCompat.getDrawable(context, R.drawable.bg_episode_chip)
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(parent.context).apply {
            id = TITLE_ID
            textSize = 20f
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(parent.context).apply {
            id = SUBTITLE_ID
            textSize = 14f
            setTextColor(Color.parseColor("#FFB0B8C8"))
        }
        root.addView(title)
        root.addView(subtitle)
        root.setOnFocusChangeListener { v, hasFocus ->
            v.animate()
                .scaleX(if (hasFocus) 1.04f else 1f)
                .scaleY(if (hasFocus) 1.04f else 1f)
                .setDuration(120)
                .start()
        }
        return ViewHolder(root)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val setting = item as SettingItem
        val root = viewHolder.view as LinearLayout
        root.findViewById<TextView>(TITLE_ID).text = setting.title
        root.findViewById<TextView>(SUBTITLE_ID).text = setting.subtitle
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit

    companion object {
        private const val TITLE_ID = 0x7f0a0101
        private const val SUBTITLE_ID = 0x7f0a0102
    }
}
