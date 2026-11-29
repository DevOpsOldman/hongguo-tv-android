package com.yellowcow.hongguotv.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GitHubUpdateClient(
    private val owner: String,
    private val repo: String,
    private val client: OkHttpClient = defaultClient(),
) {
    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    suspend fun fetchLatestRelease(): GitHubRelease? = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "hongguo-tv-android")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (resp.code == 404) return@withContext null
            if (!resp.isSuccessful) {
                error("GitHub HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@withContext null
            parseRelease(JSONObject(body))
        }
    }

    private fun parseRelease(json: JSONObject): GitHubRelease {
        val assets = json.optJSONArray("assets") ?: JSONArray()
        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize: Long? = null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            apkUrl = a.optString("browser_download_url").ifBlank { null }
            apkName = name
            apkSize = a.optLong("size").takeIf { it > 0 }
            // Prefer names containing hongguo / tv when multiple APKs exist.
            if (name.contains("hongguo", ignoreCase = true) || name.contains("tv", ignoreCase = true)) {
                break
            }
        }
        return GitHubRelease(
            tagName = json.optString("tag_name"),
            name = json.optString("name"),
            body = json.optString("body"),
            htmlUrl = json.optString("html_url"),
            apkUrl = apkUrl,
            apkName = apkName,
            apkSize = apkSize,
        )
    }
}
