package com.example.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.player.PlaybackService
import com.example.player.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Dedicated Media3 ExoPlayer audio engine for MS Player's Music Library.
 * Supports queue playback, playlists, shuffle, repeat modes, seeking, album artwork loading,
 * audio focus, and unified persistent MediaSession notification controls.
 */
object MusicPlayerManager {

    private var player: ExoPlayer? = null
    private var appContext: Context? = null
    private val scope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    private val _state = MutableStateFlow(MusicPlaybackState())
    val state: StateFlow<MusicPlaybackState> = _state.asStateFlow()

    @Synchronized
    internal fun getOrCreatePlayer(context: Context): ExoPlayer {
        val ctx = context.applicationContext
        appContext = ctx
        player?.let { return it }
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exo = ExoPlayer.Builder(ctx)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update {
                    it.copy(
                        isPlaying = isPlaying,
                        positionMs = exo.currentPosition.coerceAtLeast(0L),
                        durationMs = exo.duration.takeIf { d -> d > 0L } ?: it.currentTrack?.durationMs ?: 0L
                    )
                }
                if (isPlaying || exo.playWhenReady) {
                    ensureTickerRunning()
                    appContext?.let { PlaybackService.notifyMusicActive(it) }
                } else {
                    stopTicker()
                    if (_state.value.currentTrack != null) {
                        appContext?.let { PlaybackService.notifyMusicActive(it) }
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    handleTrackEnded(ctx)
                } else {
                    _state.update {
                        it.copy(
                            positionMs = exo.currentPosition.coerceAtLeast(0L),
                            durationMs = exo.duration.takeIf { d -> d > 0L } ?: it.currentTrack?.durationMs ?: 0L
                        )
                    }
                    if (exo.isPlaying || exo.playWhenReady) {
                        ensureTickerRunning()
                    }
                }
            }
        })
        player = exo
        return exo
    }

    fun playQueue(context: Context, tracks: List<AudioTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val ctx = context.applicationContext
        appContext = ctx
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val target = tracks[safeIdx]

        // Pause video playback cleanly when user switches to music
        PlayerManager.pause()

        val exo = getOrCreatePlayer(ctx)
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(target.title)
            .setArtist(target.artist)
            .setAlbumTitle(target.album)
        target.albumArtUri?.let { artStr ->
            runCatching { metadataBuilder.setArtworkUri(Uri.parse(artStr)) }
        }
        val mediaItem = MediaItem.Builder()
            .setUri(target.parsedUri)
            .setMediaMetadata(metadataBuilder.build())
            .build()

        _state.update {
            it.copy(
                currentTrack = target,
                queue = tracks,
                currentIndex = safeIdx,
                positionMs = 0L,
                durationMs = target.durationMs
            )
        }
        exo.setMediaItem(mediaItem)
        exo.prepare()
        exo.playWhenReady = true
        ensureTickerRunning()
        PlaybackService.notifyMusicActive(ctx)
    }

    fun togglePlayPause(context: Context? = null) {
        context?.let { appContext = it.applicationContext }
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
        } else {
            PlayerManager.pause()
            exo.play()
            ensureTickerRunning()
        }
        _state.update { it.copy(positionMs = exo.currentPosition.coerceAtLeast(0L)) }
        appContext?.let { PlaybackService.notifyMusicActive(it) }
    }

    fun pause(context: Context? = null) {
        context?.let { appContext = it.applicationContext }
        player?.pause()
    }

    fun stopAndClear() {
        stopTicker()
        player?.stop()
        player?.clearMediaItems()
        _state.value = MusicPlaybackState()
        appContext?.let {
            if (!PlayerManager.state.value.isPlaying) {
                PlaybackService.stopNotification(it)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val exo = player ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        exo.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun playNext(context: Context) {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIdx = if (st.shuffleEnabled && st.queue.size > 1) {
            val candidates = st.queue.indices.filter { it != st.currentIndex }
            candidates.random()
        } else {
            (st.currentIndex + 1) % st.queue.size
        }
        playQueue(context, st.queue, nextIdx)
    }

    fun playPrevious(context: Context) {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val exo = player
        if (exo != null && exo.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex - 1 < 0) st.queue.lastIndex else st.currentIndex - 1
        playQueue(context, st.queue, prevIdx)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update { cur ->
            val next = when (cur.repeatMode) {
                MusicRepeatMode.OFF -> MusicRepeatMode.ALL
                MusicRepeatMode.ALL -> MusicRepeatMode.ONE
                MusicRepeatMode.ONE -> MusicRepeatMode.OFF
            }
            cur.copy(repeatMode = next)
        }
    }

    fun startSleepTimer(minutes: Int) {
        val safeMin = minutes.coerceIn(1, 360)
        sleepTimerJob?.cancel()
        val durationMs = safeMin * 60_000L
        _state.update {
            it.copy(
                sleepTimerActive = true,
                sleepTimerRemainingMs = durationMs,
                sleepTimerEndOfTrack = false
            )
        }
        sleepTimerJob = scope.launch {
            var remaining = durationMs
            while (isActive && remaining > 0L) {
                delay(1_000L)
                remaining = (remaining - 1_000L).coerceAtLeast(0L)
                _state.update { it.copy(sleepTimerRemainingMs = remaining) }
            }
            if (isActive) {
                pause()
                _state.update {
                    it.copy(
                        sleepTimerActive = false,
                        sleepTimerRemainingMs = 0L,
                        sleepTimerEndOfTrack = false
                    )
                }
            }
        }
    }

    fun startSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update {
            it.copy(
                sleepTimerActive = true,
                sleepTimerRemainingMs = 0L,
                sleepTimerEndOfTrack = true
            )
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update {
            it.copy(
                sleepTimerActive = false,
                sleepTimerRemainingMs = 0L,
                sleepTimerEndOfTrack = false
            )
        }
    }

    fun removeFromCurrentQueue(audioUri: String) {
        val st = _state.value
        val updated = st.queue.filterNot { it.uri == audioUri }
        if (st.currentTrack?.uri == audioUri) {
            stopAndClear()
        } else {
            val newIdx = updated.indexOfFirst { it.uri == st.currentTrack?.uri }
            _state.update { it.copy(queue = updated, currentIndex = newIdx) }
        }
    }

    /**
     * Loads track album artwork safely (MediaStore albumArtUri first, then embedded ID3 picture).
     */
    fun loadAlbumArtBitmap(context: Context, track: AudioTrack, maxSizePx: Int = 512): Bitmap? {
        val resolver = context.contentResolver
        if (!track.albumArtUri.isNullOrBlank()) {
            val fromAlbumUri = runCatching {
                resolver.openInputStream(Uri.parse(track.albumArtUri))?.use { stream ->
                    decodeSampledBitmap(stream.readBytes(), maxSizePx)
                }
            }.getOrNull()
            if (fromAlbumUri != null) return fromAlbumUri
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, track.parsedUri)
            val embedded = retriever.embeddedPicture
            if (embedded != null && embedded.isNotEmpty()) {
                decodeSampledBitmap(embedded, maxSizePx)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxSizePx || bounds.outHeight / sample > maxSizePx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun handleTrackEnded(context: Context) {
        val st = _state.value
        if (st.sleepTimerActive && st.sleepTimerEndOfTrack) {
            pause(context)
            _state.update {
                it.copy(
                    isPlaying = false,
                    positionMs = it.durationMs,
                    sleepTimerActive = false,
                    sleepTimerEndOfTrack = false,
                    sleepTimerRemainingMs = 0L
                )
            }
            return
        }
        if (st.queue.isEmpty()) return
        when (st.repeatMode) {
            MusicRepeatMode.ONE -> playQueue(context, st.queue, st.currentIndex)
            MusicRepeatMode.ALL -> playNext(context)
            MusicRepeatMode.OFF -> {
                if (st.shuffleEnabled || st.currentIndex < st.queue.lastIndex) {
                    playNext(context)
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                }
            }
        }
    }

    private fun ensureTickerRunning() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val exo = player
                if (exo != null && (exo.isPlaying || exo.playWhenReady)) {
                    _state.update {
                        it.copy(
                            isPlaying = exo.isPlaying,
                            positionMs = exo.currentPosition.coerceAtLeast(0L),
                            durationMs = exo.duration.takeIf { d -> d > 0L } ?: it.durationMs
                        )
                    }
                }
                delay(60L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }
}
