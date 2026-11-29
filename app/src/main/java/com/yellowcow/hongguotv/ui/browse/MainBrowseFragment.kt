package com.yellowcow.hongguotv.ui.browse

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.leanback.app.BrowseSupportFragment
import androidx.leanback.app.VerticalGridSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.FocusHighlight
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.leanback.widget.OnItemViewSelectedListener
import androidx.leanback.widget.PageRow
import androidx.leanback.widget.Presenter
import androidx.leanback.widget.PresenterSelector
import androidx.leanback.widget.Row
import androidx.leanback.widget.VerticalGridPresenter
import androidx.lifecycle.lifecycleScope
import com.yellowcow.hongguotv.HongguoTvApp
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.VodItem
import com.yellowcow.hongguotv.ui.detail.DetailActivity
import com.yellowcow.hongguotv.ui.search.SearchActivity
import com.yellowcow.hongguotv.update.AppUpdateManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android TV home: left headers switch pages (PageRow), right side is a flat poster grid.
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

        val app = requireActivity().application as HongguoTvApp
        // Same class list as NAS webpage chips (/api/home.classes).
        for (cat in app.engines.categories()) {
            addPage(cat.name, "$PAGE_CATEGORY_PREFIX${cat.id}")
        }
        addPage(getString(R.string.row_history), PAGE_HISTORY)
        addPage(getString(R.string.row_favorites), PAGE_FAVORITES)
        addPage(getString(R.string.row_check_update), PAGE_CHECK_UPDATE)

        // Refresh class names from NAS asynchronously, rebuild headers if changed.
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { app.engines.home(1) }
            val latest = app.engines.categories()
            val current = pageKeys.values
                .filter { it.startsWith(PAGE_CATEGORY_PREFIX) }
                .map { it.removePrefix(PAGE_CATEGORY_PREFIX) }
            val latestIds = latest.map { it.id }
            if (latestIds != current) {
                buildHeaders()
            }
        }
    }

    fun pageKeyFor(headerId: Long): String = pageKeys[headerId].orEmpty()

    fun reloadVisiblePage() {
        if (!::rowsAdapter.isInitialized) return
        if (rowsAdapter.size() == 0) {
            buildHeaders()
            startHeadersTransition(true)
        }
        (mainFragment as? CategoryGridFragment)?.reload()
    }

    fun ensureContentVisible() {
        if (!::rowsAdapter.isInitialized) return
        val page = mainFragment as? CategoryGridFragment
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
        BrowseSupportFragment.FragmentFactory<Fragment>() {
        override fun createFragment(row: Any?): Fragment {
            val headerId = (row as Row).headerItem.id
            return CategoryGridFragment.newInstance(pageKeyFor(headerId))
        }
    }

    companion object {
        const val PAGE_HISTORY = "history"
        const val PAGE_FAVORITES = "favorites"
        const val PAGE_CHECK_UPDATE = "check_update"
        const val PAGE_CATEGORY_PREFIX = "cat:"
    }
}

/** Flat poster wall with lazy page loading (same endless scroll as the NAS webpage). */
class CategoryGridFragment :
    VerticalGridSupportFragment(),
    BrowseSupportFragment.MainFragmentAdapterProvider {

    private val gridAdapter = ArrayObjectAdapter(GridItemPresenterSelector())
    private val mainAdapter = BrowseSupportFragment.MainFragmentAdapter(this)
    private val seenIds = LinkedHashSet<String>()
    private var pageKey: String = ""
    private var nextPage = 1
    private var hasMore = true
    private var loading = false
    private var loadJob: Job? = null

    override fun getMainFragmentAdapter(): BrowseSupportFragment.MainFragmentAdapter<*> = mainAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageKey = arguments?.getString(ARG_PAGE).orEmpty()
        val gridPresenter = VerticalGridPresenter(FocusHighlight.ZOOM_FACTOR_MEDIUM, false).apply {
            numberOfColumns = COLUMNS
            shadowEnabled = true
        }
        setGridPresenter(gridPresenter)
        adapter = gridAdapter
        onItemViewClickedListener = OnItemViewClickedListener { _, item, _, _ ->
            when (item) {
                is VodItem -> startActivity(DetailActivity.intent(requireContext(), item.id, item.title))
            }
        }
        // Prefetch next page when D-pad approaches the bottom of the wall.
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

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)
        reload()
    }

    override fun onResume() {
        super.onResume()
        if (gridAdapter.size() == 0 && !loading) {
            reload()
        }
    }

    fun isEmpty(): Boolean = gridAdapter.size() == 0 || gridAdapter.get(0) is EmptyHint

    fun reload() {
        loadJob?.cancel()
        loading = false
        nextPage = 1
        hasMore = true
        seenIds.clear()
        gridAdapter.clear()
        loadMore(reset = true)
    }

    private fun loadMore(reset: Boolean = false) {
        if (loading) return
        if (!reset && !hasMore) return
        val key = pageKey
        if (key.isBlank()) return

        // Local library pages are one-shot lists.
        if (key == MainBrowseFragment.PAGE_HISTORY || key == MainBrowseFragment.PAGE_FAVORITES) {
            if (!reset && gridAdapter.size() > 0) return
            loading = true
            loadJob = lifecycleScope.launch {
                val app = requireActivity().application as HongguoTvApp
                val items = withContext(Dispatchers.IO) {
                    when (key) {
                        MainBrowseFragment.PAGE_HISTORY -> app.library.recentHistory().map {
                            VodItem(it.seriesId, it.title, it.cover, remarks = it.episodeName)
                        }
                        else -> app.library.favorites().map {
                            VodItem(it.seriesId, it.title, it.cover, remarks = it.remarks)
                        }
                    }
                }
                appendItems(
                    items,
                    emptyHint = when (key) {
                        MainBrowseFragment.PAGE_HISTORY -> getString(R.string.empty_history)
                        else -> getString(R.string.empty_favorites)
                    },
                )
                hasMore = false
                loading = false
            }
            return
        }

        if (key == MainBrowseFragment.PAGE_CHECK_UPDATE) {
            if (!reset && gridAdapter.size() > 0) return
            loading = true
            val enabled = AppUpdateManager.isEnabled(requireContext())
            gridAdapter.clear()
            gridAdapter.add(
                EmptyHint(
                    if (enabled) {
                        "正在检查 GitHub Releases…\n也可在 config.xml 将 version_update_enabled 设为 false 关闭"
                    } else {
                        getString(R.string.app_update_disabled)
                    },
                ),
            )
            hasMore = false
            loading = false
            if (enabled) {
                activity?.let { AppUpdateManager.checkManual(it) }
            }
            return
        }

        if (!key.startsWith(MainBrowseFragment.PAGE_CATEGORY_PREFIX)) return
        val catId = key.removePrefix(MainBrowseFragment.PAGE_CATEGORY_PREFIX)
        val page = nextPage
        loading = true
        loadJob = lifecycleScope.launch {
            val app = requireActivity().application as HongguoTvApp
            if (page == 1) app.engines.resetFallback()
            val outcome = withContext(Dispatchers.IO) { app.engines.category(catId, page) }
            val pageItems: List<VodItem> = when (outcome) {
                is EngineOutcome.Ok -> outcome.value.items
                is EngineOutcome.Err -> {
                    if (page == 1) {
                        val demo = withContext(Dispatchers.IO) { app.engines.demo.home(1) }
                        (demo as? EngineOutcome.Ok)?.value?.items.orEmpty()
                    } else {
                        emptyList()
                    }
                }
            }
            val added = appendItems(pageItems, emptyHint = getString(R.string.error_network))
            nextPage = page + 1
            // NAS human/ai often report hasMore=false while later pages still return
            // items. Ignore the flag; stop only when a page adds nothing new.
            hasMore = added > 0
            loading = false
            // Short first pages (e.g. 6 posters) never reach the "near bottom"
            // threshold — chain-load until the wall is tall enough or exhausted.
            if (hasMore && gridAdapter.size() < PREFETCH_REMAINING) {
                loadMore()
            }
        }
    }

    /** @return number of newly appended posters */
    private fun appendItems(items: List<VodItem>, emptyHint: String): Int {
        val fresh = ArrayList<VodItem>(items.size)
        for (item in items) {
            if (item.id.isBlank()) continue
            if (seenIds.add(item.id)) fresh.add(item)
        }
        if (fresh.isEmpty() && gridAdapter.size() == 0) {
            gridAdapter.add(EmptyHint(emptyHint))
            return 0
        }
        // Drop empty-state cell once real posters arrive.
        if (gridAdapter.size() == 1 && gridAdapter.get(0) is EmptyHint && fresh.isNotEmpty()) {
            gridAdapter.clear()
        }
        fresh.forEach { gridAdapter.add(it) }
        return fresh.size
    }

    companion object {
        private const val ARG_PAGE = "page"
        private const val COLUMNS = 5
        /** Start fetching when focus is within ~2 rows of the end. */
        private const val PREFETCH_REMAINING = COLUMNS * 2

        fun newInstance(pageKey: String): CategoryGridFragment =
            CategoryGridFragment().apply {
                arguments = bundleOf(ARG_PAGE to pageKey)
            }
    }
}

data class EmptyHint(val message: String)

/** Focusable empty-state cell inside the poster grid. */
class EmptyHintPresenter : Presenter() {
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
        val msg = when (item) {
            is EmptyHint -> item.message
            else -> item?.toString().orEmpty()
        }
        (viewHolder.view as TextView).text = msg
    }

    override fun onUnbindViewHolder(viewHolder: ViewHolder) = Unit
}
