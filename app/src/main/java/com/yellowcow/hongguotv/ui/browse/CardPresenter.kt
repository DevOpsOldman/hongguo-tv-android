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
            val bitmap = android.graphics.Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val colors = listOf("#156064", "#39497F", "#923B48", "#A05C32")
            val accent = Color.parseColor(colors[(vod.id.hashCode() ushr 1) % colors.size])
            paint.shader = android.graphics.LinearGradient(0f, 0f, 200f, 300f, accent, Color.rgb(11,20,37), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0x20ffffff
            paint.style = android.graphics.Paint.Style.STROKE
            paint.strokeWidth = 2f
            repeat(9) { canvas.drawCircle(175f, 75f, 22f + 9f * it, paint) }
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = Color.WHITE
            paint.textSize = 15f
            canvas.drawText("映 厅    /    FILM", 14f, 32f, paint)
            paint.textSize = 29f
            paint.isFakeBoldText = true
            canvas.drawText(vod.title.substringBefore(" •").take(5), 14f, 218f, paint)
            paint.textSize = 16f
            paint.isFakeBoldText = false
            canvas.drawText(vod.remarks.take(12), 14f, 265f, paint)
            card.mainImage = android.graphics.drawable.BitmapDrawable(card.resources, bitmap)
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

/** Selects card vs empty-hint / setting presenters for the grid adapter. */
class GridItemPresenterSelector : PresenterSelector() {
    private val card = CardPresenter()
    private val empty = EmptyHintPresenter()

    private val setting = SettingItemPresenter()
    private val all = arrayOf<Presenter>(card, empty, setting)

    override fun getPresenter(item: Any?): Presenter = when (item) {
        is EmptyHint -> empty
        is SettingItem -> setting

        else -> card
    }

    override fun getPresenters(): Array<Presenter> = all
}
