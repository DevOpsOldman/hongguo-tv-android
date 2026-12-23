package com.yellowcow.hongguotv.update

import android.content.Context
import com.yellowcow.hongguotv.R

/**
 * Runtime switch for automatic GitHub update checks.
 * Default comes from [R.bool.version_update_enabled] until the user toggles it on TV.
 */
object UpdatePreferences {
    private const val PREF = "github_app_update"
    private const val KEY_AUTO = "auto_update_enabled"
    private const val KEY_AUTO_SET = "auto_update_user_set"

    fun isAutoUpdateEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_AUTO_SET) && !prefs.contains(KEY_AUTO)) {
            return context.resources.getBoolean(R.bool.version_update_enabled)
        }
        return prefs.getBoolean(KEY_AUTO, context.resources.getBoolean(R.bool.version_update_enabled))
    }

    fun setAutoUpdateEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO, enabled)
            .putBoolean(KEY_AUTO_SET, true)
            .apply()
    }

    fun toggleAutoUpdate(context: Context): Boolean {
        val next = !isAutoUpdateEnabled(context)
        setAutoUpdateEnabled(context, next)
        return next
    }
}
