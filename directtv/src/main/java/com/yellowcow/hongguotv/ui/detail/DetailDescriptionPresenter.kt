package com.yellowcow.hongguotv.ui.detail

import androidx.leanback.widget.AbstractDetailsDescriptionPresenter
import com.yellowcow.hongguotv.model.SeriesDetail

class DetailDescriptionPresenter : AbstractDetailsDescriptionPresenter() {
    override fun onBindDescription(viewHolder: ViewHolder, item: Any) {
        val detail = item as? SeriesDetail ?: return
        viewHolder.title.text = detail.title
        viewHolder.subtitle.text = detail.remarks.ifBlank { detail.tags.joinToString(" · ") }
        // Keep overview compact so the 「选集」 row below remains visible on TV.
        val desc = detail.description.ifBlank { "暂无简介" }
        viewHolder.body.text = if (desc.length > 120) desc.take(120) + "…" else desc
    }
}
