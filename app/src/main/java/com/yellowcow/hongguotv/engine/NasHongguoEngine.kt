package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EngineError
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.net.NasHongguoClient

/**
 * Catalog/play via NAS hongguo-web — same classes as the NAS webpage chips.
 */
class NasHongguoEngine(
    private val api: NasHongguoClient,
) : SourceEngine {
    override val id: String = "nas-hongguo"
    override val displayName: String = "NAS 红果"

    /** Fallback mirror of NAS /api/home classes if the first request has not completed. */
    private val defaultClasses = listOf(
        CategoryDef("short", "短剧"),
        CategoryDef("human", "真人剧"),
        CategoryDef("comic", "漫剧"),
        CategoryDef("ai", "AI剧"),
        CategoryDef("rank_hot", "红果热播榜"),
        CategoryDef("rank_human", "真人剧热播榜"),
        CategoryDef("rank_comic", "漫剧热播榜"),
        CategoryDef("rank_ai", "AI剧热播榜"),
    )

    @Volatile
    private var cachedClasses: List<CategoryDef> = defaultClasses

    override fun categories(): List<CategoryDef> = cachedClasses

    override suspend fun home(page: Int): EngineOutcome<PagedItems> = try {
        val home = api.home(page)
        if (home.classes.isNotEmpty()) cachedClasses = home.classes
        EngineOutcome.Ok(
            PagedItems(
                items = home.items,
                page = home.page,
                hasMore = home.hasMore,
                channel = "nas-home",
            ),
        )
    } catch (e: Exception) {
        EngineOutcome.Err(
            EngineError("NAS_HOME_FAILED", e.message ?: "NAS 首页失败", "catalog", retryable = true),
        )
    }

    override suspend fun category(categoryId: String, page: Int): EngineOutcome<PagedItems> = try {
        // Refresh class names from NAS when possible (first page).
        if (page == 1) {
            runCatching {
                val home = api.home(1)
                if (home.classes.isNotEmpty()) cachedClasses = home.classes
            }
        }
        EngineOutcome.Ok(api.category(categoryId, page))
    } catch (e: Exception) {
        EngineOutcome.Err(
            EngineError("NAS_CATEGORY_FAILED", e.message ?: "NAS 分类失败", "catalog", retryable = true),
        )
    }

    override suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> = try {
        EngineOutcome.Ok(api.search(keyword, page))
    } catch (e: Exception) {
        EngineOutcome.Err(
            EngineError("NAS_SEARCH_FAILED", e.message ?: "NAS 搜索失败", "search", retryable = true),
        )
    }

    override suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> = try {
        val detail = api.detail(seriesId)
        if (detail.episodes.isEmpty()) {
            EngineOutcome.Err(
                EngineError("NAS_DETAIL_EMPTY", "NAS 未返回分集", "detail", retryable = true),
            )
        } else {
            EngineOutcome.Ok(detail)
        }
    } catch (e: Exception) {
        EngineOutcome.Err(
            EngineError("NAS_DETAIL_FAILED", e.message ?: "NAS 详情失败", "detail", retryable = true),
        )
    }

    override suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> = try {
        EngineOutcome.Ok(api.play(request.episodeId))
    } catch (e: Exception) {
        EngineOutcome.Err(
            EngineError("NAS_PLAY_FAILED", e.message ?: "NAS 播放失败", "play", retryable = true),
        )
    }
}
