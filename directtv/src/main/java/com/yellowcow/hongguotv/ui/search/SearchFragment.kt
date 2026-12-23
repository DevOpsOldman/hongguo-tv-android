package com.yellowcow.hongguotv.ui.search

import android.os.Bundle
import android.view.View
import androidx.leanback.app.VerticalGridSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.FocusHighlight
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.OnItemViewSelectedListener
import androidx.leanback.widget.VerticalGridPresenter
import androidx.leanback.widget.VerticalGridView
import androidx.lifecycle.lifecycleScope
import com.yellowcow.hongguotv.HongguoTvApp
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.VodItem
import com.yellowcow.hongguotv.ui.browse.EmptyHint
import com.yellowcow.hongguotv.ui.browse.GridItemPresenterSelector
import com.yellowcow.hongguotv.ui.detail.DetailActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Flat 5-column poster wall for search results, with lazy page loading. */
class SearchFragment : VerticalGridSupportFragment() {
    private val gridAdapter = ArrayObjectAdapter(GridItemPresenterSelector())
    private val seenIds = LinkedHashSet<String>()
    private var searchJob: Job? = null
    private var statusListener: ((String) -> Unit)? = null
    private var currentQuery = ""
    private var nextPage = 1
    private var hasMore = false
    private var loading = false

    /** When false (default while typing), results never steal EditText focus. */
    var stealFocusOnResults: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val gridPresenter = VerticalGridPresenter(FocusHighlight.ZOOM_FACTOR_MEDIUM, false).apply {
            numberOfColumns = COLUMNS
            shadowEnabled = true
        }
        setGridPresenter(gridPresenter)
        adapter = gridAdapter
        onItemViewClickedListener = OnItemViewClickedListener { _, item, _, _ ->
            if (item is VodItem) {
                startActivity(DetailActivity.intent(requireContext(), item.id, item.title))
            }
        }
        setOnItemViewSelectedListener(
            OnItemViewSelectedListener { _, item, _, _ ->
                if (item !is VodItem) return@OnItemViewSelectedListener
                val index = gridAdapter.indexOf(item)
                if (index >= 0 && index >= gridAdapter.size() - PREFETCH_REMAINING) {
                    loadMore()
                }
            },
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.post { configureGridView(view) }
    }

    private fun configureGridView(root: View) {
        val grid = root.findViewById<VerticalGridView>(androidx.leanback.R.id.browse_grid) ?: return
        val lp = grid.layoutParams
        lp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT
        grid.layoutParams = lp
        grid.setPadding(0, 0, 0, 0)
        grid.clipToPadding = false
        grid.setGravity(android.view.Gravity.TOP or android.view.Gravity.START)
        grid.itemAlignmentOffset = 0
        grid.itemAlignmentOffsetPercent = VerticalGridView.ITEM_ALIGN_OFFSET_PERCENT_DISABLED
        grid.windowAlignmentOffsetPercent = 0f
    }

    fun setStatusListener(listener: (String) -> Unit) {
        statusListener = listener
    }

    fun focusWall() {
        view?.findViewById<VerticalGridView>(androidx.leanback.R.id.browse_grid)?.requestFocus()
    }

    fun search(query: String) {
        searchJob?.cancel()
        loading = false
        val q = query.trim()
        currentQuery = q
        nextPage = 1
        hasMore = true
        seenIds.clear()
        gridAdapter.clear()
        if (q.isEmpty()) {
            statusListener?.invoke("")
            return
        }
        statusListener?.invoke(getString(R.string.search_loading))
        loadMore()
    }

    private fun loadMore() {
        val q = currentQuery
        if (q.isEmpty() || loading || !hasMore) return
        val page = nextPage
        loading = true
        searchJob = lifecycleScope.launch {
            val app = requireActivity().application as HongguoTvApp
            val result = withContext(Dispatchers.IO) { app.engines.search(q, page) }
            if (currentQuery != q) return@launch

            val pageItems: List<VodItem>
            val apiHasMore: Boolean
            val partial = result is EngineOutcome.Ok && result.value.channel == "category-search"
            val emptyText = when {
                result is EngineOutcome.Err -> "红果搜索暂不可用，请稍后重试"
                partial -> "红果短剧分类前 3 页内未找到匹配影片"
                else -> getString(R.string.search_empty)
            }
            when (result) {
                is EngineOutcome.Ok -> {
                    pageItems = result.value.items
                    apiHasMore = result.value.hasMore
                }
                is EngineOutcome.Err -> {
                    pageItems = emptyList()
                    apiHasMore = false
                }
            }

            var added = 0
            for (item in pageItems) {
                if (item.id.isBlank()) continue
                if (seenIds.add(item.id)) {
                    gridAdapter.add(item)
                    added++
                }
            }

            if (page == 1 && added == 0) {
                gridAdapter.add(EmptyHint(emptyText))
                statusListener?.invoke(emptyText)
            } else if (gridAdapter.size() > 0 && gridAdapter.get(0) !is EmptyHint) {
                statusListener?.invoke(
                    getString(R.string.search_result_count, q, seenIds.size) +
                        if (partial) " · 仅红果短剧分类前 3 页" else "",
                )
                if (stealFocusOnResults && page == 1) {
                    stealFocusOnResults = false
                    view?.post { focusWall() }
                }
            }

            nextPage = page + 1
            hasMore = apiHasMore && added > 0
            loading = false
            if (hasMore && gridAdapter.size() < PREFETCH_REMAINING) {
                loadMore()
            }
        }
    }

    companion object {
        private const val COLUMNS = 5
        private const val PREFETCH_REMAINING = COLUMNS * 2
    }
}
