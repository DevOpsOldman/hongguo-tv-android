package com.yellowcow.hongguotv

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.FragmentActivity
import com.yellowcow.hongguotv.ui.browse.MainBrowseFragment
import com.yellowcow.hongguotv.update.AppUpdateManager

class MainActivity : FragmentActivity() {
    /** Ignore Back briefly after resume so a leftover remote Back does not exit the app. */
    private var absorbBackUntilElapsed: Long = 0L
    private var sawStart: Boolean = false
    private var updateChecked: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (SystemClock.elapsedRealtime() < absorbBackUntilElapsed) {
                        return
                    }
                    // Delegate to Leanback headers-transition / default finish.
                    isEnabled = false
                    try {
                        onBackPressedDispatcher.onBackPressed()
                    } finally {
                        isEnabled = true
                    }
                }
            },
        )
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(android.R.id.content, MainBrowseFragment(), TAG_BROWSE)
                .commit()
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        AppUpdateManager.resumeInstall(this)
        if (!updateChecked) {
            updateChecked = true
            window.decorView.post { AppUpdateManager.checkOnLaunch(this) }
        }
    }

    override fun onStart() {
        super.onStart()
        if (sawStart) {
            // Returning from detail/player
            absorbBackUntilElapsed = SystemClock.elapsedRealtime() + 1_500
            window.decorView.post {
                browse()?.ensureContentVisible()
            }
        }
        sawStart = true
    }

    override fun onResume() {
        super.onResume()
        browse()?.ensureContentVisible()
    }

    private fun browse(): MainBrowseFragment? =
        supportFragmentManager.findFragmentByTag(TAG_BROWSE) as? MainBrowseFragment

    companion object {
        private const val TAG_BROWSE = "main_browse"
    }
}
