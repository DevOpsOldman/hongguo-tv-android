package com.yellowcow.hongguotv.engine

import com.yellowcow.hongguotv.model.EngineError
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.PlayResult

/**
 * Playback resolution pipeline. Web fallback is implemented; App signing / CENC decrypt are stubs.
 */
class EnginePipeline(
    private val webPlay: suspend (String) -> EngineOutcome<PlayResult>,
) {
    suspend fun resolve(request: PlayRequest): EngineOutcome<PlayResult> {
        val web = webPlay(request.episodeId)
        if (web is EngineOutcome.Ok) {
            return web
        }

        val webErr = (web as? EngineOutcome.Err)?.error

        val signStage = signAppPlayback(request)
        if (signStage is EngineOutcome.Err) {
            return EngineOutcome.Err(
                EngineError(
                    code = "PLAYBACK_PIPELINE_INCOMPLETE",
                    message = buildString {
                        append("官网播放通道失败")
                        webErr?.let { append("：").append(it.message) }
                        append("；App 签名取址未移植（")
                        append(signStage.error.code)
                        append("）")
                    },
                    stage = "pipeline",
                    retryable = true,
                ),
            )
        }

        val decryptStage = decryptCenc(signStage as EngineOutcome.Ok)
        return decryptStage
    }

    /** Stub: V5 x-argus / x-medusa signing + multi_video_model (see hongguo-web official.mjs). */
    private fun signAppPlayback(request: PlayRequest): EngineOutcome<PlayResult> {
        return EngineOutcome.Err(
            EngineError(
                code = "SIGN_NOT_PORTED",
                message = "App 播放签名（argus/medusa/v5）尚未在 TV 端实现，episode=${request.episodeId}",
                stage = "sign",
                retryable = false,
            ),
        )
    }

    /** Stub: AES-CTR CENC sample decrypt (see vendor hongguo.cenc.patch.js). */
    private fun decryptCenc(signed: EngineOutcome.Ok<PlayResult>): EngineOutcome<PlayResult> {
        if (signed.value.codec.equals("cenc", ignoreCase = true)) {
            return EngineOutcome.Err(
                EngineError(
                    code = "CENC_NOT_PORTED",
                    message = "CENC 解密未移植，无法播放加密流",
                    stage = "decrypt",
                    retryable = false,
                ),
            )
        }
        return signed
    }
}