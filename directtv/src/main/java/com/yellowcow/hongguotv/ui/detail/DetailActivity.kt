package com.yellowcow.hongguotv.ui.detail

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.FragmentActivity

class DetailActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Always return to poster wall (Main), do not finish the task.
                    finish()
                }
            },
        )
        if (savedInstanceState == null) {
            val seriesId = intent.getStringExtra(EXTRA_SERIES_ID).orEmpty()
            val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, DetailFragment.newInstance(seriesId, title))
                .commit()
        }
    }

    companion object {
        private const val EXTRA_SERIES_ID = "series_id"
        private const val EXTRA_TITLE = "title"

        fun intent(context: Context, seriesId: String, title: String): Intent =
            Intent(context, DetailActivity::class.java)
                .putExtra(EXTRA_SERIES_ID, seriesId)
                .putExtra(EXTRA_TITLE, title)
    }
}
