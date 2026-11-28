package com.yellowcow.hongguotv.ui.browse

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.leanback.app.BrowseSupportFragment
import androidx.leanback.app.RowsSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.FocusHighlight
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.PageRow
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.PresenterSelector
import androidx.leanback.widget.Row
import androidx.lifecycle.lifecycleScope
import com.yellowcow.hongguotv.HongguoTvApp
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.VodItem
import com.yellowcow.hongguotv.ui.detail.DetailActivity
import com.yellowcow.hongguotv.ui.search.SearchActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android TV home: left headers switch pages (PageRow), right side is 10-foot poster shelves.
 */
class MainBrowseFragment : BrowseSupportFragment() {
    private lateinit var rowsAdapter: ArrayObjectAdapter
    private val pageKeys = LinkedHashMap<Long, String>()

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        title = getString(R.string.browse_title)
        headersState = HEADERS_ENABLED
        isHeadersTransitionOnBackEnabled = true
        brandColor = ContextCompat.getColor(requireContext(), R.color.fastlane_background)
        searchAffordanceColor = ContextCompat.getColor(requireContext(), R.color.search_opaque)

        rowsAdapter = ArrayObjectAdapter(PageRowPresenterSelector())
        adapter = rowsAdapter
        mainFragmentRegistry.registerFragment(PageRow::class.java, PageRowFragmentFactory())

        setOnSearchClickedListener {
            startActivity(SearchActivity.intent(requireContext()))
        }

        buildHeaders()
        // Expand headers so left category rail is visible like typical TV apps.
        startHeadersTransition(true)
    }

    private fun buildHeaders() {
        rowsAdapter.clear()
        pageKeys.clear()
        var id = 1L

        fun addPage(title: String, key: String) {
            pageKeys[id] = key
            rowsAdapter.add(PageRow(HeaderItem(id, title)))
            id++
        }

        // Content categories first — avoid landing on empty history.
        val app = requireActivity().application as HongguoTvApp
        for (cat in app.engines.builtin.categories()) {
            addPage(cat.name, "$PAGE_CATEGORY_PREFIX${cat.id}")
        }
        addPage(getString(R.string.row_history), PAGE_HISTORY)
        addPage(getString(R.string.row_favorites), PAGE_FAVORITES)
    }

    fun pageKeyFor(headerId: Long): String = pageKeys[headerId].orEmpty()

    /** Called when returning from player/detail so the poster wall is not blank. */
    fun reloadVisiblePage() {
        if (!::rowsAdapter.isInitialized) return
        if (rowsAdapter.size() == 0) {
            buildHeaders()
            startHeadersTransition(true)
        }
        (mainFragment as? CategoryRowsFragment)?.reload()
    }

    fun ensureContentVisible() {
        if (!::rowsAdapter.isInitialized) return
        val page = mainFragment as? CategoryRowsFragment
        if (page == null || page.isEmpty()) {
            reloadVisiblePage()
        }
    }

    private class PageRowPresenterSelector : PresenterSelector() {
        private val pagePresenter = androidx.leanback.widget.InvisibleRowPresenter()
        override fun getPresenter(item: Any?): Presenter = pagePresenter
        override fun getPresenters(): Array<Presenter> = arrayOf(pagePresenter)
    }

    private inner class PageRowFragmentFactory :
        BrowseSupportFragment.FragmentFactory<RowsSupportFragment>() {
        override fun createFragment(row: Any?): RowsSupportFragment {
            val headerId = (row as Row).headerItem.id
            return CategoryRowsFragment.newInstance(pageKeyFor(headerId))
        }
    }

    companion object {
        const val PAGE_HISTORY = "history"
        const val PAGE_FAVORITES = "favorites"
        const val PAGE_CATEGORY_PREFIX = "cat:"
    }
}

class CategoryRowsFragment : RowsSupportFragment() {
    private val cardPresenter = CardPresenter()
    private val rowsAdapter = ArrayObjectAdapter(
        ListRowPresenter(FocusHighlight.ZOOM_FACTOR_LARGE, true).apply {
            shadowEnabled = true
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        adapter = rowsAdapter
        onItemViewClickedListener = OnItemViewClickedListener { _, item, _, _ ->
            if (item is VodItem) {
                startActivity(DetailActivity.intent(requireContext(), item.id, item.title))
            }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        loadPage(arguments?.getString(ARG_PAGE).orEmpty())
    }

    override fun onResume() {
        super.onResume()
        // Returning from detail/player can leave PageRow content detached — reload if empty.
        if (rowsAdapter.size() == 0) {
            reload()
        }
    }

    fun isEmpty(): Boolean = rowsAdapter.size() == 0

    fun reload() {
        loadPage(arguments?.getString(ARG_PAGE).orEmpty())
    }

    private fun loadPage(pageKey: String) {
        val app = requireActivity().application as HongguoTvApp
        lifecycleScope.launch {
            rowsAdapter.clear()
            when {
                pageKey == MainBrowseFragment.PAGE_HISTORY -> {
                    val items = withContext(Dispatchers.IO) {
                        app.library.recentHistory().map {
                            VodItem(it.seriesId, it.title, it.cover, remarks = it.episodeName)
                        }
                    }
                    if (items.isEmpty()) {
                        addEmptyHint(getString(R.string.empty_history))
                    } else {
                        addShelf(getString(R.string.row_history), items)
                    }
                }
                pageKey == MainBrowseFragment.PAGE_FAVORITES -> {
                    val items = withContext(Dispatchers.IO) {
                        app.library.favorites().map {
                            VodItem(it.seriesId, it.title, it.cover, remarks = it.remarks)
                        }
                    }
                    if (items.isEmpty()) {
                        addEmptyHint(getString(R.string.empty_favorites))
                    } else {
                        addShelf(getString(R.string.row_favorites), items)
                    }
                }
                pageKey.startsWith(MainBrowseFragment.PAGE_CATEGORY_PREFIX) -> {
                    val catId = pageKey.removePrefix(MainBrowseFragment.PAGE_CATEGORY_PREFIX)
                    val catName = app.engines.builtin.categories().find { it.id == catId }?.name
                        ?: catId
                    app.engines.resetFallback()
                    val page1 = withContext(Dispatchers.IO) { app.engines.category(catId, 1) }
                    val items = when (page1) {
                        is EngineOutcome.Ok -> page1.value.items
                        is EngineOutcome.Err -> {
                            val demo = withContext(Dispatchers.IO) { app.engines.demo.home(1) }
                            (demo as? EngineOutcome.Ok)?.value?.items.orEmpty()
                        }
                    }
                    if (items.isEmpty()) {
                        addEmptyHint(getString(R.string.error_network))
                    } else {
                        addShelf(catName, items.take(12))
                        if (items.size > 12) {
                            addShelf(getString(R.string.row_more), items.drop(12))
                        }
                        val page2 = withContext(Dispatchers.IO) { app.engines.category(catId, 2) }
                        if (page2 is EngineOutcome.Ok && page2.value.items.isNotEmpty()) {
                            addShelf(getString(R.string.row_more_page), page2.value.items)
                        }
                    }
                }
                else -> addEmptyHint(getString(R.string.browse_title))
            }
            if (rowsAdapter.size() > 0) {
                setSelectedPosition(0, true)
            }
        }
    }

    private fun addShelf(title: String, items: List<VodItem>) {
        if (items.isEmpty()) return
        val list = ArrayObjectAdapter(cardPresenter)
        items.forEach { list.add(it) }
        rowsAdapter.add(ListRow(HeaderItem(rowsAdapter.size().toLong(), title), list))
    }

    private fun addEmptyHint(message: String) {
        val list = ArrayObjectAdapter(EmptyHintPresenter())
        list.add(message)
        rowsAdapter.add(ListRow(HeaderItem(0, ""), list))
    }

    companion object {
        private const val ARG_PAGE = "page"

        fun newInstance(pageKey: String): CategoryRowsFragment =
            CategoryRowsFragment().apply {
                arguments = bundleOf(ARG_PAGE to pageKey)
            }
    }
}

/** Simple focusable text card used when a page has no posters. */
private class EmptyHintPresenter : Presenter() {
    override fun onCreateViewHolder(parent: ViewGroup): ViewHolder {
        val tv = TextView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(720, 180)
            gravity = Gravity.CENTER_VERTICAL
            textSize = 22f
            setTextColor(0xFFB0B8C8.toInt())
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(32, 24, 32, 24)
        }
        return ViewHolder(tv)
    }

    override fun onBindViewHolder(viewHolder: ViewHolder, item: Any?) {
        (viewHolder.view as TextView).text = item?.toString().orEmpty()
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
}
