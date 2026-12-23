package com.yellowcow.hongguotv.ui.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import com.yellowcow.hongguotv.HongguoTvApp
import com.yellowcow.hongguotv.R
import com.yellowcow.hongguotv.databinding.ActivityPlaybackBinding
import com.yellowcow.hongguotv.model.EngineOutcome
import com.yellowcow.hongguotv.model.EpisodeItem
import com.yellowcow.hongguotv.model.PlayRequest
import com.yellowcow.hongguotv.model.SeriesDetail
import com.yellowcow.hongguotv.net.HongguoApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

class PlaybackActivity : AppCompatActivity() {
    private lateinit var binding: ActivityPlaybackBinding
    private var player: ExoPlayer? = null
    private var seriesId: String = ""
    private var seriesTitle: String = ""
    private var episodes: List<EpisodeItem> = emptyList()
    private var currentIndex: Int = 0
    private var detail: SeriesDetail? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlaybackBinding.inflate(layoutInflater)
        setContentView(binding.root)

        seriesId = intent.getStringExtra(EXTRA_SERIES_ID).orEmpty()
        seriesTitle = intent.getStringExtra(EXTRA_SERIES_TITLE).orEmpty()
        currentIndex = intent.getIntExtra(EXTRA_EPISODE_INDEX, 0)
        episodes = intent.getParcelableArrayListExtra<EpisodeParcelable>(EXTRA_EPISODES)
            ?.map { it.toEpisode() }
            ?: emptyList()

        // TV remote Back: hide controller first, then close player only.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (binding.playerView.isControllerFullyVisible) {
                        binding.playerView.hideController()
                        return
                    }
                    // Finish player → return toward poster wall (Detail may also be gone on some
                    // TV stacks; MainActivity absorbs a stray Back and reloads shelves).
                    finish()
                }
            },
        )

        val app = application as HongguoTvApp
        lifecycleScope.launch {
            detail = when (val d = withContext(Dispatchers.IO) { app.engines.detail(seriesId) }) {
                is EngineOutcome.Ok -> d.value
                else -> null
            }
            if (episodes.isEmpty()) {
                episodes = detail?.episodes.orEmpty()
            }
            initPlayer()
            playCurrent()
        }
    }

    private fun initPlayer() {
        val httpClient = OkHttpClient.Builder().build()
        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
        player = ExoPlayer.Builder(this, androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
            .also { exo ->
                binding.playerView.player = exo
                exo.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) playNextEpisode()
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        android.util.Log.e("HongguoPlay", "ExoPlayer error ${error.errorCodeName}: ${error.message}", error)
                        Toast.makeText(this@PlaybackActivity, error.message ?: "播放错误", Toast.LENGTH_LONG).show()
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        android.util.Log.i("HongguoPlay", "isPlaying=$isPlaying pos=${exo.currentPosition}")
                    }
                })
            }
    }

    private var activeId = ""
    private var resumeMs = 0L
    private var loadingJob: kotlinx.coroutines.Job? = null

    private fun playCurrent() {
        loadingJob?.cancel()
        player?.stop()
        activeId = ""
        val ep = episodes.getOrNull(currentIndex) ?: return
        showOverlay("${seriesTitle} · ${ep.name}")
        val app = application as HongguoTvApp
        loadingJob = lifecycleScope.launch {
            val last = app.library.progress(seriesId)
            resumeMs = last?.takeIf { it.episodeId == ep.id && it.durationMs - it.positionMs > 2000 }?.positionMs ?: 0L
            val result = withContext(Dispatchers.IO) {
                app.engines.play(PlayRequest(episodeId = ep.id, seriesId = seriesId))
            }
            when (result) {
                is EngineOutcome.Ok -> {
                    android.util.Log.i(
                        "HongguoPlay",
                        "play ok mime=${result.value.mimeType} codec=${result.value.codec}",
                    )
                    startPlayback(result.value.url, result.value.mimeType, result.value.headers)
                }
                is EngineOutcome.Err -> {
                    android.util.Log.e("HongguoPlay", "play err ${result.error.code}: ${result.error.message}")
                    Toast.makeText(
                        this@PlaybackActivity,
                        getString(R.string.error_playback_stub, result.error.message),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    private fun startPlayback(url: String, mimeType: String, headers: Map<String, String>) {
        val isHls = url.contains(".m3u8", ignoreCase = true) ||
            mimeType.contains("mpegurl", ignoreCase = true) ||
            mimeType.contains("m3u8", ignoreCase = true)
        val resolvedMime = when {
            mimeType.isNotBlank() -> mimeType
            isHls -> MimeTypes.APPLICATION_M3U8
            else -> MimeTypes.VIDEO_MP4
        }
        val item = MediaItem.Builder()
            .setUri(url)
            .setMimeType(resolvedMime)
            .build()
        val client = HongguoApiClient.defaultClient().newBuilder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                headers.forEach { (k, v) -> req.header(k, v) }
                chain.proceed(req.build())
            }
            .build()
        val dataSource = OkHttpDataSource.Factory(client)
        // Force HlsMediaSource for NAS /api/tc/.../index.m3u8 — DefaultMediaSourceFactory
        // was falling through to ProgressiveMediaPeriod and failing to parse the playlist.
        val mediaSource: MediaSource = if (isHls) {
            HlsMediaSource.Factory(dataSource).createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(dataSource).createMediaSource(item)
        }
        android.util.Log.i("HongguoPlay", "startPlayback hls=$isHls mime=$resolvedMime")
        activeId = episodes[currentIndex].id
        player?.setMediaSource(mediaSource, resumeMs)
        player?.prepare()
        player?.playWhenReady = true
    }

    private fun playNextEpisode() {
        if (currentIndex + 1 >= episodes.size) return
        currentIndex += 1
        Toast.makeText(this, R.string.player_auto_next, Toast.LENGTH_SHORT).show()
        playCurrent()
    }

    private fun playPrevEpisode() {
        if (currentIndex <= 0) return
        currentIndex -= 1
        playCurrent()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
            if (event.action == KeyEvent.ACTION_DOWN) onKeyDown(event.keyCode, event)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return super.onKeyDown(keyCode, event)
        }
        binding.playerView.showController()
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                val p = player ?: return true
                if (p.isPlaying) p.pause() else p.play()
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> {
                playNextEpisode(); true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                playPrevEpisode(); true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                player?.let { it.seekTo((it.currentPosition + 10_000).coerceAtMost(it.duration.coerceAtLeast(0))) }
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                player?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun showOverlay(text: String) {
        binding.overlayText.visibility = View.VISIBLE
        binding.overlayText.text = text
        binding.overlayText.postDelayed({
            binding.overlayText.visibility = View.GONE
        }, 3000)
    }

    override fun onPause() {
        super.onPause()
        saveProgress()
        player?.pause()
    }

    private fun saveProgress() {
        val d = detail ?: return
        val ep = episodes.getOrNull(currentIndex) ?: return
        val p = player ?: return
        val app = application as HongguoTvApp
        val position = p.currentPosition
        val duration = p.duration
        if (ep.id != activeId || position <= 0 || duration <= 0) return
        app.writes.launch {
            app.library.saveProgress(d, ep.id, ep.name, position, duration)
        }
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_SERIES_ID = "series_id"
        private const val EXTRA_SERIES_TITLE = "series_title"
        private const val EXTRA_EPISODES = "episodes"
        private const val EXTRA_EPISODE_ID = "episode_id"
        private const val EXTRA_EPISODE_INDEX = "episode_index"

        fun intent(
            context: Context,
            seriesId: String,
            seriesTitle: String,
            episodes: List<EpisodeItem>,
            episodeId: String,
            episodeIndex: Int,
        ): Intent {
            val parcelEpisodes = ArrayList(episodes.map { EpisodeParcelable.from(it) })
            return Intent(context, PlaybackActivity::class.java)
                .putExtra(EXTRA_SERIES_ID, seriesId)
                .putExtra(EXTRA_SERIES_TITLE, seriesTitle)
                .putParcelableArrayListExtra(EXTRA_EPISODES, parcelEpisodes)
                .putExtra(EXTRA_EPISODE_ID, episodeId)
                .putExtra(EXTRA_EPISODE_INDEX, episodeIndex)
        }
    }
}
