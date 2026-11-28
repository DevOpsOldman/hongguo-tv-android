package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EngineError
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail

/**
 * Prefer NAS hongguo-web (same classes as the NAS webpage), then direct site, then demo.
 */
class EngineRegistry(
    val nas: NasHongguoEngine? = null,
    val builtin: BuiltinHongguoEngine = BuiltinHongguoEngine(),
    val demo: DemoEngine = DemoEngine(),
) {
    var useDemoFallback: Boolean = false
        private set

    fun categories(): List<CategoryDef> =
        nas?.categories()?.ifEmpty { null } ?: builtin.categories()

    suspend fun home(page: Int): EngineOutcome<PagedItems> =
        catalogFallback(page) { nas?.home(page) }

    suspend fun category(categoryId: String, page: Int): EngineOutcome<PagedItems> =
        catalogFallback(page, categoryId) { nas?.category(categoryId, page) }

    suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> {
        when (val nasResult = nas?.search(keyword, page)) {
            is EngineOutcome.Ok -> {
                useDemoFallback = false
                return nasResult
            }
            is EngineOutcome.Err, null -> Unit
        }
        when (val site = builtin.search(keyword, page)) {
            is EngineOutcome.Ok -> {
                useDemoFallback = false
                return site
            }
            is EngineOutcome.Err -> Unit
        }
        useDemoFallback = true
        return demo.search(keyword, page)
    }

    suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> {
        when (val nasResult = nas?.detail(seriesId)) {
            is EngineOutcome.Ok -> return nasResult
            is EngineOutcome.Err, null -> Unit
        }
        if (seriesId.all { it.isDigit() }) {
            return when (val result = builtin.detail(seriesId)) {
                is EngineOutcome.Ok -> result
                is EngineOutcome.Err -> if (useDemoFallback) demo.detail(seriesId) else result
            }
        }
        return demo.detail(seriesId)
    }

    suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> {
        when (val nasResult = nas?.play(request)) {
            is EngineOutcome.Ok -> return nasResult
            is EngineOutcome.Err, null -> Unit
        }
        if (request.seriesId.all { it.isDigit() } || request.episodeId.startsWith("v1_")) {
            return when (val result = builtin.play(request)) {
                is EngineOutcome.Ok -> result
                is EngineOutcome.Err -> if (useDemoFallback) demo.play(request) else result
            }
        }
        return demo.play(request)
    }

    private suspend fun catalogFallback(
        page: Int,
        categoryId: String? = null,
        primary: suspend () -> EngineOutcome<PagedItems>?,
    ): EngineOutcome<PagedItems> {
        when (val nasResult = primary()) {
            is EngineOutcome.Ok -> {
                useDemoFallback = false
                return nasResult
            }
            is EngineOutcome.Err, null -> Unit
        }
        val site = if (categoryId != null) {
            builtin.category(categoryId, page)
        } else {
            builtin.home(page)
        }
        if (site is EngineOutcome.Ok) {
            useDemoFallback = false
            return site
        }
        useDemoFallback = true
        return if (categoryId != null) demo.category(categoryId, page) else demo.home(page)
    }

    fun resetFallback() {
        useDemoFallback = false
    }

    fun lastFallbackReason(): EngineError? =
        if (useDemoFallback) {
            EngineError("DEMO_FALLBACK", "上游不可用，已启用演示数据", "registry", retryable = false)
        } else {
            null
        }
}
