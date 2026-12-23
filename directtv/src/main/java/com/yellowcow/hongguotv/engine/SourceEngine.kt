package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.CategoryDef
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PagedItems
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult
import com.yellowcow.hongguotv.model.SeriesDetail

interface SourceEngine {
    val id: String
    val displayName: String

    fun categories(): List<CategoryDef>

    suspend fun home(page: Int = 1): EngineOutcome<PagedItems>

    suspend fun category(categoryId: String, page: Int = 1): EngineOutcome<PagedItems>

    suspend fun search(keyword: String, page: Int = 1): EngineOutcome<PagedItems>

    suspend fun detail(seriesId: String): EngineOutcome<SeriesDetail>

    suspend fun play(request: PlayRequest): EngineOutcome<PlayResult>
}
