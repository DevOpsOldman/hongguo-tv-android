package com.yellowcow.hongguotv.net

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EpisodeItem
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.model.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Client for NAS hongguo-web (`/api/home`, `/api/category`, …) — same catalog the webpage uses.
 */
class NasHongguoClient(
    baseUrl: String,
    private val client: OkHttpClient = defaultClient(),
) {
    private val root = baseUrl.trimEnd('/')

    companion object {
        fun defaultClient() = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun home(page: Int = 1): HomePage = withContext(Dispatchers.IO) {
        val json = getJson("/api/home?page=$page")
        HomePage(
            classes = parseClasses(json.optJSONArray("classes")),
            items = parseItems(json.optJSONArray("items")),
            page = json.optInt("page", page),
            hasMore = json.optBoolean("hasMore", false),
        )
    }

    suspend fun category(tid: String, page: Int = 1): PagedItems = withContext(Dispatchers.IO) {
        val json = getJson("/api/category?tid=${enc(tid)}&page=$page")
        PagedItems(
            items = dedupe(parseItems(json.optJSONArray("items"))),
            page = json.optInt("page", page),
            hasMore = json.optBoolean("hasMore", false),
            channel = "nas",
        )
    }

    suspend fun search(keyword: String, page: Int = 1): PagedItems = withContext(Dispatchers.IO) {
        val json = getJson("/api/search?q=${enc(keyword)}&page=$page")
        PagedItems(
            items = dedupe(parseItems(json.optJSONArray("items"))),
            page = json.optInt("page", page),
            hasMore = json.optBoolean("hasMore", json.optInt("total", 0) > page * 20),
            channel = "nas-search",
        )
    }

    suspend fun detail(seriesId: String): SeriesDetail = withContext(Dispatchers.IO) {
        val json = getJson("/api/detail?id=${enc(seriesId)}")
        val episodes = mutableListOf<EpisodeItem>()
        val lines = json.optJSONArray("lines")
        if (lines != null && lines.length() > 0) {
            val eps = lines.optJSONObject(0)?.optJSONArray("episodes")
            if (eps != null) {
                for (i in 0 until eps.length()) {
                    val ep = eps.optJSONObject(i) ?: continue
                    val id = ep.optString("id")
                    if (id.isBlank()) continue
                    episodes += EpisodeItem(
                        id = id,
                        name = ep.optString("name").ifBlank { "第 ${i + 1} 集" },
                        index = i,
                    )
                }
            }
        }
        if (episodes.isEmpty()) {
            val flat = json.optJSONArray("episodes")
            if (flat != null) {
                for (i in 0 until flat.length()) {
                    val ep = flat.optJSONObject(i) ?: continue
                    val id = ep.optString("id")
                    if (id.isBlank()) continue
                    episodes += EpisodeItem(
                        id = id,
                        name = ep.optString("name").ifBlank { "第 ${i + 1} 集" },
                        index = i,
                    )
                }
            }
        }
        SeriesDetail(
            id = json.optString("id").ifBlank { seriesId },
            title = json.optString("title"),
            cover = json.optString("cover"),
            description = json.optString("desc"),
            remarks = json.optString("remarks"),
            tags = parseStringList(json.optJSONArray("tags")),
            episodes = episodes,
        )
    }

    suspend fun play(episodeId: String): PlayResult = withContext(Dispatchers.IO) {
        val json = getJson("/api/play?id=${enc(episodeId)}")
        val options = json.optJSONObject("quality")?.optJSONArray("options")
        // Prefer NAS-transcoded HLS. The progressive "compat" option often 503s when
        // upstream video_tab is rate-limited, while /api/tc/.../index.m3u8 stays healthy.
        var chosenUrl = json.optString("url")
        var mime = json.optString("contentType").ifBlank { "video/mp4" }
        var codec = ""
        val pick = pickPlayOption(options)
        if (pick != null) {
            chosenUrl = pick.optString("url").ifBlank { chosenUrl }
            codec = pick.optString("codec")
            mime = when {
                pick.optBoolean("hls") || chosenUrl.contains(".m3u8") ->
                    "application/vnd.apple.mpegurl"
                codec == "h264" -> "video/mp4"
                else -> mime
            }
        }
        if (chosenUrl.isBlank()) error("NAS play returned empty url")
        PlayResult(
            url = absoluteUrl(chosenUrl),
            mimeType = mime,
            headers = emptyMap(),
            channel = "nas",
            codec = codec,
        )
    }

    /**
     * Score quality options for Android TV / Media3:
     * 1) server-transcoded HLS (reliable)
     * 2) lower height first (360p/480p) for emulator & older boxes
     * 3) progressive compat only as last resort (often UPSTREAM_EMPTY / 503)
     */
    private fun pickPlayOption(options: JSONArray?): JSONObject? {
        if (options == null || options.length() == 0) return null
        var best: JSONObject? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until options.length()) {
            val opt = options.optJSONObject(i) ?: continue
            val url = opt.optString("url")
            if (url.isBlank()) continue
            val hls = opt.optBoolean("hls") || url.contains(".m3u8")
            val transcoded = opt.optBoolean("transcode")
            val height = opt.optInt("height", 0).let { if (it <= 0) 720 else it }
            val key = opt.optString("key")
            val progressiveCompat = key == "compat" || (!hls && opt.optString("codec") == "h264")
            var score = 0
            when {
                hls && transcoded -> score += 1_000
                hls -> score += 700
                progressiveCompat -> score += 100 // last resort
                else -> score += 200
            }
            // Prefer 360–540p; penalize very high bitrates on TV emulator.
            score += when {
                height in 360..540 -> 50
                height in 541..720 -> 30
                height > 720 -> 10
                else -> 20
            }
            score -= height / 10
            if (score > bestScore) {
                bestScore = score
                best = opt
            }
        }
        return best ?: options.optJSONObject(0)
    }

    fun absoluteUrl(pathOrUrl: String): String {
        val v = pathOrUrl.trim()
        if (v.startsWith("http://") || v.startsWith("https://")) return v
        return if (v.startsWith("/")) "$root$v" else "$root/$v"
    }

    private fun getJson(path: String): JSONObject {
        val req = Request.Builder()
            .url("$root$path")
            .header("Accept", "application/json")
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("NAS HTTP ${resp.code}: $path")
            JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
        }
    }

    private fun parseClasses(arr: JSONArray?): List<CategoryDef> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").ifBlank { o.optString("type_id") }
            val name = o.optString("name").ifBlank { o.optString("type_name") }
            if (id.isBlank() || name.isBlank()) null else CategoryDef(id, name)
        }
    }

    private fun parseItems(arr: JSONArray?): List<VodItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.opt("id")?.toString()?.trim().orEmpty()
            if (id.isBlank() || id == "null") return@mapNotNull null
            VodItem(
                id = id,
                title = o.optString("title"),
                cover = o.optString("cover"),
                remarks = o.optString("remarks"),
                tags = parseStringList(o.optJSONArray("tags")),
                description = o.optString("desc"),
                score = o.optDouble("score", 0.0),
                heat = o.optString("heat"),
            )
        }
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optString(i).takeIf { it.isNotBlank() }
        }
    }

    private fun dedupe(items: List<VodItem>): List<VodItem> {
        val seen = LinkedHashSet<String>()
        return items.filter { seen.add(it.id) }
    }

    private fun enc(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    data class HomePage(
        val classes: List<CategoryDef>,
        val items: List<VodItem>,
        val page: Int,
        val hasMore: Boolean,
    )
}
