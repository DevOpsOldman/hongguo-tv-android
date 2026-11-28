package com.yellowcow.hongguotv.ui.detail

import android.view.ViewGroup
import androidx.leanback.widget.Presenter
import android.widget.TextView
import com.yellowcow.hongguotv.model.EpisodeItem

class EpisodePresenter : Presenter() {
    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val view = TextView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(48, 32, 48, 32)
            textSize = 18f
        }
        return ViewHolder(view)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val ep = item as EpisodeItem
        (viewHolder.view as TextView).text = ep.name
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {
        (viewHolder.view as TextView).text = ""
    }
}