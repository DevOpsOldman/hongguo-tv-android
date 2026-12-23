package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EngineError
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.model.VodItem
import com.yellowcow.hongguotv.net.HongguoApiClient

/**
 * Direct hongguoduanju.com fallback when NAS is unreachable.
 * Category ids/names stay aligned with NAS `/api/home` classes.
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

    private enum class Kind { PATH, RANK, QUERY }

    private data class CatSpec(val id: String, val name: String, val kind: Kind, val value: String)

    private val specs = listOf(
        CatSpec("short", "短剧", Kind.QUERY, "tab=1&sort_type=1"),
        CatSpec("human", "真人剧", Kind.PATH, "real-drama"),
        CatSpec("comic", "漫剧", Kind.PATH, "comic-drama"),
        CatSpec("ai", "AI剧", Kind.PATH, "ai-drama"),
        CatSpec("rank_hot", "红果热播榜", Kind.RANK, "hot-drama"),
        CatSpec("rank_human", "真人剧热播榜", Kind.RANK, "hot-real-drama"),
        CatSpec("rank_comic", "漫剧热播榜", Kind.RANK, "hot-comic-drama"),
        CatSpec("rank_ai", "AI剧热播榜", Kind.RANK, "hot-ai-drama"),
    )

    private val categories = specs.map { CategoryDef(it.id, it.name) }

    override fun categories(): List<CategoryDef> = categories

    override suspend fun home(page: Int): EngineOutcome<PagedItems> =
        category("short", page)

    override suspend fun category(categoryId: String, page: Int): EngineOutcome<PagedItems> {
        val spec = specs.find { it.id == categoryId }
            ?: return EngineOutcome.Err(
                EngineError("BAD_CATEGORY", "未知分类: $categoryId", "catalog", retryable = false),
            )
        return try {
            when (spec.kind) {
                Kind.RANK -> {
                    val items = dedupe(api.rankPage(spec.value, page))
                    EngineOutcome.Ok(
                        PagedItems(items = items, page = page, hasMore = items.size >= 20, channel = "rank"),
                    )
                }
                Kind.PATH -> {
                    val data = api.categoryPathPage(spec.value, page)
                    val items = dedupe(api.parseCategoryItems(data))
                    val totalPages = api.pageCount(data)
                    EngineOutcome.Ok(
                        PagedItems(
                            items = items,
                            page = page,
                            hasMore = if (totalPages > 0) page < totalPages else items.size >= 20,
                            channel = "web-path",
                        ),
                    )
                }
                Kind.QUERY -> {
                    val data = api.categoryPage(spec.value, page)
                    val items = dedupe(api.parseCategoryItems(data))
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
                EngineError("CATEGORY_FAILED", e.message ?: "分类加载失败", "catalog", retryable = true),
            )
        }
    }

    override suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> = try {
        val result = api.websiteSearch(keyword, page)
        EngineOutcome.Ok(
            PagedItems(
                items = dedupe(result.items),
                page = result.page,
                hasMore = result.hasMore,
                channel = "web-search",
            ),
        )
    } catch (e: Exception) {
        EngineOutcome.Err(
            EngineError("SEARCH_FAILED", e.message ?: "搜索失败", "search", retryable = true),
        )
    }

    override suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> {
        if (!seriesId.all { it.isDigit() }) {
            return EngineOutcome.Err(EngineError("BAD_INPUT", "剧集 id 无效", "detail"))
        }
        return try {
            val payload = api.seriesDetail(seriesId)
            if (payload.episodes.isEmpty()) {
                return EngineOutcome.Err(
                    EngineError("EPISODES_LIMITED", "官网详情分集为空", "detail", retryable = false),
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
                EngineError("DETAIL_FAILED", e.message ?: "详情加载失败", "detail", retryable = true),
            )
        }
    }

    override suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> =
        pipeline.resolve(request)

    private fun dedupe(items: List<VodItem>): List<VodItem> {
        val seen = LinkedHashSet<String>()
        return items.filter { seen.add(it.id) }
    }
}
