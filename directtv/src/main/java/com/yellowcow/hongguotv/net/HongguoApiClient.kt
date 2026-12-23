package com.yellowcow.hongguotv.net

import com.yellowcow.hongguotv.model.EpisodeItem
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Direct device-side client mirroring hongguo-web vendor APIs (hongguoduanju.com).
 * App-signed search/category/playback fallbacks are intentionally not implemented here.
 */
class HongguoApiClient(
    private val client: OkHttpClient = defaultClient(),
) {
    companion object {
        const val SITE = "https://hongguoduanju.com"
        private const val WEB_SEARCH_API = "$SITE/api/search/result"
        private const val WEB_PLAY_API = "$SITE/api/video/protected/fallback-play-info"
        private const val VIDEO_UA =
            "com.phoenix.read/71332 (Linux; U; Android 16; zh_CN; 25053RT47C; Build/BP2A.250605.031.A3)"
        private const val RANK_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val WEB_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val RANK_ROUTES = setOf("hot-drama", "hot-real-drama", "hot-comic-drama", "hot-ai-drama")

        fun defaultClient() = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun categoryPage(query: String, page: Int): JSONObject = withContext(Dispatchers.IO) {
        val params = parseQuery(query).apply {
            if (page > 1) put("page", page.toString())
        }
        val url = "$SITE/category?${params.toQueryString()}"
        routerData(url)
    }

    /** Website path categories: /category/real-drama, /category/comic-drama, /category/ai-drama */
    suspend fun categoryPathPage(path: String, page: Int): JSONObject = withContext(Dispatchers.IO) {
        val clean = path.trim().trim('/')
        require(clean.matches(Regex("^[a-z0-9\\-/]+$"))) { "Unsupported category path" }
        val url = if (page > 1) {
            "$SITE/category/$clean?page=$page"
        } else {
            "$SITE/category/$clean"
        }
        routerData(url)
    }

    suspend fun rankPage(route: String, page: Int = 1): List<VodItem> = withContext(Dispatchers.IO) {
        require(route in RANK_ROUTES) { "Unsupported rank route" }
        val suffix = if (page > 1) "?page=$page" else ""
        val html = getText("$SITE/rank/$route$suffix", RANK_UA)
        val payload = rankData(html)
        val rankList = payload.optJSONArray("rankList") ?: JSONArray()
        (0 until rankList.length()).mapNotNull { i ->
            rankItemToVod(rankList.optJSONObject(i) ?: return@mapNotNull null)
        }
    }

    suspend fun websiteSearch(keyword: String, page: Int): SearchPage = withContext(Dispatchers.IO) {
        // Keep grapheme-ish length close to web's 30-char cap (BMP-oriented).
        val word = keyword.take(30)
        if (word.isBlank()) return@withContext SearchPage(emptyList(), page, false, 0)
        // IMPORTANT: put raw values here — toQueryString() already URL-encodes once.
        // Pre-encoding caused double-encoding (闪婚 → %25E9…), and the site then
        // returned unrelated hits that did not match the official web search page.
        val params = linkedMapOf("query" to word)
        if (page > 1) params["page"] = page.toString()
        val req = Request.Builder()
            .url("$WEB_SEARCH_API?${params.toQueryString()}")
            .header("User-Agent", RANK_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "$SITE/search/${encode(word)}")
            .build()
        val body = client.newCall(req).execute().use { resp ->
            if (resp.code == 403) error("官网搜索被风控（403）")
            if (!resp.isSuccessful) error("官网搜索 HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val json = JSONObject(body)
        val list = json.optJSONArray("searchList") ?: JSONArray()
        val items = (0 until list.length()).mapNotNull { i ->
            itemToVod(list.optJSONObject(i))
        }
        SearchPage(
            items = items,
            page = json.optInt("pageNum", page),
            hasMore = json.optBoolean("hasMore", false),
            total = json.optInt("totalCount", items.size),
        )
    }

    suspend fun seriesDetail(seriesId: String): SeriesPayload = withContext(Dispatchers.IO) {
        val data = routerData("$SITE/detail?series_id=${encode(seriesId)}")
        val detail = data
            .optJSONObject("loaderData")
            ?.optJSONObject("detail_page")
            ?.optJSONObject("seriesDetail")
            ?: error("详情数据结构已变化")
        val title = detail.optString("series_name").ifBlank { detail.optString("series_title") }
        val cover = cleanUrl(detail.optString("series_cover"))
        val intro = detail.optString("series_intro")
        val badge = detail.optString("episode_right_text")
        val vidList = detail.optJSONArray("vid_list") ?: JSONArray()
        val episodes = mutableListOf<EpisodeItem>()
        for (i in 0 until vidList.length()) {
            // Official site now returns string ids; older shape used objects.
            val raw = vidList.opt(i)
            val id: String
            val name: String
            when (raw) {
                is String -> {
                    id = raw
                    name = "第 ${i + 1} 集"
                }
                is JSONObject -> {
                    id = raw.optString("vid").ifBlank { raw.optString("video_id") }
                    name = raw.optString("title").ifBlank { "第 ${i + 1} 集" }
                }
                else -> continue
            }
            if (id.isBlank()) continue
            episodes += EpisodeItem(id = id, name = name, index = i)
        }
        SeriesPayload(
            id = seriesId,
            title = title,
            cover = cover,
            description = intro,
            remarks = badge.ifBlank { if (episodes.isNotEmpty()) "全${episodes.size}集" else "" },
            episodes = episodes,
        )
    }

    suspend fun webPlayStream(episodeId: String): PlayResult = withContext(Dispatchers.IO) {
        val json = """{"item_id":"${escapeJson(episodeId)}"}"""
        val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(WEB_PLAY_API)
            .post(body)
            .header("User-Agent", WEB_UA)
            .header("Content-Type", "application/json")
            .header("Referer", "$SITE/")
            .header("Origin", SITE)
            .build()
        val text = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("web 播放接口 HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val parsed = JSONObject(text)
        val url = cleanUrl(parsed.optString("main_url"))
        if (!url.startsWith("http")) error("web 播放接口未返回地址")
        PlayResult(
            url = url,
            mimeType = "video/mp4",
            headers = mapOf(
                "User-Agent" to WEB_UA,
                "Referer" to "$SITE/",
            ),
            channel = "web",
            codec = "h264",
        )
    }

    // ---- router / rank parsing (ported from vendor hongguo.cjs) ----

    private fun routerData(url: String): JSONObject {
        val html = getText(url, VIDEO_UA)
        return extractAssignedJson(html)
    }

    private fun getText(url: String, userAgent: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}: $url")
            resp.body?.string().orEmpty()
        }
    }

    private fun extractAssignedJson(source: String, marker: String = "_ROUTER_DATA"): JSONObject {
        val start = source.indexOf(marker)
        if (start < 0) error("页面没有路由数据")
        val first = source.indexOf('{', start)
        if (first < 0) error("路由数据格式错误")
        var depth = 0
        var quote = false
        var escaped = false
        for (i in first until source.length) {
            val ch = source[i]
            if (quote) {
                if (escaped) escaped = false
                else if (ch == '\\') escaped = true
                else if (ch == '"') quote = false
                continue
            }
            when (ch) {
                '"' -> quote = true
                '{', '[' -> depth++
                '}', ']' -> {
                    depth--
                    if (depth == 0) {
                        return JSONObject(source.substring(first, i + 1))
                    }
                }
            }
        }
        error("路由数据不完整")
    }

    private fun rankData(html: String): JSONObject {
        try {
            val payload = unwrapRankPayload(extractAssignedJson(html))
            if (payload != null) return payload
        } catch (_: Exception) {
            // fall through
        }
        val re = Regex("""data-fn-args=(?:"([^"]+)"|'([^']+)')""")
        for (match in re.findAll(html)) {
            val raw = match.groupValues[1].ifBlank { match.groupValues[2] }
            val decoded = decodeHtml(raw)
            val parsed = tryParseJson(decoded) ?: continue
            val payload = unwrapRankPayload(parsed)
            if (payload != null) return payload
        }
        error("榜单页面没有数据")
    }

    private fun unwrapRankPayload(value: JSONObject): JSONObject? {
        val found = findRankPayload(value) ?: return null
        val inner = found.optJSONObject("content")
        return if (inner != null && inner.has("rankList")) inner else found
    }

    private fun findRankPayload(value: Any?, depth: Int = 0): JSONObject? {
        if (depth > 6 || value == null) return null
        when (value) {
            is JSONObject -> {
                if (value.has("rankList")) return value
                val keys = value.keys()
                while (keys.hasNext()) {
                    val found = findRankPayload(value.opt(keys.next()), depth + 1)
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    val found = findRankPayload(value.opt(i), depth + 1)
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun itemToVod(item: JSONObject?): VodItem? {
        if (item == null) return null
        val source = item.optJSONObject("video_data") ?: item
        val id = source.optString("series_id").ifBlank { item.optString("series_id") }
        if (id.isBlank() || !id.all { it.isDigit() }) return null
        val title = source.optString("series_name")
            .ifBlank { source.optString("series_title") }
            .ifBlank { item.optString("name") }
        if (title.isBlank()) return null
        val count = source.optInt("episode_cnt", 0)
        val remarks = source.optString("episode_right_text").ifBlank {
            if (count > 0) "全${count}集" else ""
        }
        val tags = tagsOf(source)
        return VodItem(
            id = id,
            title = title,
            cover = cleanUrl(source.optString("series_cover")),
            remarks = remarks,
            tags = tags,
            description = source.optString("series_intro"),
        )
    }

    private fun rankItemToVod(item: JSONObject): VodItem? {
        val mapped = JSONObject().apply {
            put("series_id", item.optString("seriesId").ifBlank { item.optString("series_id") })
            put("series_name", item.optString("title"))
            put("series_cover", item.optString("cover"))
            put("series_intro", item.optString("description"))
            put("episode_cnt", item.optInt("episodeCount", 0))
        }
        return itemToVod(mapped)
    }

    private fun tagsOf(source: JSONObject): List<String> {
        val arr = source.optJSONArray("category_list") ?: source.optJSONArray("tags")
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val el = arr.opt(i)
            when (el) {
                is String -> el
                is JSONObject -> el.optString("name")
                else -> null
            }
        }.filter { it.isNotBlank() }
    }

    private fun categoryRows(data: JSONObject): JSONArray {
        val loader = data.optJSONObject("loaderData") ?: return JSONArray()
        val page = loader.optJSONObject("category_page")
            ?: loader.optJSONObject("category_$")
            ?: return JSONArray()
        return page.optJSONArray("recommendList")
            ?: page.optJSONObject("categoryData")?.optJSONArray("recommendList")
            ?: JSONArray()
    }

    fun parseCategoryItems(data: JSONObject): List<VodItem> {
        val rows = categoryRows(data)
        return (0 until rows.length()).mapNotNull { i -> itemToVod(rows.optJSONObject(i)) }
    }

    fun pageCount(data: JSONObject): Int {
        val loader = data.optJSONObject("loaderData") ?: return 0
        val page = loader.optJSONObject("category_page") ?: loader.optJSONObject("category_$")
        return page?.optJSONObject("pagination")?.optInt("totalPages", 0) ?: 0
    }

    private fun cleanUrl(value: String): String =
        value.trim()
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("&amp;", "&")

    private fun decodeHtml(value: String): String =
        value
            .replace("&quot;", "\"")
            .replace("&#x2F;", "/")
            .replace("&#47;", "/")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")

    private fun tryParseJson(text: String): JSONObject? = try {
        var current: Any = JSONObject(text)
        if (current is String) current = JSONObject(current as String)
        when (current) {
            is JSONObject -> current
            else -> null
        }
    } catch (_: Exception) {
        null
    }

    private fun parseQuery(query: String): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        query.split("&").forEach { part ->
            if (part.isBlank()) return@forEach
            val idx = part.indexOf('=')
            if (idx < 0) map[part] = ""
            else map[part.substring(0, idx)] = part.substring(idx + 1)
        }
        return map
    }

    private fun LinkedHashMap<String, String>.toQueryString(): String =
        entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    data class SearchPage(
        val items: List<VodItem>,
        val page: Int,
        val hasMore: Boolean,
        val total: Int,
    )

    data class SeriesPayload(
        val id: String,
        val title: String,
        val cover: String,
        val description: String,
        val remarks: String,
        val episodes: List<EpisodeItem>,
    )
}
