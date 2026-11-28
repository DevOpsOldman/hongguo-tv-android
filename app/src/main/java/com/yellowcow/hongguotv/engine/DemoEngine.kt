package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.EpisodeItem
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.model.VodItem

/**
 * Offline-navigable sample catalog when upstream APIs are unavailable.
 */
class DemoEngine : SourceEngine {
    override val id: String = "demo"
    override val displayName: String = "演示数据"

    private val catalog = listOf(
        VodItem(
            "demo1", "霸道总裁爱上我",
            cover = "https://picsum.photos/seed/hg1/400/600",
            remarks = "全80集", tags = listOf("甜宠", "都市"),
        ),
        VodItem(
            "demo2", "重生之逆袭人生",
            cover = "https://picsum.photos/seed/hg2/400/600",
            remarks = "全60集", tags = listOf("重生", "逆袭"),
        ),
        VodItem(
            "demo3", "穿越古代当皇后",
            cover = "https://picsum.photos/seed/hg3/400/600",
            remarks = "全45集", tags = listOf("古言", "宫斗"),
        ),
        VodItem(
            "demo4", "漫剧·修仙日常",
            cover = "https://picsum.photos/seed/hg4/400/600",
            remarks = "更新中", tags = listOf("漫剧", "仙侠"),
        ),
    )

    override fun categories(): List<CategoryDef> = listOf(
        CategoryDef("short", "短剧"),
        CategoryDef("human", "真人剧"),
        CategoryDef("comic", "漫剧"),
        CategoryDef("ai", "AI剧"),
        CategoryDef("rank_hot", "红果热播榜"),
        CategoryDef("rank_human", "真人剧热播榜"),
        CategoryDef("rank_comic", "漫剧热播榜"),
        CategoryDef("rank_ai", "AI剧热播榜"),
    )

    override suspend fun home(page: Int): EngineOutcome<PagedItems> =
        EngineOutcome.Ok(PagedItems(catalog, page, hasMore = false, channel = "demo"))

    override suspend fun category(categoryId: String, page: Int): EngineOutcome<PagedItems> =
        home(page)

    override suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> {
        val hits = catalog.filter { it.title.contains(keyword, ignoreCase = true) }
        return EngineOutcome.Ok(PagedItems(hits.ifEmpty { catalog }, page, channel = "demo"))
    }

    override suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> {
        val item = catalog.find { it.id == seriesId } ?: catalog.first()
        val episodes = (1..12).map { i ->
            EpisodeItem(id = "${item.id}_ep$i", name = "第 $i 集", index = i)
        }
        return EngineOutcome.Ok(
            SeriesDetail(
                id = item.id,
                title = item.title,
                cover = item.cover,
                description = "演示剧集简介：${item.title}",
                remarks = item.remarks,
                tags = item.tags,
                episodes = episodes,
            ),
        )
    }

    override suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> {
        // Big Buck Bunny — public sample MP4 for UI/player smoke test
        return EngineOutcome.Ok(
            PlayResult(
                url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                mimeType = "video/mp4",
                channel = "demo",
                codec = "h264",
            ),
        )
    }
}