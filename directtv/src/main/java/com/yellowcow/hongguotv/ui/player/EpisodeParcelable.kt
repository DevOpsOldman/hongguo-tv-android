package com.yellowcow.hongguotv.ui.player

import android.os.Parcelable
import com.yellowcow.hongguotv.model.EpisodeItem
import kotlinx.parcelize.Parcelize

@Parcelize
data class EpisodeParcelable(
    val id: String,
    val name: String,
    val index: Int,
) : Parcelable {
    fun toEpisode(): EpisodeItem = EpisodeItem(id, name, index)

    companion object {
        fun from(ep: EpisodeItem) = EpisodeParcelable(ep.id, ep.name, ep.index)
    }
}
