package com.yellowcow.hongguotv.ui.browse

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import androidx.leanback.widget.ImageCardView
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.PresenterSelector
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.yellowcow.hongguotv.model.VodItem

/** Poster tile for the flat VerticalGrid wall. */
class CardPresenter : Presenter() {
    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val card = ImageCardView(parent.context).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setMainImageDimensions(CARD_WIDTH, CARD_HEIGHT)
            infoVisibility = ImageCardView.CARD_REGION_VISIBLE_ACTIVATED
        }
        return ViewHolder(card)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        val vod = item as? VodItem ?: return
        val card = viewHolder.view as ImageCardView
        card.titleText = vod.title
        card.contentText = vod.remarks.ifBlank { vod.tags.joinToString(" · ") }
        val placeholder = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 10f
            setColor(Color.parseColor("#243044"))
        }
        if (vod.cover.isNotBlank()) {
            Glide.with(card.context)
                .load(vod.cover)
                .placeholder(placeholder)
                .error(placeholder)
                .centerCrop()
                .transition(DrawableTransitionOptions.withCrossFade())
                .into(card.mainImageView)
        } else {
            card.mainImage = placeholder
        }
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) {
        val card = viewHolder.view as ImageCardView
        Glide.with(card.context).clear(card.mainImageView)
        card.mainImage = null
    }

    companion object {
        // 5-column flat wall on 1080p
        const val CARD_WIDTH = 200
        const val CARD_HEIGHT = 300
    }
}

/** Selects card vs empty-hint presenters for the grid adapter. */
class GridItemPresenterSelector : PresenterSelector() {
    private val card = CardPresenter()
    private val empty = EmptyHintPresenter()
    private val all = arrayOf<Presenter>(card, empty)

    override fun getPresenter(item: Any?): Presenter =
        if (item is EmptyHint) empty else card

    override fun getPresenters(): Array<Presenter> = all
}
