package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.EngineError
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail

/**
 * Primary builtin engine with demo fallback for browse/search when upstream fails.
 */
class EngineRegistry(
    val builtin: BuiltinHongguoEngine = BuiltinHongguoEngine(),
    val demo: DemoEngine = DemoEngine(),
) {
    var useDemoFallback: Boolean = false
        private set

    val active: SourceEngine
        get() = if (useDemoFallback) demo else builtin

    suspend fun home(page: Int): EngineOutcome<PagedItems> =
        listWithFallback { builtin.home(page) }

    suspend fun category(categoryId: String, page: Int): EngineOutcome<PagedItems> =
        listWithFallback { builtin.category(categoryId, page) }

    suspend fun search(keyword: String, page: Int): EngineOutcome<PagedItems> =
        listWithFallback { builtin.search(keyword, page) }

    suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail> {
        // Numeric ids always hit the real site; demo ids keep the offline catalog.
        if (seriesId.all { it.isDigit() }) {
            return when (val result = builtin.detail(seriesId)) {
                is EngineOutcome.Ok -> result
                is EngineOutcome.Err -> if (useDemoFallback) demo.detail(seriesId) else result
            }
        }
        return demo.detail(seriesId)
    }

    suspend fun play(request: PlayRequest): EngineOutcome<PlayResult> {
        if (request.seriesId.all { it.isDigit() } || request.episodeId.startsWith("v1_")) {
            return when (val result = builtin.play(request)) {
                is EngineOutcome.Ok -> result
                is EngineOutcome.Err -> if (useDemoFallback) demo.play(request) else result
            }
        }
        return demo.play(request)
    }

    private suspend fun listWithFallback(
        block: suspend () -> EngineOutcome<PagedItems>,
    ): EngineOutcome<PagedItems> {
        val primary = block()
        if (primary is EngineOutcome.Ok) {
            // Real upstream succeeded — clear sticky demo flag so detail/play stay on builtin.
            useDemoFallback = false
            return primary
        }
        val err = (primary as? EngineOutcome.Err)?.error
        if (err != null && err.stage in setOf("catalog", "search") && err.retryable) {
            useDemoFallback = true
            return when (err.stage) {
                "search" -> demo.search("", 1)
                else -> demo.home(1)
            }
        }
        return primary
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