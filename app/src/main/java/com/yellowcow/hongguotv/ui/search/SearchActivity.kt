package com.yellowcow.hongguotv.ui.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.yellowcow.hongguotv.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SearchActivity : FragmentActivity() {
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var grid: SearchFragment
    private var debounceJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)
        input = findViewById(R.id.search_input)
        status = findViewById(R.id.search_status)

        // Grid host must not steal focus while typing.
        findViewById<android.view.View>(R.id.search_grid_host).apply {
            isFocusable = false
            isFocusableInTouchMode = false
        }

        grid = if (savedInstanceState == null) {
            SearchFragment().also {
                supportFragmentManager.beginTransaction()
                    .replace(R.id.search_grid_host, it, TAG_GRID)
                    .commitNow()
            }
        } else {
            supportFragmentManager.findFragmentByTag(TAG_GRID) as SearchFragment
        }

        grid.setStatusListener { status.text = it }
        // Keep typing uninterrupted — results update in the background.
        grid.stealFocusOnResults = false

        input.doAfterTextChanged { editable ->
            grid.stealFocusOnResults = false
            debounceJob?.cancel()
            val q = editable?.toString().orEmpty()
            debounceJob = lifecycleScope.launch {
                delay(450)
                // Skip if text changed again / activity finishing.
                if (input.text?.toString() != q) return@launch
                grid.search(q)
            }
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                debounceJob?.cancel()
                hideIme()
                val q = input.text?.toString().orEmpty()
                grid.stealFocusOnResults = true
                grid.search(q)
                true
            } else {
                false
            }
        }
        input.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                hideIme()
                grid.focusWall()
                true
            } else {
                false
            }
        }

        applyQuery(intent.getStringExtra(EXTRA_QUERY), focusWall = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyQuery(intent.getStringExtra(EXTRA_QUERY), focusWall = true)
    }

    private fun applyQuery(preset: String?, focusWall: Boolean) {
        val q = preset.orEmpty()
        if (q.isNotBlank()) {
            input.setText(q)
            debounceJob?.cancel()
            grid.stealFocusOnResults = focusWall
            input.setSelection(q.length)
            hideIme()
            grid.search(q)

        } else {
            input.post {
                input.requestFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun hideIme() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(input.windowToken, 0)
    }

    companion object {
        const val EXTRA_QUERY = "query"
        private const val TAG_GRID = "search_grid"

        fun intent(context: Context, query: String? = null): Intent =
            Intent(context, SearchActivity::class.java).apply {
                if (!query.isNullOrBlank()) putExtra(EXTRA_QUERY, query)
            }
    }
}
