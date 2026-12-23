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
            .followSslRedirects(false)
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
        try {
            fetchApi(req)
        } catch (e: Exception) {
            // Anonymous GitHub API calls may be rate limited. The official latest URL
            // redirects to a stable tag. Only use our exact release naming convention.
            val root = "https://github.com/$owner/$repo/releases"
            val request = Request.Builder().url("$root/latest").get().build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful)
                val page = response.request.url.toString()
                val tag = page.removePrefix("$root/tag/")
                check(stable.matches(tag))
                val apk = "hongguo-tv-${tag.drop(1)}.apk"
                GitHubRelease(tag, tag, "", page, "$root/download/$tag/$apk", apk, null)
            }
        }
    }

    private val stable = Regex("""v[0-9]+[.][0-9]+[.][0-9]+""")

    private fun fetchApi(req: Request): GitHubRelease =
        client.newCall(req).execute().use { resp ->

            if (!resp.isSuccessful) {
                error("GitHub HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()

            parseRelease(JSONObject(body))
        }

    private fun parseRelease(json: JSONObject): GitHubRelease {
        val tag = json.getString("tag_name")
        check(!json.optBoolean("draft") && !json.optBoolean("prerelease") && stable.matches(tag))
        val assets = json.optJSONArray("assets") ?: JSONArray()
        var apkUrl: String? = null
        var apkName: String? = null
        var digest: String? = null
        var apkSize: Long? = null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            if (name != "hongguo-tv-${tag.drop(1)}.apk") continue
            digest = a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            apkUrl = a.optString("browser_download_url").ifBlank { null }
            check(apkUrl == "https://github.com/$owner/$repo/releases/download/$tag/$name")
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
            sha256 = digest,
        )
    }
}
