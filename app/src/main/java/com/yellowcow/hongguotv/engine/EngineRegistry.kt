package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.*
import kotlinx.coroutines.ensureActive
import android.content.Context
import org.json.JSONObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class EngineRegistry(context: Context, val nas: NasHongguoEngine? = null) {
    val demo = DemoEngine()
    suspend fun home(page: Int) = nas?.home(page) ?: site.home(page)

    private val site = BuiltinHongguoEngine()
    private data class Film(val item: VodItem, val streams: List<Pair<String, String>>)
    private val films by lazy {
        val defaults = context.assets.open("films.json").bufferedReader().use { parse(it.readText()) }
        val extra = runCatching {
            val file = context.getExternalFilesDir(null)?.resolve("films.json")
            if (file != null && file.length() in 1..2_000_000) parse(file.readText()) else emptyList()
        }.getOrDefault(emptyList())
        (defaults + extra).distinctBy { it.item.id }
    }

    // MacCMS JSON snapshot, first line only. Accept explicit HTTPS media, never executable rules.
    private fun parse(json: String): List<Film> {
        val rows = JSONObject(json).getJSONArray("list")
        return (0 until rows.length()).mapNotNull { n ->
            val v = rows.optJSONObject(n) ?: return@mapNotNull null
            val id = v.optString("vod_id")
            val title = v.optString("vod_name")
            if (id.isBlank() || title.isBlank()) return@mapNotNull null
            val streams = v.optString("vod_play_url").substringBefore("$$$").split("#").mapIndexedNotNull { i, raw ->
                val url = raw.substringAfter('$').trim().toHttpUrlOrNull() ?: return@mapIndexedNotNull null
                if (!url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
                    url.encodedPath.substringAfterLast('.').lowercase() !in setOf("mp4","m3u8")) return@mapIndexedNotNull null
                raw.substringBefore('$', "第 ${i+1} 集") to url.toString()
            }
            if (streams.isEmpty()) return@mapNotNull null
            Film(VodItem("film:$id", title, v.optString("vod_pic").takeIf { it.startsWith("https://") }.orEmpty(),
                v.optString("vod_remarks"), description = v.optString("vod_content")), streams)
        }
    }

    fun categories() = listOf(CategoryDef("films", "在线电影")) + (nas?.categories() ?: site.categories())
    suspend fun category(categoryId: String, page: Int) =
        if (categoryId == "films") EngineOutcome.Ok(PagedItems(if (page == 1) films.map { it.item } else emptyList(), page))
        else {
            val primary = nas?.category(categoryId, page)
            if (primary is EngineOutcome.Ok) primary else site.category(categoryId, page)
        }

    suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> {
        val local = films.map { it.item }.filter { page == 1 && it.title.contains(keyword, true) }
        if (local.isNotEmpty()) return EngineOutcome.Ok(PagedItems(local, page))
        val primary = nas?.search(keyword, page)
        if (primary is EngineOutcome.Ok && primary.value.items.isNotEmpty()) return primary
        val remote = site.search(keyword, page)
        if (page != 1 || (remote is EngineOutcome.Ok && remote.value.items.isNotEmpty())) return remote
        // A failed search is not proof of an empty catalog. Only use ordinary public listings.
        val matches = linkedMapOf<String, VodItem>()
        var received = false
        for (n in 1..3) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val result = site.category("short", n)
            if (result !is EngineOutcome.Ok || result.value.items.isEmpty()) break
            received = true
            result.value.items.filter { it.title.contains(keyword, true) }.forEach { matches[it.id] = it }
            if (!result.value.hasMore) break
        }
        if (!received) return remote
        return EngineOutcome.Ok(PagedItems(matches.values.toList(), channel = "category-search"))
    }

    suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> {
        if (seriesId.startsWith("demo")) return demo.detail(seriesId)
        if (!seriesId.startsWith("film:")) {
            val result = nas?.detail(seriesId)
            return if (result is EngineOutcome.Ok) result else site.detail(seriesId)
        }
        val film = films.find { it.item.id == seriesId } ?: return missing()
        val f = film.item
        return EngineOutcome.Ok(SeriesDetail(f.id, f.title, f.cover, f.description, f.remarks, emptyList(),
            film.streams.mapIndexed { i, stream -> EpisodeItem(i.toString(), stream.first, i) }))
    }

    private fun missing() = EngineOutcome.Err(EngineError("MISSING", "片单中已无此片或分集"))

    suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> {
        if (request.seriesId.startsWith("demo")) return demo.play(request)
        if (!request.seriesId.startsWith("film:")) {
            val result = nas?.play(request)
            return if (result is EngineOutcome.Ok) result else site.play(request)
        }
        val film = films.find { it.item.id == request.seriesId } ?: return missing()
        val url = film.streams.getOrNull(request.episodeId.toIntOrNull() ?: return missing())?.second ?: return missing()
        val hls = url.substringBefore('?').endsWith(".m3u8", true)
        return EngineOutcome.Ok(PlayResult(url, if (hls) "application/x-mpegURL" else "video/mp4"))
    }
}
