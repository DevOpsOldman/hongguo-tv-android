package com.yellowcow.hongguotv.model

data class VodItem(
    val id: String,
    val title: String,
    val cover: String = "",
    val remarks: String = "",
    val tags: List<String> = emptyList(),
    val description: String = "",
    val score: Double = 0.0,
    val heat: String = "",
)

data class EpisodeItem(
    val id: String,
    val name: String,
    val index: Int,
)

data class SeriesDetail(
    val id: String,
    val title: String,
    val cover: String,
    val description: String,
    val remarks: String,
    val tags: List<String>,
    val episodes: List<EpisodeItem>,
)

data class CategoryDef(
    val id: String,
    val name: String,
)

data class PagedItems(
    val items: List<VodItem>,
    val page: Int = 1,
    val hasMore: Boolean = false,
    val channel: String = "",
)

data class PlayRequest(
    val episodeId: String,
    val seriesId: String = "",
    val quality: String = "auto",
)

data class PlayResult(
    val url: String,
    val mimeType: String = "video/mp4",
    val headers: Map<String, String> = emptyMap(),
    val channel: String = "",
    val codec: String = "",
)

/** Structured engine error for UI and pipeline stages. */
data class EngineError(
    val code: String,
    val message: String,
    val stage: String = "",
    val retryable: Boolean = false,
)

sealed class EngineOutcome<out T> {
    data class Ok<T>(val value: T) : EngineOutcome<T>()
    data class Err(val error: EngineError) : EngineOutcome<Nothing>()
}
