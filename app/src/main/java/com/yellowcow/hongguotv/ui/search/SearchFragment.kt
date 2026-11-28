package com.yellowcow.hongguotv.ui.search

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.leanback.app.SearchSupportFragment
import androidx.leanback.widget.ArrayObjectAdapter
import androidx.leanback.widget.HeaderItem
import androidx.leanback.widget.ListRow
import androidx.leanback.widget.ListRowPresenter
import androidx.leanback.widget.ObjectAdapter
import androidx.leanback.widget.OnItemViewClickedListener
import androidx.lifecycle.lifecycleScope
import com.yellowcow.hongguotv.HongguoTvApp
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.VodItem
import com.yellowcow.hongguotv.ui.browse.CardPresenter
import com.yellowcow.hongguotv.ui.detail.DetailActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchFragment : SearchSupportFragment(), SearchSupportFragment.SearchResultProvider {
    private val rowsAdapter = ArrayObjectAdapter(ListRowPresenter())
    private val cardPresenter = CardPresenter()
    private var searchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.search_title)
        setSearchResultProvider(this)
        // Emulator / remotes without ASR: clicking mic focuses the text field for IME typing.
        setSpeechRecognitionCallback {
            focusSearchEditText()
        }
        setOnItemViewClickedListener(
            OnItemViewClickedListener { _, item, _, _ ->
                val vod = item as VodItem
                startActivity(DetailActivity.intent(requireContext(), vod.id, vod.title))
            },
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.post {
            focusSearchEditText()
            val preset = activity?.intent?.getStringExtra(SearchActivity.EXTRA_QUERY).orEmpty()
            if (preset.isNotBlank()) {
                setSearchQuery(preset, true)
            }
        }
    }

    private fun focusSearchEditText() {
        val edit = view?.findViewById<EditText>(androidx.leanback.R.id.lb_search_text_editor)
        edit?.let {
            it.isFocusable = true
            it.isFocusableInTouchMode = true
            it.requestFocus()
            val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as? android.view.inputmethod.InputMethodManager
            imm?.showSoftInput(it, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
    }

    override fun getResultsAdapter(): ObjectAdapter = rowsAdapter

    override fun onQueryTextChange(newQuery: String): Boolean {
        searchJob?.cancel()
        if (newQuery.isBlank()) {
            rowsAdapter.clear()
            return true
        }
        if (newQuery.length < 1) return true
        searchJob = lifecycleScope.launch {
            delay(350)
            search(newQuery)
        }
        return true
    }

    override fun onQueryTextSubmit(query: String): Boolean {
        searchJob?.cancel()
        search(query)
        return true
    }

    private fun search(query: String) {
        val app = requireActivity().application as HongguoTvApp
        lifecycleScope.launch {
            rowsAdapter.clear()
            val result = withContext(Dispatchers.IO) { app.engines.search(query, 1) }
            val items = when (result) {
                is EngineOutcome.Ok -> result.value.items
                is EngineOutcome.Err -> emptyList()
            }
            if (items.isEmpty()) {
                val empty = ArrayObjectAdapter(cardPresenter)
                rowsAdapter.add(
                    ListRow(
                        HeaderItem(0, getString(R.string.search_title) + " · 无结果"),
                        empty,
                    ),
                )
                return@launch
            }
            val rowAdapter = ArrayObjectAdapter(cardPresenter)
            items.forEach { rowAdapter.add(it) }
            rowsAdapter.add(ListRow(HeaderItem(0, "「$query」· ${items.size}"), rowAdapter))
            hideIme()
        }
    }

    private fun hideIme() {
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        val token = view?.windowToken ?: return
        imm?.hideSoftInputFromWindow(token, 0)
    }
}
