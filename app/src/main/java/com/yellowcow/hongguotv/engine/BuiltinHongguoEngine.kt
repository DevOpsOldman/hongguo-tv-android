package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EngineError
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.net.HongguoApiClient

/**
 * Built-in engine: talks to hongguoduanju.com directly from the device (no NAS / RuoYi).
 */
class BuiltinHongguoEngine(
    private val api: HongguoApiClient = HongguoApiClient(),
) : SourceEngine {
    override val id: String = "hongguo"
    override val displayName: String = "红果内置源"

    private val pipeline = EnginePipeline(webPlay = { episodeId ->
        try {
            EngineOutcome.Ok(api.webPlayStream(episodeId))
        } catch (e: Exception) {
            EngineOutcome.Err(
                EngineError(
                    code = "WEB_PLAY_FAILED",
                    message = e.message ?: "web 播放失败",
                    stage = "web",
                    retryable = true,
                ),
            )
        }
    })

    private val categories = listOf(
        CategoryDef("short", "短剧"),
        CategoryDef("human", "真人剧"),
        CategoryDef("comic", "漫剧"),
        CategoryDef("rank_hot", "热播榜"),
    )

    private val categoryQuery = mapOf(
        "short" to "tab=1&sort_type=1",
        "human" to "rank=hot-real-drama",
        "comic" to "rank=hot-comic-drama",
    )

    private val rankRoute = mapOf(
        "rank_hot" to "hot-drama",
        "human" to "hot-real-drama",
        "comic" to "hot-comic-drama",
    )

    override fun categories(): List<CategoryDef> = categories

    override suspend fun home(page: Int): EngineOutcome<PagedItems> =
        category("short", page)

    override suspend fun category(categoryId: String, page: Int): EngineOutcome<PagedItems> {
        return try {
            when (categoryId) {
                "rank_hot", "human", "comic" -> {
                    val route = rankRoute[categoryId] ?: "hot-drama"
                    val items = api.rankPage(route, page)
                    EngineOutcome.Ok(
                        PagedItems(
                            items = items,
                            page = page,
                            hasMore = items.size >= 20,
                            channel = "rank",
                        ),
                    )
                }
                else -> {
                    val query = categoryQuery[categoryId] ?: categoryQuery["short"]!!
                    val data = api.categoryPage(query, page)
                    val items = api.parseCategoryItems(data)
                    val totalPages = api.pageCount(data)
                    EngineOutcome.Ok(
                        PagedItems(
                            items = items,
                            page = page,
                            hasMore = if (totalPages > 0) page < totalPages else items.size >= 20,
                            channel = "web",
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            EngineOutcome.Err(
                EngineError(
                    code = "CATEGORY_FAILED",
                    message = e.message ?: "分类加载失败",
                    stage = "catalog",
                    retryable = true,
                ),
            )
        }
    }

    override suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> {
        return try {
            val result = api.websiteSearch(keyword, page)
            EngineOutcome.Ok(
                PagedItems(
                    items = result.items,
                    page = result.page,
                    hasMore = result.hasMore,
                    channel = "web-search",
                ),
            )
        } catch (e: Exception) {
            EngineOutcome.Err(
                EngineError(
                    code = "SEARCH_FAILED",
                    message = e.message ?: "搜索失败",
                    stage = "search",
                    retryable = true,
                ),
            )
        }
    }

    override suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> {
        if (!seriesId.all { it.isDigit() }) {
            return EngineOutcome.Err(EngineError("BAD_INPUT", "剧集 id 无效", "detail"))
        }
        return try {
            val payload = api.seriesDetail(seriesId)
            if (payload.episodes.isEmpty()) {
                return EngineOutcome.Err(
                    EngineError(
                        code = "EPISODES_LIMITED",
                        message = "官网详情仅返回少量分集；完整列表需移植 App video_detail 签名接口",
                        stage = "detail",
                        retryable = false,
                    ),
                )
            }
            EngineOutcome.Ok(
                SeriesDetail(
                    id = payload.id,
                    title = payload.title,
                    cover = payload.cover,
                    description = payload.description,
                    remarks = payload.remarks,
                    tags = emptyList(),
                    episodes = payload.episodes,
                ),
            )
        } catch (e: Exception) {
            EngineOutcome.Err(
                EngineError(
                    code = "DETAIL_FAILED",
                    message = e.message ?: "详情加载失败",
                    stage = "detail",
                    retryable = true,
                ),
            )
        }
    }

    override suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> =
        pipeline.resolve(request)
}