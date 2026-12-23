package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.*

class EnginePipeline(private val webPlay: suspend (String) -> EngineOutcome<PlayResult>) {
    suspend fun resolve(request: PlayRequest) = webPlay(request.episodeId)
}
