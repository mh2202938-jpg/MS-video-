package com.example.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.lang.ref.WeakReference

/**
 * Native FFmpeg / LibVLC Software Video Engine for MS Player.
 * Powers `VideoDecoderMode.SW` so 10-bit HEVC Main10 MKV (e.g., anime/4K encodes),
 * AV1, VP9, AC-3, E-AC-3, DTS, AVI, FLV, and 4K online streams play smoothly on ANY Android phone
 * even when the device's hardware and AOSP MediaCodec decoders reject the bitstream.
 */
internal class VlcSoftwareEngine(
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onPlayingChanged(isPlaying: Boolean)
        fun onBufferingChanged(isBuffering: Boolean)
        fun onTimeChanged(positionMs: Long)
        fun onDurationChanged(durationMs: Long)
        fun onTracksUpdated(audioTracks: List<MediaTrackOption>, spuTracks: List<MediaTrackOption>)
        fun onEncounteredError(message: String)
        fun onEndReached()
    }

    companion object {
        private const val TAG = "VlcSoftwareEngine"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var libVlc: LibVLC? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var attachedLayoutRef: WeakReference<VLCVideoLayout>? = null
    private var isSurfaceAttached: Boolean = false

    private var pendingSeekMs: Long = -1L
    private var pendingSpeed: Float = 1.0f
    private var pendingAspectRatio: AspectRatioMode = AspectRatioMode.FIT
    private var pendingVolumePercent: Int = 100
    private var isMuted: Boolean = false
    private var pendingPlayOnAttach: Boolean = false
    private var suppressBuiltInSubtitles: Boolean = true
    private var savedVideoTrackId: Int = -1
    private var audioOnlyActive: Boolean = false
    private var lastKnownPositionMs: Long = 0L
    private var lastKnownDurationMs: Long = 0L

    @Synchronized
    private fun ensureInitialized(context: Context): MediaPlayer {
        mediaPlayer?.let { return it }
        val options = arrayListOf(
            "--avcodec-hw=none",
            "--avcodec-threads=0",
            "--avcodec-skiploopfilter=0",
            "--avcodec-error-resilience=1",
            "--avcodec-workaround-bugs=1",
            "--no-skip-frames",
            "--no-drop-late-frames",
            "--file-caching=1200",
            "--network-caching=3000",
            "--live-caching=2500",
            "--audio-time-stretch",
            "--audio-filter=scaletempo",
            "--no-sub-autodetect-file",
            "--aout=android_audiotrack"
        )
        val vlc = LibVLC(context.applicationContext, options)
        val mp = MediaPlayer(vlc)
        mp.setEventListener { event ->
            handleVlcEvent(mp, event)
        }
        libVlc = vlc
        mediaPlayer = mp
        return mp
    }

    private fun handleVlcEvent(mp: MediaPlayer, event: MediaPlayer.Event) {
        when (event.type) {
            MediaPlayer.Event.Opening -> {
                mainHandler.post { callbacks.onBufferingChanged(true) }
            }
            MediaPlayer.Event.Buffering -> {
                val pct = event.buffering
                mainHandler.post { callbacks.onBufferingChanged(pct < 99.5f) }
            }
            MediaPlayer.Event.Playing -> {
                if (pendingSeekMs > 0L) {
                    val target = pendingSeekMs
                    pendingSeekMs = -1L
                    runCatching { mp.time = target }
                }
                if (pendingSpeed != 1.0f) {
                    runCatching { mp.rate = pendingSpeed }
                }
                runCatching { mp.volume = if (isMuted) 0 else pendingVolumePercent.coerceIn(100, 200) }
                applyAspectRatioLocked(mp, pendingAspectRatio)
                if (suppressBuiltInSubtitles) {
                    runCatching { mp.spuTrack = -1 }
                }
                if (audioOnlyActive) {
                    runCatching {
                        if (mp.videoTrack != -1) savedVideoTrackId = mp.videoTrack
                        mp.videoTrack = -1
                    }
                }
                val dur = runCatching { mp.length }.getOrDefault(0L)
                if (dur > 0L) lastKnownDurationMs = dur
                mainHandler.post {
                    callbacks.onBufferingChanged(false)
                    callbacks.onPlayingChanged(true)
                    if (dur > 0L) callbacks.onDurationChanged(dur)
                    publishTracks(mp)
                }
            }
            MediaPlayer.Event.Paused -> {
                mainHandler.post {
                    callbacks.onBufferingChanged(false)
                    callbacks.onPlayingChanged(false)
                }
            }
            MediaPlayer.Event.Stopped -> {
                mainHandler.post {
                    callbacks.onBufferingChanged(false)
                    callbacks.onPlayingChanged(false)
                }
            }
            MediaPlayer.Event.TimeChanged -> {
                val t = event.timeChanged.coerceAtLeast(0L)
                lastKnownPositionMs = t
                mainHandler.post { callbacks.onTimeChanged(t) }
            }
            MediaPlayer.Event.LengthChanged -> {
                val len = event.lengthChanged.coerceAtLeast(0L)
                if (len > 0L) {
                    lastKnownDurationMs = len
                    mainHandler.post { callbacks.onDurationChanged(len) }
                }
            }
            MediaPlayer.Event.ESAdded,
            MediaPlayer.Event.ESSelected -> {
                if (suppressBuiltInSubtitles) {
                    runCatching {
                        if (mp.spuTrack != -1) mp.spuTrack = -1
                    }
                }
                mainHandler.post { publishTracks(mp) }
            }
            MediaPlayer.Event.EncounteredError -> {
                Log.e(TAG, "LibVLC encountered playback error")
                mainHandler.post {
                    callbacks.onBufferingChanged(false)
                    callbacks.onPlayingChanged(false)
                    callbacks.onEncounteredError("Software engine (FFmpeg/VLC) could not open this media source.")
                }
            }
            MediaPlayer.Event.EndReached -> {
                mainHandler.post {
                    callbacks.onPlayingChanged(false)
                    callbacks.onEndReached()
                }
            }
        }
    }

    private fun publishTracks(mp: MediaPlayer) {
        val currentAudioId = runCatching { mp.audioTrack }.getOrDefault(-1)
        val currentSpuId = runCatching { mp.spuTrack }.getOrDefault(-1)

        val audioTracks = runCatching { mp.audioTracks }.getOrNull()
            ?.filter { it.id != -1 }
            ?.mapIndexed { idx, desc ->
                MediaTrackOption(
                    id = "vlc_audio_${desc.id}",
                    label = desc.name?.takeIf { it.isNotBlank() } ?: "Audio Track ${idx + 1}",
                    language = null,
                    groupIndex = 0,
                    trackIndex = idx,
                    isSelected = desc.id == currentAudioId,
                    trackGroup = null,
                    vlcTrackId = desc.id
                )
            }
            ?: emptyList()

        val spuTracks = runCatching { mp.spuTracks }.getOrNull()
            ?.filter { it.id != -1 }
            ?.mapIndexed { idx, desc ->
                MediaTrackOption(
                    id = "vlc_sub_${desc.id}",
                    label = desc.name?.takeIf { it.isNotBlank() } ?: "Subtitle ${idx + 1}",
                    language = null,
                    groupIndex = 0,
                    trackIndex = idx,
                    isSelected = desc.id == currentSpuId,
                    trackGroup = null,
                    vlcTrackId = desc.id
                )
            }
            ?: emptyList()

        callbacks.onTracksUpdated(audioTracks, spuTracks)
    }

    @Synchronized
    fun startMedia(
        context: Context,
        uriString: String,
        startPositionMs: Long,
        speed: Float,
        aspectRatioMode: AspectRatioMode,
        httpHeaders: Map<String, String>,
        audioOnly: Boolean,
        suppressVlcSpu: Boolean
    ): Boolean {
        val mp = ensureInitialized(context)
        val vlc = libVlc ?: return false

        runCatching { mp.stop() }
        closeActivePfd()

        pendingSeekMs = startPositionMs.coerceAtLeast(0L)
        pendingSpeed = speed.coerceIn(0.25f, 4.0f)
        pendingAspectRatio = aspectRatioMode
        audioOnlyActive = audioOnly
        suppressBuiltInSubtitles = suppressVlcSpu
        lastKnownPositionMs = startPositionMs.coerceAtLeast(0L)
        lastKnownDurationMs = 0L

        val uri = Uri.parse(uriString)
        val scheme = uri.scheme?.lowercase().orEmpty()
        val media: Media = try {
            when (scheme) {
                "content" -> {
                    val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: return false
                    activePfd = pfd
                    Media(vlc, pfd.fileDescriptor)
                }
                "file" -> {
                    val path = uri.path
                    if (!path.isNullOrBlank()) {
                        Media(vlc, path)
                    } else {
                        Media(vlc, uri)
                    }
                }
                else -> {
                    Media(vlc, uri)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open LibVLC media for $uriString", e)
            closeActivePfd()
            return false
        }

        try {
            // Force full-quality multi-threaded FFmpeg software decoding without frame dropping
            // (prevents grey/green/magenta macroblock corruption on long-GOP 10-bit HEVC / H.264 anime)
            media.setHWDecoderEnabled(false, false)
            media.addOption(":avcodec-hw=none")
            media.addOption(":avcodec-threads=0")
            media.addOption(":avcodec-skiploopfilter=0")
            media.addOption(":avcodec-error-resilience=1")
            media.addOption(":avcodec-workaround-bugs=1")
            media.addOption(":no-skip-frames")
            media.addOption(":no-drop-late-frames")
            media.addOption(":audio-time-stretch")
            if (scheme == "http" || scheme == "https") {
                media.addOption(":network-caching=3000")
                httpHeaders["User-Agent"]?.takeIf { it.isNotBlank() }?.let { ua ->
                    media.addOption(":http-user-agent=$ua")
                }
                httpHeaders["Referer"]?.takeIf { it.isNotBlank() }?.let { ref ->
                    media.addOption(":http-referrer=$ref")
                }
            } else {
                media.addOption(":file-caching=1500")
            }

            mp.media = media
            media.release()

            val layout = attachedLayoutRef?.get()
            if (layout != null) {
                if (!isSurfaceAttached) {
                    runCatching {
                        // useTextureView = true ensures video renders reliably inside Compose AndroidView (no black screen!)
                        mp.attachViews(layout, null, true, true)
                        isSurfaceAttached = true
                    }
                }
                pendingPlayOnAttach = false
                applyAspectRatioLocked(mp, aspectRatioMode)
                runCatching { mp.volume = pendingVolumePercent.coerceIn(100, 200) }
                mp.play()
            } else if (audioOnly) {
                pendingPlayOnAttach = false
                runCatching { mp.volume = pendingVolumePercent.coerceIn(100, 200) }
                mp.play()
            } else {
                // Defer mp.play() until VLCVideoLayout mounts and attaches its TextureView surface!
                // Prevents LibVLC from opening audio-only (black screen) during HW -> SW transitions.
                pendingPlayOnAttach = true
            }
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start LibVLC playback for $uriString", e)
            runCatching { media.release() }
            closeActivePfd()
            return false
        }
    }

    @Synchronized
    fun attachVideoLayout(layout: VLCVideoLayout) {
        val currentLayout = attachedLayoutRef?.get()
        if (currentLayout === layout && isSurfaceAttached && !pendingPlayOnAttach) return

        val mp = mediaPlayer
        if (mp != null) {
            if (isSurfaceAttached) {
                runCatching { mp.detachViews() }
                isSurfaceAttached = false
            }
            runCatching {
                // useTextureView = true integrates cleanly with Jetpack Compose graphicsLayer, zoom, rotation & overlays
                mp.attachViews(layout, null, true, true)
                isSurfaceAttached = true
                applyAspectRatioLocked(mp, pendingAspectRatio)
                if (pendingPlayOnAttach) {
                    pendingPlayOnAttach = false
                    mp.volume = pendingVolumePercent.coerceIn(100, 200)
                    mp.play()
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to attach VLCVideoLayout", err)
            }
        }
        attachedLayoutRef = WeakReference(layout)
    }

    @Synchronized
    fun detachVideoLayout(layout: VLCVideoLayout) {
        val currentLayout = attachedLayoutRef?.get()
        if (currentLayout != null && currentLayout !== layout) return
        if (isSurfaceAttached) {
            runCatching { mediaPlayer?.detachViews() }
            isSurfaceAttached = false
        }
        attachedLayoutRef = null
    }

    @Synchronized
    fun play() {
        runCatching { mediaPlayer?.play() }
    }

    @Synchronized
    fun pause() {
        runCatching { mediaPlayer?.pause() }
    }

    @Synchronized
    fun isPlaying(): Boolean = runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)

    @Synchronized
    fun getCurrentPositionMs(): Long {
        val t = runCatching { mediaPlayer?.time ?: -1L }.getOrDefault(-1L)
        return if (t >= 0L) t else lastKnownPositionMs
    }

    @Synchronized
    fun getDurationMs(): Long {
        val d = runCatching { mediaPlayer?.length ?: -1L }.getOrDefault(-1L)
        return if (d > 0L) d else lastKnownDurationMs
    }

    @Synchronized
    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceAtLeast(0L)
        lastKnownPositionMs = target
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.isSeekable) {
                mp.time = target
            } else {
                pendingSeekMs = target
            }
        }
    }

    @Synchronized
    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        if (kotlin.math.abs(pendingSpeed - clamped) < 0.005f) return
        pendingSpeed = clamped
        runCatching { mediaPlayer?.rate = clamped }
    }

    @Synchronized
    fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        pendingVolumePercent = clamped
        if (!isMuted) {
            runCatching { mediaPlayer?.volume = clamped }
        }
    }

    @Synchronized
    fun setMuted(muted: Boolean) {
        isMuted = muted
        runCatching {
            mediaPlayer?.volume = if (muted) 0 else pendingVolumePercent.coerceIn(100, 200)
        }
    }

    @Synchronized
    fun setAspectRatio(mode: AspectRatioMode) {
        pendingAspectRatio = mode
        mediaPlayer?.let { applyAspectRatioLocked(it, mode) }
    }

    private fun applyAspectRatioLocked(mp: MediaPlayer, mode: AspectRatioMode) {
        runCatching {
            mp.videoScale = when (mode) {
                AspectRatioMode.FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
                AspectRatioMode.FILL -> MediaPlayer.ScaleType.SURFACE_FILL
                AspectRatioMode.ZOOM -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                AspectRatioMode.RATIO_16_9 -> MediaPlayer.ScaleType.SURFACE_16_9
                AspectRatioMode.RATIO_4_3 -> MediaPlayer.ScaleType.SURFACE_4_3
            }
        }
    }

    @Synchronized
    fun setAudioOnlyMode(enabled: Boolean) {
        audioOnlyActive = enabled
        val mp = mediaPlayer ?: return
        runCatching {
            if (enabled) {
                val cur = mp.videoTrack
                if (cur != -1) savedVideoTrackId = cur
                mp.videoTrack = -1
            } else {
                val restore = if (savedVideoTrackId != -1) savedVideoTrackId else {
                    mp.videoTracks?.firstOrNull { it.id != -1 }?.id ?: -1
                }
                if (restore != -1) mp.videoTrack = restore
            }
        }
    }

    @Synchronized
    fun selectAudioTrack(trackId: Int) {
        val mp = mediaPlayer ?: return
        runCatching {
            mp.audioTrack = trackId
            mainHandler.post { publishTracks(mp) }
        }
    }

    @Synchronized
    fun selectSpuTrack(trackId: Int, suppressBuiltIn: Boolean) {
        suppressBuiltInSubtitles = suppressBuiltIn
        val mp = mediaPlayer ?: return
        runCatching {
            mp.spuTrack = if (suppressBuiltIn) -1 else trackId
            mainHandler.post { publishTracks(mp) }
        }
    }

    @Synchronized
    fun setSuppressBuiltInSubtitles(suppress: Boolean) {
        suppressBuiltInSubtitles = suppress
        if (suppress) {
            runCatching { mediaPlayer?.spuTrack = -1 }
        }
    }

    @Synchronized
    fun stop() {
        pendingPlayOnAttach = false
        runCatching { mediaPlayer?.stop() }
        closeActivePfd()
        pendingSeekMs = -1L
        lastKnownPositionMs = 0L
        lastKnownDurationMs = 0L
    }

    @Synchronized
    fun release() {
        runCatching {
            if (isSurfaceAttached) {
                mediaPlayer?.detachViews()
                isSurfaceAttached = false
            }
        }
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { libVlc?.release() }
        libVlc = null
        closeActivePfd()
        attachedLayoutRef = null
    }

    private fun closeActivePfd() {
        runCatching { activePfd?.close() }
        activePfd = null
    }
}
