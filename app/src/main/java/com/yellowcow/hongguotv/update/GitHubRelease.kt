package com.yellowcow.hongguotv.update

data class GitHubRelease(
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSize: Long?,
    val sha256: String? = null,
) {
    /** Normalized version string without leading `v`/`V`. */
    val versionName: String
        get() = tagName.trim().removePrefix("v").removePrefix("V").trim()
}
