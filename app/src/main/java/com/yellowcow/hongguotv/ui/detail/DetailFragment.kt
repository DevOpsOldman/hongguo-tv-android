package com.yellowcow.hongguotv.ui.detail

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.leanback.app.DetailsSupportFragment
import androidx.leanback.widget.Action
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.ClassPresenterSelector
import androidx.leanback.widget.DetailsOverviewRow
import androidx.leanback.widget.DetailsOverviewRowPresenter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.yellowcow.hongguotv.HongguoTvApp
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.EpisodeItem
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.ui.player.PlaybackActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DetailFragment : DetailsSupportFragment() {
    private var seriesId: String = ""
    private var seriesTitle: String = ""
    private var detail: SeriesDetail? = null
    // Classic (non-full-width) overview leaves room for the 「选集」 ListRow underneath.
    private val overviewPresenter = DetailsOverviewRowPresenter(DetailDescriptionPresenter())
    private val rowsAdapter = ArrayObjectAdapter(ClassPresenterSelector().apply {
        addClassPresenter(DetailsOverviewRow::class.java, overviewPresenter)
        addClassPresenter(
            ListRow::class.java,
            ListRowPresenter().apply {
                shadowEnabled = false
                selectEffectEnabled = false
            },
        )
    })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        seriesId = arguments?.getString(ARG_SERIES_ID).orEmpty()
        seriesTitle = arguments?.getString(ARG_TITLE).orEmpty()
        adapter = rowsAdapter
        overviewPresenter.setOnActionClickedListener { action -> handleAction(action) }
        onItemViewClickedListener = androidx.leanback.widget.OnItemViewClickedListener { _, item, _, _ ->
            when (item) {
                is EpisodeItem -> playEpisode(item)
                is Action -> handleAction(item)
            }
        }
        loadDetail()
    }

    private fun loadDetail() {
        val app = requireActivity().application as HongguoTvApp
        lifecycleScope.launch {
            when (val result = withContext(Dispatchers.IO) { app.engines.detail(seriesId) }) {
                is EngineOutcome.Ok -> bindDetail(result.value, app)
                is EngineOutcome.Err -> {
                    Toast.makeText(
                        requireContext(),
                        result.error.message,
                        Toast.LENGTH_LONG,
                    ).show()
                    // Keep Leanback focusable so BACK still works on a failed load.
                    rowsAdapter.clear()
                    val stub = SeriesDetail(
                        id = seriesId,
                        title = seriesTitle.ifBlank { getString(R.string.browse_title) },
                        cover = "",
                        description = result.error.message,
                        remarks = "",
                        tags = emptyList(),
                        episodes = emptyList(),
                    )
                    val overview = DetailsOverviewRow(stub)
                    overview.actionsAdapter = ArrayObjectAdapter()
                    rowsAdapter.add(overview)
                }
            }
        }
    }

    private suspend fun bindDetail(value: SeriesDetail, app: HongguoTvApp) {
        detail = value
        rowsAdapter.clear()
        val favorite = withContext(Dispatchers.IO) { app.library.isFavorite(value.id) }
        val overview = DetailsOverviewRow(value).apply {
            imageDrawable = null
            val actionAdapter = ArrayObjectAdapter()
            buildActions(favorite).forEach { actionAdapter.add(it) }
            actionsAdapter = actionAdapter
        }
        if (value.cover.isNotBlank()) {
            Glide.with(requireContext()).load(value.cover).into(object :
                com.bumptech.glide.request.target.CustomTarget<android.graphics.drawable.Drawable>(400, 600) {
                override fun onResourceReady(
                    resource: android.graphics.drawable.Drawable,
                    transition: com.bumptech.glide.request.transition.Transition<in android.graphics.drawable.Drawable>?,
                ) {
                    overview.imageDrawable = resource
                    rowsAdapter.notifyArrayItemRangeChanged(0, 1)
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {}
            })
        }
        rowsAdapter.add(overview)
        if (value.episodes.isNotEmpty()) {
            val epAdapter = ArrayObjectAdapter(EpisodePresenter())
            value.episodes.forEach { epAdapter.add(it) }
            val headerLabel = getString(R.string.episodes) + " · ${value.episodes.size}"
            rowsAdapter.add(ListRow(HeaderItem(1, headerLabel), epAdapter))
        }
    }

    private fun handleAction(action: Action) {
        val d = detail ?: return
        val app = requireActivity().application as HongguoTvApp
        when (action.id) {
            ACTION_PLAY -> lifecycleScope.launch {
                val last = app.library.progress(d.id)
                if (isAdded) playEpisode(d.episodes.find { it.id == last?.episodeId })
            }
            ACTION_FAV -> toggleFavorite(app, d)
        }
    }

    private fun buildActions(favorite: Boolean): List<Action> = listOf(
        Action(ACTION_PLAY, getString(R.string.play)),
        Action(
            ACTION_FAV,
            if (favorite) getString(R.string.favorite_remove) else getString(R.string.favorite_add),
        ),
    )

    private fun toggleFavorite(app: HongguoTvApp, value: SeriesDetail) {
        lifecycleScope.launch(Dispatchers.IO) {
            app.library.toggleFavorite(value)
            withContext(Dispatchers.Main) {
                loadDetail()
            }
        }
    }

    private fun playEpisode(episode: EpisodeItem?) {
        val d = detail ?: return
        val ep = episode ?: d.episodes.firstOrNull() ?: return
        startActivity(
            PlaybackActivity.intent(
                requireContext(),
                d.id,
                d.title,
                d.episodes,
                ep.id,
                d.episodes.indexOf(ep),
            ),
        )
    }

    companion object {
        private const val ARG_SERIES_ID = "series_id"
        private const val ARG_TITLE = "title"
        private const val ACTION_PLAY = 1L
        private const val ACTION_FAV = 2L

        fun newInstance(seriesId: String, title: String): DetailFragment =
            DetailFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_SERIES_ID, seriesId)
                    putString(ARG_TITLE, title)
                }
            }
    }
}
