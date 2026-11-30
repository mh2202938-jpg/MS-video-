package com.example.player

import android.content.Context
import android.content.Intent
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.DefaultExtractorsFactory
import com.example.sleepguard.SleepGuardManager
import com.example.subtitle.CalibrationResult
import com.example.subtitle.ParsedSubtitleTrack
import com.example.subtitle.SubtitleCalibrationSession
import com.example.subtitle.SubtitleSyncEngine
import com.example.subtitle.UniversalSubtitleParser
import com.example.vault.MsRoutingDataSourceFactory
import com.example.vault.VaultItem
import com.example.vault.VaultManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

import com.example.music.MusicPlayerManager

data class VideoQueueItem(
    val uri: String,
    val title: String,
    val folderName: String = "",
    val sizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val isOnline: Boolean = false,
    val durationMs: Long = 0L
)

@OptIn(UnstableApi::class)
object PlayerManager {

    private const val MOBILE_CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val DESKTOP_CHROME_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private var exoPlayer: ExoPlayer? = null
    private var loudnessEnhancer: android.media.audiofx.LoudnessEnhancer? = null
    private val cinemaAudioFx = CinemaAudioFx()
    private var vlcEngine: VlcSoftwareEngine? = null
    private var isVlcActive: Boolean = false
    private var appContext: Context? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var httpDataSourceFactory: DefaultHttpDataSource.Factory? = null
    private var activeHttpHeaders: Map<String, String> = emptyMap()
    private var mimeFallbackStep = 0
    private var http403FallbackStep = 0
    private var currentDecoderMode: VideoDecoderMode = VideoDecoderMode.HW
    private var autoCodecFallbackDepth = 0
    private var playerGenerationCounter = 0
    private var lastForcedMimeType: String? = null

    // Online big-seek (e.g., +30 min) infinite-buffering watchdog state
    private var onlineSeekRecoveryAttempts = 0
    private var lastOnlineSeekTimeMs = 0L
    private var pendingOnlineSeekTargetMs = -1L
    private var bufferingStallStartedAtMs = 0L
    private var lastObservedBufferedPosMs = -1L

    private var videoQueue: List<VideoQueueItem> = emptyList()
    private var currentQueueIndex: Int = -1
    private var playbackCompletionHandler: ((Context) -> Unit)? = null

    private val calibrationSession = SubtitleCalibrationSession()
    private val offsetUndoStack = ArrayDeque<Long>()

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun currentHttpHeaders(): Map<String, String> = activeHttpHeaders

    @Synchronized
    private fun getOrCreateVlcEngine(): VlcSoftwareEngine {
        vlcEngine?.let { return it }
        val engine = VlcSoftwareEngine(object : VlcSoftwareEngine.Callbacks {
            override fun onPlayingChanged(isPlaying: Boolean) {
                if (!isVlcActive) return
                _state.update { it.copy(isPlaying = isPlaying, errorMessage = if (isPlaying) null else it.errorMessage) }
                SleepGuardManager.onPlaybackPlayingChanged(isPlaying)
                if (isPlaying) {
                    MusicPlayerManager.pause()
                    if (_state.value.isAudioOnlyMode) {
                        appContext?.let { PlaybackService.notifyVideoActive(it) }
                    }
                } else if (_state.value.isAudioOnlyMode && _state.value.currentUri != null) {
                    appContext?.let { PlaybackService.notifyVideoActive(it) }
                }
            }

            override fun onBufferingChanged(isBuffering: Boolean) {
                if (!isVlcActive) return
                _state.update { it.copy(isBuffering = isBuffering) }
            }

            override fun onTimeChanged(positionMs: Long) {
                if (!isVlcActive) return
                _state.update { if (it.positionMs != positionMs) it.copy(positionMs = positionMs) else it }
            }

            override fun onDurationChanged(durationMs: Long) {
                if (!isVlcActive) return
                if (durationMs > 0L) {
                    _state.update { if (it.durationMs != durationMs) it.copy(durationMs = durationMs) else it }
                }
            }

            override fun onTracksUpdated(audioTracks: List<MediaTrackOption>, spuTracks: List<MediaTrackOption>) {
                if (!isVlcActive) return
                _state.update { cur ->
                    val selectedSub = spuTracks.firstOrNull { it.isSelected }
                    val matchedExtracted = matchExtractedEmbeddedTrack(
                        embeddedTracks = spuTracks,
                        selectedOption = selectedSub,
                        extractedTracks = cur.extractedEmbeddedTracks
                    )
                    cur.copy(
                        audioTracks = audioTracks,
                        embeddedSubtitleTracks = spuTracks,
                        extractedEmbeddedSubtitleTrack = matchedExtracted
                    )
                }
            }

            override fun onEncounteredError(message: String) {
                if (!isVlcActive) return
                _state.update { it.copy(errorMessage = message, isBuffering = false, isPlaying = false) }
            }

            override fun onEndReached() {
                if (!isVlcActive) return
                _state.update { it.copy(isPlaying = false, isBuffering = false) }
                appContext?.let { ctx -> handlePlaybackCompleted(ctx) }
            }
        })
        vlcEngine = engine
        return engine
    }

    fun attachVlcVideoLayout(layout: org.videolan.libvlc.util.VLCVideoLayout) {
        getOrCreateVlcEngine().attachVideoLayout(layout)
    }

    fun detachVlcVideoLayout(layout: org.videolan.libvlc.util.VLCVideoLayout) {
        vlcEngine?.detachVideoLayout(layout)
    }

    /**
     * Universal 4K & 10-bit HEVC/AV1/VP9/H264 MediaCodec selector:
     * - HW / HW+: prefers hardware decoders first while keeping Android software decoders in fallback chain.
     * - SW: prioritizes Android software decoders (c2.android.* / OMX.google.*) first.
     */
    private class UniversalVideoCodecSelector(
        private val preferSoftwareVideo: Boolean
    ) : MediaCodecSelector {
        override fun getDecoderInfos(
            mimeType: String,
            requiresSecureDecoder: Boolean,
            requiresTunnelingDecoder: Boolean
        ): MutableList<MediaCodecInfo> {
            val baseList = MediaCodecSelector.DEFAULT
                .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                .toMutableList()
            if (mimeType.startsWith("video/") && baseList.size > 1) {
                val (software, hardware) = baseList.partition { info ->
                    info.softwareOnly ||
                        info.name.startsWith("c2.android.", ignoreCase = true) ||
                        info.name.startsWith("OMX.google.", ignoreCase = true)
                }
                baseList.clear()
                if (preferSoftwareVideo) {
                    baseList.addAll(software)
                    baseList.addAll(hardware)
                } else {
                    baseList.addAll(hardware)
                    baseList.addAll(software)
                }
            }
            return baseList
        }
    }

    /**
     * MX-Player-style Hardware+ / Software compatibility video renderer:
     * Strips restrictive profile/level tags (such as HEVC Level 5.0 High-Tier `hvc1.2.4.H150.90` on 1080p/4K encodes)
     * in HW+ and SW modes so hardware and software MediaCodecs decode 10-bit HEVC and 4K bitstreams directly
     * without aborting on `NO_EXCEEDS_CAPABILITIES`.
     */
    private class CompatMediaCodecVideoRenderer(
        context: Context,
        codecAdapterFactory: MediaCodecAdapter.Factory,
        mediaCodecSelector: MediaCodecSelector,
        allowedJoiningTimeMs: Long,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        maxDroppedFramesToNotify: Int,
        private val relaxProfileAndLevel: Boolean
    ) : MediaCodecVideoRenderer(
        context,
        codecAdapterFactory,
        mediaCodecSelector,
        allowedJoiningTimeMs,
        enableDecoderFallback,
        eventHandler,
        eventListener,
        maxDroppedFramesToNotify
    ) {
        private fun isTenBitH264(format: Format): Boolean {
            val codecsLower = format.codecs?.lowercase(Locale.ROOT).orEmpty()
            return format.sampleMimeType == MimeTypes.VIDEO_H264 &&
                (codecsLower.startsWith("avc1.6e") ||
                    codecsLower.startsWith("avc1.7a") ||
                    codecsLower.startsWith("avc1.f4") ||
                    codecsLower.startsWith("avc3.6e"))
        }

        override fun getDecoderInfos(
            mediaCodecSelector: MediaCodecSelector,
            format: Format,
            requiresSecureDecoder: Boolean
        ): MutableList<MediaCodecInfo> {
            // Never strip profile tags on 10-bit H.264 (Hi10P anime) — feeding Hi10P into an 8-bit
            // HW MediaCodec produces grey/green/magenta smeared macroblocks instead of clean SW decode.
            val relaxedFormat = if (relaxProfileAndLevel && !format.codecs.isNullOrBlank() && !isTenBitH264(format)) {
                format.buildUpon().setCodecs(null).build()
            } else {
                format
            }
            return super.getDecoderInfos(mediaCodecSelector, relaxedFormat, requiresSecureDecoder).toMutableList()
        }

        override fun getMediaFormat(
            format: Format,
            codecMimeType: String,
            codecMaxValues: CodecMaxValues,
            codecOperatingRate: Float,
            deviceNeedsNoPostProcessWorkaround: Boolean,
            tunnelingAudioSessionId: Int
        ): MediaFormat {
            val mediaFormat = super.getMediaFormat(
                format,
                codecMimeType,
                codecMaxValues,
                codecOperatingRate,
                deviceNeedsNoPostProcessWorkaround,
                tunnelingAudioSessionId
            )
            if (relaxProfileAndLevel && !isTenBitH264(format) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { mediaFormat.removeKey(MediaFormat.KEY_PROFILE) }
                runCatching { mediaFormat.removeKey(MediaFormat.KEY_LEVEL) }
                runCatching { mediaFormat.removeKey(MediaFormat.KEY_OPERATING_RATE) }
                runCatching { mediaFormat.removeKey(MediaFormat.KEY_PRIORITY) }
            }
            return mediaFormat
        }
    }

    private class UniversalRenderersFactory(
        context: Context,
        private val decoderMode: VideoDecoderMode
    ) : DefaultRenderersFactory(context) {
        init {
            setEnableDecoderFallback(true)
            setEnableAudioTrackPlaybackParams(false)
            setExtensionRendererMode(EXTENSION_RENDERER_MODE_PREFER)
            setMediaCodecSelector(
                UniversalVideoCodecSelector(preferSoftwareVideo = decoderMode == VideoDecoderMode.SW)
            )
        }

        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(false)
                .setAudioProcessorChain(SeamlessSpeedAudioProcessorChain())
                .build()
        }

        override fun buildVideoRenderers(
            context: Context,
            extensionRendererMode: Int,
            mediaCodecSelector: MediaCodecSelector,
            enableDecoderFallback: Boolean,
            eventHandler: Handler,
            eventListener: VideoRendererEventListener,
            allowedVideoJoiningTimeMs: Long,
            out: ArrayList<Renderer>
        ) {
            if (decoderMode == VideoDecoderMode.HW) {
                super.buildVideoRenderers(
                    context,
                    extensionRendererMode,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    eventHandler,
                    eventListener,
                    allowedVideoJoiningTimeMs,
                    out
                )
            } else {
                out.add(
                    CompatMediaCodecVideoRenderer(
                        context = context,
                        codecAdapterFactory = codecAdapterFactory,
                        mediaCodecSelector = mediaCodecSelector,
                        allowedJoiningTimeMs = allowedVideoJoiningTimeMs,
                        enableDecoderFallback = true,
                        eventHandler = eventHandler,
                        eventListener = eventListener,
                        maxDroppedFramesToNotify = MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
                        relaxProfileAndLevel = true
                    )
                )
            }
        }
    }

    @Synchronized
    fun getOrCreatePlayer(context: Context): ExoPlayer {
        val ctx = context.applicationContext
        appContext = ctx
        exoPlayer?.let { return it }

        // 4K UHD / DCI 4K (4096x2160) Online & Local TrackSelector:
        // Explicitly permits 4K resolution, unlimited bitrate, and exceeding strict profile/level limits
        // so both local and online 4K HLS/DASH/MP4/MKV streams play at full quality!
        val cap = _state.value.streamingQualityCap
        val selector = DefaultTrackSelector(ctx).apply {
            val builder = buildUponParameters()
                .setTunnelingEnabled(false)
                .setMaxVideoSize(
                    if (cap == StreamingQualityCap.AUTO) 4096 else cap.maxWidth,
                    if (cap == StreamingQualityCap.AUTO) 2160 else cap.maxHeight
                )
                .setViewportSize(
                    if (cap == StreamingQualityCap.AUTO) 4096 else cap.maxWidth,
                    if (cap == StreamingQualityCap.AUTO) 2160 else cap.maxHeight,
                    false
                )
                .setMaxVideoBitrate(Int.MAX_VALUE)
                .setMaxVideoFrameRate(120)
                .setExceedVideoConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setExceedAudioConstraintsIfNecessary(true)
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowVideoNonSeamlessAdaptiveness(true)
                .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setAllowAudioMixedChannelCountAdaptiveness(true)
                .setAllowAudioMixedSampleRateAdaptiveness(true)
                .setAllowAudioMixedDecoderSupportAdaptiveness(true)
            parameters = builder.build()
        }
        trackSelector = selector

        val renderersFactory = UniversalRenderersFactory(ctx, currentDecoderMode)

        // Fast-rebuffer 4K/HD LoadControl: generous buffer prevents micro-stalls at 2x-4x online speeds
        val loadControl = DefaultLoadControl.Builder()
            .setTargetBufferBytes(56 * 1024 * 1024)
            .setBufferDurationsMs(
                15_000, // minBufferMs
                50_000, // maxBufferMs
                1_200,  // bufferForPlaybackMs
                2_000   // bufferForPlaybackAfterRebufferMs
            )
            .setBackBuffer(5_000, false)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        // Online HTTP DataSource with cross-protocol redirects & responsive 18s network timeouts
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(MOBILE_CHROME_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(18_000)
            .setReadTimeoutMs(18_000)
        httpDataSourceFactory = httpFactory

        val defaultDataSourceFactory = DefaultDataSource.Factory(ctx, httpFactory)
        val routingDataSourceFactory = MsRoutingDataSourceFactory(
            defaultFactory = defaultDataSourceFactory,
            vaultManager = VaultManager.getInstance(ctx)
        )
        // Keep accurate container keyframe seek tables (never CBR byte-offset guessing on VBR video,
        // which can land mid-GOP and produce grey/green macroblock smearing).
        val extractorsFactory = DefaultExtractorsFactory()

        val mediaSourceFactory = DefaultMediaSourceFactory(routingDataSourceFactory, extractorsFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(ctx, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                SleepGuardManager.onPlaybackPlayingChanged(isPlaying)
                if (isPlaying) {
                    MusicPlayerManager.pause()
                    if (_state.value.isAudioOnlyMode) {
                        appContext?.let { PlaybackService.notifyVideoActive(it) }
                    }
                } else if (_state.value.isAudioOnlyMode && _state.value.currentUri != null) {
                    appContext?.let { PlaybackService.notifyVideoActive(it) }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    onlineSeekRecoveryAttempts = 0
                    bufferingStallStartedAtMs = 0L
                    pendingOnlineSeekTargetMs = -1L
                }
                val duration = runCatching { player.duration }.getOrDefault(C.TIME_UNSET)
                    .takeIf { it != C.TIME_UNSET && it > 0 } ?: _state.value.durationMs
                _state.update {
                    it.copy(
                        isBuffering = buffering,
                        durationMs = duration,
                        errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    appContext?.let { ctx -> handlePlaybackCompleted(ctx) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val current = _state.value
                val uri = current.currentUri

                // 1. AUTOMATIC 4-STAGE HTTP 403 / 401 HEADER RECOVERY FOR ONLINE STREAMING
                val httpCause = error.cause as? HttpDataSource.InvalidResponseCodeException
                val isHttpAuthOrBlocked = current.isOnline && uri != null && (
                    httpCause?.responseCode in listOf(401, 403, 406) ||
                        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                    )
                if (isHttpAuthOrBlocked && uri != null && http403FallbackStep < 3) {
                    http403FallbackStep++
                    Log.w("PlayerManager", "Online stream HTTP ${httpCause?.responseCode ?: error.errorCodeName}; retrying with header profile #$http403FallbackStep")
                    applyOnlineHttpHeaders(uri, current.customReferer, strategyStep = http403FallbackStep)
                    val retryItem = buildMediaItem(uri, current.title, lastForcedMimeType)
                    player.setMediaItem(retryItem, current.positionMs.coerceAtLeast(0L))
                    player.prepare()
                    player.playWhenReady = true
                    return
                }

                // 2. AUTOMATIC 3-TIER CODEC FAILOVER: HW -> HW+ (Compat) -> SW (Native FFmpeg / LibVLC Engine)
                val errMsg = error.message.orEmpty()
                val isVideoCodecError = error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                    (!current.isOnline && error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) ||
                    errMsg.contains("NO_EXCEEDS_CAPABILITIES", ignoreCase = true) ||
                    errMsg.contains("MediaCodecVideoRenderer", ignoreCase = true)

                if (isVideoCodecError && autoCodecFallbackDepth < 2 && uri != null) {
                    val ctx = appContext
                    // Jump directly to native FFmpeg/LibVLC SW Engine on 10-bit HEVC / exceeding capabilities / decode errors
                    // so high-quality MKV/4K videos play immediately with ZERO error card!
                    val needsDirectSw = error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                        (!current.isOnline && error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) ||
                        errMsg.contains("NO_EXCEEDS_CAPABILITIES", ignoreCase = true) ||
                        errMsg.contains("MediaCodecVideoRenderer", ignoreCase = true)
                    val nextMode = when {
                        needsDirectSw && currentDecoderMode != VideoDecoderMode.SW -> VideoDecoderMode.SW
                        currentDecoderMode == VideoDecoderMode.HW -> VideoDecoderMode.HW_PLUS
                        currentDecoderMode == VideoDecoderMode.HW_PLUS -> VideoDecoderMode.SW
                        else -> null
                    }
                    if (ctx != null && nextMode != null) {
                        autoCodecFallbackDepth++
                        Log.w("PlayerManager", "Decoder $currentDecoderMode failed (${error.errorCodeName}); auto-switching directly to $nextMode")
                        switchDecoderMode(ctx, nextMode)
                        return
                    }
                }

                // 3. AUTOMATIC SMART CONTAINER/MANIFEST FALLBACK FOR EXTENSIONLESS ONLINE URLS (Auto -> HLS -> DASH)
                if (current.isOnline && mimeFallbackStep < 2 && uri != null &&
                    (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                        error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
                        error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)
                ) {
                    mimeFallbackStep++
                    val fallbackMime = when (mimeFallbackStep) {
                        1 -> if (lastForcedMimeType == MimeTypes.APPLICATION_M3U8) MimeTypes.APPLICATION_MPD else MimeTypes.APPLICATION_M3U8
                        2 -> MimeTypes.APPLICATION_MPD
                        else -> null
                    }
                    lastForcedMimeType = fallbackMime
                    val retryItem = buildMediaItem(uri, current.title, fallbackMime)
                    player.setMediaItem(retryItem, current.positionMs.coerceAtLeast(0L))
                    player.prepare()
                    player.playWhenReady = true
                    return
                }

                val friendly = describePlaybackError(error)
                _state.update { it.copy(errorMessage = friendly, isBuffering = false, isPlaying = false) }
            }

            override fun onTracksChanged(tracks: Tracks) {
                updateAvailableTracks(tracks)
            }

            override fun onCues(cueGroup: CueGroup) {
                val joinedText = cueGroup.cues
                    .mapNotNull { it.text?.toString()?.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
                val pos = player.currentPosition.coerceAtLeast(0L)
                if (joinedText.isNotEmpty()) {
                    _state.update { cur ->
                        val cue = UniversalSubtitleParser.buildCue(
                            index = cur.capturedEmbeddedCues.size,
                            startMs = pos,
                            endMs = pos + 4000L,
                            cleanText = joinedText
                        )
                        val updatedHistory = if (cur.capturedEmbeddedCues.lastOrNull()?.cleanText == joinedText) {
                            cur.capturedEmbeddedCues
                        } else {
                            (cur.capturedEmbeddedCues + cue).takeLast(500)
                        }
                        cur.copy(
                            liveEmbeddedCues = listOf(cue),
                            capturedEmbeddedCues = updatedHistory
                        )
                    }
                } else {
                    _state.update { it.copy(liveEmbeddedCues = emptyList()) }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                _state.update { it.copy(playbackSpeed = playbackParameters.speed) }
            }
        })

        exoPlayer = player
        return player
    }

    /**
     * Applies progressive HTTP header profiles to handle strict streaming CDNs & prevent HTTP 403:
     * - Step 0: Clean direct stream (Chrome Mobile UA, NO forged Referer unless customReferer provided) —
     *   prevents HTTP 403 on S3/Cloudflare/Google Drive/signed links that reject unexpected Referer headers!
     * - Step 1: Host Referer + Origin + Chrome Mobile UA — required by hotlink-protected movie/anime CDNs.
     * - Step 2: Desktop Chrome UA + Host Referer + Origin + Sec-Fetch headers.
     * - Step 3: Minimal bare request (no Referer, default UA) — bypasses strict anti-spoof WAF checks.
     */
    private fun applyOnlineHttpHeaders(uriString: String, customReferer: String?, strategyStep: Int) {
        val factory = httpDataSourceFactory ?: return
        val cleanReferer = customReferer?.trim()?.takeIf { it.isNotEmpty() }
        val headers = mutableMapOf<String, String>()
        var userAgent = MOBILE_CHROME_USER_AGENT

        val hostOrigin = runCatching {
            val parsed = Uri.parse(uriString)
            if (!parsed.scheme.isNullOrBlank() && !parsed.host.isNullOrBlank()) {
                "${parsed.scheme}://${parsed.host}"
            } else null
        }.getOrNull()

        when (strategyStep) {
            0 -> {
                headers["Accept"] = "*/*"
                headers["Accept-Language"] = "en-US,en;q=0.9"
                if (cleanReferer != null) {
                    headers["Referer"] = cleanReferer
                    runCatching {
                        val refUri = Uri.parse(cleanReferer)
                        if (!refUri.scheme.isNullOrBlank() && !refUri.host.isNullOrBlank()) {
                            headers["Origin"] = "${refUri.scheme}://${refUri.host}"
                        }
                    }
                }
            }
            1 -> {
                headers["Accept"] = "*/*"
                headers["Accept-Language"] = "en-US,en;q=0.9"
                if (cleanReferer != null) {
                    headers["Referer"] = cleanReferer
                } else if (hostOrigin != null) {
                    headers["Referer"] = "$hostOrigin/"
                    headers["Origin"] = hostOrigin
                }
            }
            2 -> {
                userAgent = DESKTOP_CHROME_USER_AGENT
                headers["Accept"] = "*/*"
                headers["Accept-Language"] = "en-US,en;q=0.9"
                headers["Sec-Fetch-Dest"] = "video"
                headers["Sec-Fetch-Mode"] = "no-cors"
                val ref = cleanReferer ?: hostOrigin?.let { "$it/" }
                if (ref != null) headers["Referer"] = ref
                if (hostOrigin != null) headers["Origin"] = hostOrigin
            }
            else -> {
                userAgent = "MSPlayer/1.0 (Linux; Android)"
                headers["Accept"] = "*/*"
            }
        }

        factory.setUserAgent(userAgent)
        factory.setDefaultRequestProperties(headers)
        activeHttpHeaders = headers + ("User-Agent" to userAgent)
    }

    /**
     * Switches cleanly between HW (Media3 Hardware), HW+ (Media3 Compat), and SW (Native FFmpeg/LibVLC Software Engine)
     * while preserving the exact current video, seek position, speed, HTTP headers, and subtitle state.
     */
    @Synchronized
    fun switchDecoderMode(context: Context, mode: VideoDecoderMode) {
        val ctx = context.applicationContext
        appContext = ctx
        val current = _state.value
        val resumePos = if (isVlcActive) {
            vlcEngine?.getCurrentPositionMs() ?: current.positionMs
        } else {
            runCatching { exoPlayer?.currentPosition ?: current.positionMs }.getOrDefault(current.positionMs)
        }.coerceAtLeast(0L)

        val uri = current.currentUri
        val useNativeVlc = mode == VideoDecoderMode.SW && uri != null && !current.isVaultVideo

        if (useNativeVlc && uri != null) {
            // Stop ExoPlayer completely and hand playback to native LibVLC/FFmpeg software decoder
            runCatching {
                exoPlayer?.playWhenReady = false
                exoPlayer?.pause()
                exoPlayer?.stop()
                exoPlayer?.clearMediaItems()
            }
            currentDecoderMode = VideoDecoderMode.SW
            isVlcActive = true
            playerGenerationCounter++

            _state.update {
                it.copy(
                    isSoftwareDecoderActive = true,
                    decoderMode = VideoDecoderMode.SW,
                    useVlcSoftwareEngine = true,
                    playerGeneration = playerGenerationCounter,
                    errorMessage = null,
                    isBuffering = true
                )
            }

            val suppressSpu = !current.subtitlesEnabled ||
                current.useExternalSubtitle ||
                current.extractedEmbeddedSubtitleTrack != null ||
                current.extractedEmbeddedTracks.isNotEmpty()

            val engine = getOrCreateVlcEngine()
            engine.setVolumeBoostPercent(current.volumeBoostPercent)
            engine.setMuted(current.isMuted)
            val started = engine.startMedia(
                context = ctx,
                uriString = uri,
                startPositionMs = resumePos,
                speed = current.playbackSpeed,
                aspectRatioMode = current.aspectRatioMode,
                httpHeaders = activeHttpHeaders,
                audioOnly = current.isAudioOnlyMode,
                suppressVlcSpu = suppressSpu
            )
            if (!started) {
                isVlcActive = false
                _state.update {
                    it.copy(
                        useVlcSoftwareEngine = false,
                        isBuffering = false,
                        errorMessage = "Software engine (FFmpeg/VLC) could not open this video file."
                    )
                }
            }
            return
        }

        // Switching to HW / HW+ (or encrypted Vault video): stop LibVLC and run Media3 ExoPlayer
        runCatching { vlcEngine?.stop() }
        isVlcActive = false

        releaseLoudnessEnhancer()
        runCatching { exoPlayer?.release() }
        exoPlayer = null
        trackSelector = null
        currentDecoderMode = mode
        playerGenerationCounter++

        val newPlayer = getOrCreatePlayer(ctx)
        if (current.isOnline && uri != null) {
            applyOnlineHttpHeaders(uri, current.customReferer, strategyStep = http403FallbackStep)
        }

        _state.update {
            it.copy(
                isSoftwareDecoderActive = mode == VideoDecoderMode.SW,
                decoderMode = mode,
                useVlcSoftwareEngine = false,
                playerGeneration = playerGenerationCounter,
                errorMessage = null,
                isBuffering = uri != null
            )
        }

        if (uri == null) return
        runCatching {
            val mediaItem = buildMediaItem(uri, if (current.isVaultVideo) "Private Video" else current.title, lastForcedMimeType)
            newPlayer.setMediaItem(mediaItem, resumePos)
            newPlayer.setPlaybackSpeed(current.playbackSpeed.coerceIn(0.25f, 4.0f))
            if (current.isAudioOnlyMode) {
                trackSelector?.let { sel ->
                    sel.parameters = sel.buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                        .build()
                }
            }
            newPlayer.prepare()
            newPlayer.playWhenReady = true
        }.onFailure { err ->
            Log.e("PlayerManager", "Failed to restart playback in $mode mode", err)
            _state.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to switch video decoder.", isBuffering = false) }
        }
    }

    fun cycleDecoderMode(context: Context): VideoDecoderMode {
        val next = when (currentDecoderMode) {
            VideoDecoderMode.HW -> VideoDecoderMode.HW_PLUS
            VideoDecoderMode.HW_PLUS -> VideoDecoderMode.SW
            VideoDecoderMode.SW -> VideoDecoderMode.HW
        }
        autoCodecFallbackDepth = 2
        switchDecoderMode(context, next)
        return next
    }

    fun toggleSoftwareDecoder(context: Context): Boolean {
        val mode = cycleDecoderMode(context)
        return mode == VideoDecoderMode.SW
    }

    private fun describePlaybackError(error: PlaybackException): String {
        val cause = error.cause
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return when (cause.responseCode) {
                403 -> "Access denied (HTTP 403). This link may require a Referer header or may have expired."
                404, 410 -> "Video link not found or expired (HTTP ${cause.responseCode})."
                else -> "Server returned HTTP ${cause.responseCode}. Please check if the link is a direct video stream."
            }
        }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "High-profile 10-bit HEVC or 4K codec error. Tap 'SW Decoder' to decode via software codec."
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Network error: unable to connect to the video server. Check your internet connection."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Stream link returned an HTTP error or expired token."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                "This URL appears to be a webpage (HTML) or unsupported format rather than a direct video file (.mp4, .mkv, .m3u8, .mpd)."
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "Video file could not be opened from device storage."
            else -> error.localizedMessage ?: "Playback failed. Please check the link or file."
        }
    }

    /**
     * Safely starts PlaybackService ONLY for active background audio playback while already playing.
     * Avoids Android 12+ ForegroundServiceDidNotStartInTimeException crashes during buffering/launch!
     */
    fun startBackgroundServiceSafely(context: Context) {
        val activePlaying = if (isVlcActive) {
            vlcEngine?.isPlaying() == true
        } else {
            exoPlayer?.isPlaying == true
        }
        if (!activePlaying && !_state.value.isAudioOnlyMode) return
        PlaybackService.notifyVideoActive(context.applicationContext)
    }

    fun setPlaybackCompletionHandler(handler: (Context) -> Unit) {
        playbackCompletionHandler = handler
    }

    private fun handlePlaybackCompleted(context: Context) {
        if (_state.value.repeatMode == 1) {
            seekTo(0L)
            if (isVlcActive) {
                vlcEngine?.play()
            } else {
                exoPlayer?.let {
                    it.playWhenReady = true
                    it.play()
                }
            }
            return
        }
        playbackCompletionHandler?.invoke(context)
    }

    fun getVideoQueue(): List<VideoQueueItem> = videoQueue

    fun setRepeatMode(mode: Int) {
        _state.update { it.copy(repeatMode = mode.coerceIn(0, 2)) }
    }

    fun toggleShuffleMode() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun setStreamingQualityCap(cap: StreamingQualityCap) {
        _state.update { it.copy(streamingQualityCap = cap) }
        val sel = trackSelector ?: return
        applyQualityCapToSelector(sel, audioOnly = _state.value.isAudioOnlyMode, cap = cap)
    }

    private fun applyQualityCapToSelector(
        selector: DefaultTrackSelector,
        audioOnly: Boolean,
        cap: StreamingQualityCap = _state.value.streamingQualityCap
    ) {
        val builder = selector.buildUponParameters()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
        if (cap == StreamingQualityCap.AUTO) {
            builder
                .setMaxVideoSize(4096, 2160)
                .setViewportSize(4096, 2160, false)
                .setMaxVideoBitrate(Int.MAX_VALUE)
        } else {
            builder
                .setMaxVideoSize(cap.maxWidth, cap.maxHeight)
                .setViewportSize(cap.maxWidth, cap.maxHeight, false)
                .setMaxVideoBitrate(Int.MAX_VALUE)
        }
        selector.parameters = builder.build()
    }

    private fun isAudioMedia(uriString: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/", ignoreCase = true)) return true
        val ext = uriString.substringBefore('?').substringBefore('#')
            .substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "amr", "mid", "midi")
    }

    fun setVideoQueue(items: List<VideoQueueItem>, currentUri: String) {
        videoQueue = items
        currentQueueIndex = items.indexOfFirst { it.uri == currentUri }
        _state.update {
            it.copy(
                hasPreviousInQueue = currentQueueIndex > 0,
                hasNextInQueue = currentQueueIndex >= 0 && currentQueueIndex < items.lastIndex,
                queueIndex = currentQueueIndex,
                queueSize = items.size
            )
        }
    }

    fun setAudioOnlyMode(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        if (isVlcActive) {
            vlcEngine?.setAudioOnlyMode(enabled)
        } else {
            trackSelector?.let { selector ->
                applyQualityCapToSelector(selector, audioOnly = enabled)
            }
        }
        _state.update { it.copy(isAudioOnlyMode = enabled) }
        if (_state.value.currentUri != null) {
            PlaybackService.notifyVideoActive(context.applicationContext)
        }
    }

    fun playNextVideo(context: Context, startPositionMs: Long = 0L): Boolean {
        if (videoQueue.isEmpty() || currentQueueIndex < 0) return false
        val nextIdx = currentQueueIndex + 1
        if (nextIdx > videoQueue.lastIndex) return false
        return playQueueIndex(context, nextIdx, startPositionMs)
    }

    fun playQueueIndex(
        context: Context,
        index: Int,
        startPositionMs: Long = 0L,
        savedOffsetMs: Long = 0L,
        restoredExternalSub: ParsedSubtitleTrack? = null
    ): Boolean {
        if (index !in videoQueue.indices) return false
        val item = videoQueue[index]
        currentQueueIndex = index
        prepareAndPlay(
            context = context,
            uriString = item.uri,
            title = item.title,
            folderName = item.folderName,
            sizeBytes = item.sizeBytes,
            mimeType = item.mimeType,
            isOnline = item.isOnline,
            startPositionMs = startPositionMs,
            defaultSpeed = _state.value.playbackSpeed,
            savedOffsetMs = savedOffsetMs,
            restoredExternalSub = restoredExternalSub
        )
        setVideoQueue(videoQueue, item.uri)
        return true
    }

    fun setAiSubtitlesOverlayActive(active: Boolean) {
        if (isVlcActive && active) {
            vlcEngine?.setSuppressBuiltInSubtitles(true)
        }
    }

    fun playPreviousVideo(context: Context, startPositionMs: Long = 0L): Boolean {
        if (getCurrentPositionMs() > 4_000L && (videoQueue.isEmpty() || currentQueueIndex <= 0)) {
            seekTo(0L)
            return true
        }
        if (videoQueue.isEmpty() || currentQueueIndex <= 0) return false
        val prevIdx = currentQueueIndex - 1
        return playQueueIndex(context, prevIdx, startPositionMs)
    }

    fun prepareAndPlay(
        context: Context,
        uriString: String,
        title: String,
        folderName: String = "",
        sizeBytes: Long = 0L,
        mimeType: String = "video/mp4",
        isOnline: Boolean,
        customReferer: String? = null,
        startPositionMs: Long = 0L,
        defaultSpeed: Float = 1.0f,
        savedOffsetMs: Long = 0L,
        restoredExternalSub: ParsedSubtitleTrack? = null,
        startMuted: Boolean = false,
        startAudioOnly: Boolean = false,
        autoPlay: Boolean = true
    ) {
        MusicPlayerManager.pause()
        val sameMedia = _state.value.currentUri == uriString &&
            _state.value.customReferer == customReferer &&
            _state.value.errorMessage == null &&
            (isVlcActive || (exoPlayer?.playbackState ?: Player.STATE_IDLE) != Player.STATE_IDLE)

        if (sameMedia) {
            setMuted(startMuted)
            if (startAudioOnly) {
                setAudioOnlyMode(context, true)
            }
            if (isVlcActive) {
                if (vlcEngine?.isPlaying() != true) vlcEngine?.play()
            } else {
                val existing = getOrCreatePlayer(context)
                if (!existing.isPlaying) existing.play()
            }
            if (_state.value.isAudioOnlyMode) {
                PlaybackService.notifyVideoActive(context.applicationContext)
            }
            return
        }

        // Starting a fresh video: stop any prior LibVLC session and begin in HW mode
        // (auto-cascades HW -> HW+ -> SW(LibVLC) within milliseconds if 10-bit HEVC or unsupported codec)
        if (isVlcActive) {
            runCatching { vlcEngine?.stop() }
            isVlcActive = false
        }
        if (currentDecoderMode != VideoDecoderMode.HW) {
            runCatching { exoPlayer?.release() }
            exoPlayer = null
            trackSelector = null
            currentDecoderMode = VideoDecoderMode.HW
            playerGenerationCounter++
        }
        val player = getOrCreatePlayer(context)

        val cleanReferer = customReferer?.trim()?.takeIf { it.isNotEmpty() }
        http403FallbackStep = 0
        if (isOnline) {
            applyOnlineHttpHeaders(uriString, cleanReferer, strategyStep = 0)
        } else {
            activeHttpHeaders = emptyMap()
        }

        mimeFallbackStep = 0
        autoCodecFallbackDepth = 0
        val detectedMime = detectExplicitMimeType(uriString)
        lastForcedMimeType = detectedMime
        calibrationSession.clear()
        offsetUndoStack.clear()
        LiveAudioCaptureBuffer.resetSamples()

        val isVault = VaultItem.isVaultUri(uriString)
        val effectiveAudioOnly = !isVault && (startAudioOnly || isAudioMedia(uriString, mimeType))
        _state.update {
            it.copy(
                currentUri = uriString,
                title = title,
                folderName = if (isVault) "Lock Folder" else folderName,
                sizeBytes = sizeBytes,
                mimeType = mimeType,
                isOnline = isOnline,
                isVaultVideo = isVault,
                customReferer = cleanReferer,
                isBuffering = true,
                positionMs = startPositionMs,
                errorMessage = null,
                liveEmbeddedCues = emptyList(),
                capturedEmbeddedCues = emptyList(),
                extractedEmbeddedTracks = emptyList(),
                extractedEmbeddedSubtitleTrack = null,
                externalSubtitleTrack = restoredExternalSub,
                useExternalSubtitle = restoredExternalSub != null,
                subtitlesEnabled = true,
                subtitleOffsetMs = savedOffsetMs,
                canUndoSubtitleOffset = false,
                calibrationSampleCount = 0,
                lastSyncSummary = null,
                decoderMode = currentDecoderMode,
                isSoftwareDecoderActive = false,
                useVlcSoftwareEngine = false,
                playerGeneration = playerGenerationCounter,
                isMuted = startMuted,
                isAudioOnlyMode = effectiveAudioOnly,
                videoQualityTracks = emptyList(),
                isAutoVideoQuality = true
            )
        }

        runCatching {
            onlineSeekRecoveryAttempts = 0
            bufferingStallStartedAtMs = 0L
            pendingOnlineSeekTargetMs = -1L
            lastObservedBufferedPosMs = -1L
            // Use PREVIOUS_SYNC for online streams so big seeks (+30 min) always start cleanly
            // on a full I-frame keyframe with zero macroblock smearing.
            player.setSeekParameters(if (isOnline) SeekParameters.PREVIOUS_SYNC else SeekParameters.DEFAULT)
            val mediaItem = buildMediaItem(uriString, if (isVault) "Private Video" else title, detectedMime)
            player.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
            player.setPlaybackSpeed(defaultSpeed.coerceIn(0.25f, 4.0f))
            player.volume = if (startMuted) 0f else 1f
            trackSelector?.let { selector ->
                applyQualityCapToSelector(selector, audioOnly = effectiveAudioOnly)
            }
            player.prepare()
            player.playWhenReady = autoPlay
            if (_state.value.isAudioOnlyMode && autoPlay) {
                PlaybackService.notifyVideoActive(context.applicationContext)
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = err.localizedMessage ?: "Unable to start video playback."
                )
            }
        }
    }

    fun retryCurrentMedia(context: Context) {
        val st = _state.value
        val uri = st.currentUri ?: return
        _state.update { it.copy(errorMessage = null, isBuffering = true) }
        mimeFallbackStep = 0
        http403FallbackStep = 0
        autoCodecFallbackDepth = 0
        prepareAndPlay(
            context = context,
            uriString = uri,
            title = st.title,
            folderName = st.folderName,
            sizeBytes = st.sizeBytes,
            mimeType = st.mimeType,
            isOnline = st.isOnline,
            customReferer = st.customReferer,
            startPositionMs = st.positionMs,
            defaultSpeed = st.playbackSpeed,
            savedOffsetMs = st.subtitleOffsetMs,
            restoredExternalSub = st.externalSubtitleTrack
        )
    }

    private fun detectExplicitMimeType(uriString: String): String? {
        val lower = uriString.lowercase(Locale.ROOT)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        return when {
            pathOnly.endsWith(".m3u8") || lower.contains(".m3u8") || lower.contains("format=m3u8") ->
                MimeTypes.APPLICATION_M3U8
            pathOnly.endsWith(".mpd") || lower.contains(".mpd") || lower.contains("format=mpd") ->
                MimeTypes.APPLICATION_MPD
            else -> null // Auto-sniff MP4, MKV, WebM, TS, AVI, MOV, FLV seamlessly
        }
    }

    private fun buildMediaItem(uriString: String, title: String, explicitMimeType: String?): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(Uri.parse(uriString))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist("MS Player")
                    .build()
            )
        if (explicitMimeType != null) {
            builder.setMimeType(explicitMimeType)
        }
        return builder.build()
    }

    fun syncPositionTick() {
        if (isVlcActive) {
            val engine = vlcEngine ?: return
            runCatching {
                val pos = engine.getCurrentPositionMs().coerceAtLeast(0L)
                val dur = engine.getDurationMs().takeIf { it > 0L } ?: _state.value.durationMs
                val playing = engine.isPlaying()
                _state.update {
                    if (it.positionMs != pos || it.durationMs != dur || it.isPlaying != playing) {
                        it.copy(positionMs = pos, durationMs = dur, isPlaying = playing)
                    } else {
                        it
                    }
                }
            }
            return
        }
        val player = exoPlayer ?: return
        runCatching {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: _state.value.durationMs
            val isBuf = player.playbackState == Player.STATE_BUFFERING
            val curState = _state.value

            // Online Seek-Stall Recovery Watchdog: prevents infinite spinning after large seeks (+30 min)
            if (curState.isOnline && isBuf && player.playWhenReady && curState.currentUri != null) {
                val now = android.os.SystemClock.elapsedRealtime()
                val bufferedPos = player.bufferedPosition.coerceAtLeast(0L)
                if (bufferingStallStartedAtMs == 0L) {
                    bufferingStallStartedAtMs = now
                    lastObservedBufferedPosMs = bufferedPos
                } else if (bufferedPos > lastObservedBufferedPosMs + 1_500L) {
                    // Buffer is actively filling — reset stall clock
                    bufferingStallStartedAtMs = now
                    lastObservedBufferedPosMs = bufferedPos
                } else {
                    val recentlySeeked = (now - lastOnlineSeekTimeMs) <= 20_000L
                    val stallLimitMs = if (recentlySeeked) 6_500L else 11_000L
                    if ((now - bufferingStallStartedAtMs) >= stallLimitMs) {
                        val targetPos = if (pendingOnlineSeekTargetMs >= 0L) pendingOnlineSeekTargetMs else pos
                        if (onlineSeekRecoveryAttempts < 2) {
                            onlineSeekRecoveryAttempts++
                            bufferingStallStartedAtMs = now
                            lastObservedBufferedPosMs = -1L
                            Log.w(
                                "PlayerManager",
                                "Online buffering stalled at ${targetPos}ms; auto-recovering HTTP range stream (attempt $onlineSeekRecoveryAttempts)"
                            )
                            val uriStr = curState.currentUri
                            val mime = lastForcedMimeType ?: detectExplicitMimeType(uriStr)
                            val freshItem = buildMediaItem(uriStr, curState.title, mime)
                            player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
                            player.stop()
                            player.setMediaItem(freshItem, targetPos.coerceAtLeast(0L))
                            player.prepare()
                            player.playWhenReady = true
                        } else {
                            // Stop spinning endlessly after 2 failed recoveries and let user retry cleanly
                            bufferingStallStartedAtMs = 0L
                            player.playWhenReady = false
                            _state.update {
                                it.copy(
                                    isBuffering = false,
                                    isPlaying = false,
                                    errorMessage = "Stream buffer stalled after seeking. Tap Retry to resume from here."
                                )
                            }
                            return
                        }
                    }
                }
            } else {
                bufferingStallStartedAtMs = 0L
            }

            LiveAudioCaptureBuffer.updatePlaybackPosition(curState.currentUri, pos)
            _state.update {
                if (it.positionMs != pos || it.durationMs != dur || it.isPlaying != player.isPlaying || it.isBuffering != isBuf) {
                    it.copy(positionMs = pos, durationMs = dur, isPlaying = player.isPlaying, isBuffering = isBuf)
                } else {
                    it
                }
            }
        }
    }

    /**
     * Seamlessly restores video playback & decoder pipeline when the user returns to MS Player
     * after leaving the app or after a longer background delay (fixes stuck/frozen video on return).
     */
    fun onForegroundResume(context: Context, autoResume: Boolean) {
        appContext = context.applicationContext
        val cur = _state.value
        val uri = cur.currentUri ?: return
        if (SleepGuardManager.state.value.isSleepGuardLocked) return

        if (isVlcActive) {
            val engine = vlcEngine ?: return
            if (autoResume && !engine.isPlaying()) {
                runCatching { engine.play() }
            }
            return
        }

        val player = exoPlayer ?: return
        runCatching {
            val needsReprepare = player.playbackState == Player.STATE_IDLE || player.playerError != null
            if (needsReprepare) {
                val resumePos = cur.positionMs.coerceAtLeast(0L)
                val mime = lastForcedMimeType ?: detectExplicitMimeType(uri)
                val freshItem = buildMediaItem(uri, if (cur.isVaultVideo) "Private Video" else cur.title, mime)
                player.setSeekParameters(if (cur.isOnline) SeekParameters.PREVIOUS_SYNC else SeekParameters.DEFAULT)
                player.setMediaItem(freshItem, resumePos)
                player.prepare()
                player.playWhenReady = autoResume
                _state.update { it.copy(errorMessage = null, isBuffering = autoResume) }
            } else if (autoResume && !player.isPlaying) {
                MusicPlayerManager.pause()
                player.playWhenReady = true
                player.play()
            }
        }
    }

    fun togglePlayPause(context: Context? = null) {
        context?.let { appContext = it.applicationContext }
        if (isVlcActive) {
            val engine = vlcEngine ?: return
            if (engine.isPlaying()) {
                engine.pause()
            } else {
                if (SleepGuardManager.state.value.isSleepGuardLocked) return
                MusicPlayerManager.pause()
                engine.play()
            }
            if (_state.value.isAudioOnlyMode) {
                appContext?.let { PlaybackService.notifyVideoActive(it) }
            }
            return
        }
        val player = exoPlayer ?: return
        runCatching {
            if (player.isPlaying) {
                player.pause()
            } else {
                if (SleepGuardManager.state.value.isSleepGuardLocked) {
                    return
                }
                MusicPlayerManager.pause()
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                }
                player.play()
            }
            if (_state.value.isAudioOnlyMode) {
                appContext?.let { PlaybackService.notifyVideoActive(it) }
            }
        }
    }

    fun pause(context: Context? = null) {
        context?.let { appContext = it.applicationContext }
        if (isVlcActive) {
            runCatching { vlcEngine?.pause() }
        } else {
            runCatching { exoPlayer?.pause() }
        }
    }

    /**
     * Fully stops video playback when exiting VideoPlayerScreen or dismissing the PiP pop-up window.
     * Clears active video media so nothing continues playing in the background or shows ghost controls.
     */
    fun stopVideoPlayback(context: Context? = null) {
        context?.let { appContext = it.applicationContext }
        runCatching { vlcEngine?.stop() }
        isVlcActive = false
        runCatching {
            exoPlayer?.playWhenReady = false
            exoPlayer?.pause()
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
        }
        runCatching {
            trackSelector?.let { selector ->
                selector.parameters = selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .build()
            }
        }
        _state.update {
            PlaybackState(
                aspectRatioMode = it.aspectRatioMode,
                playbackSpeed = 1.0f,
                useVlcSoftwareEngine = false
            )
        }
        SleepGuardManager.onPlaybackPlayingChanged(false)
        appContext?.let { ctx ->
            if (!MusicPlayerManager.state.value.isPlaying) {
                PlaybackService.stopNotification(ctx)
            }
        }
    }

    /**
     * Immediately stops and clears player media if currently playing a Private Lock Folder video.
     * Prevents any private frame or metadata from persisting when the Vault locks!
     */
    fun stopAndClearIfVault() {
        if (_state.value.isVaultVideo) {
            runCatching { vlcEngine?.stop() }
            isVlcActive = false
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
            trackSelector?.let { selector ->
                selector.parameters = selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .build()
            }
            _state.update {
                PlaybackState(
                    aspectRatioMode = it.aspectRatioMode,
                    playbackSpeed = it.playbackSpeed,
                    useVlcSoftwareEngine = false
                )
            }
            appContext?.let {
                if (!MusicPlayerManager.state.value.isPlaying) {
                    PlaybackService.stopNotification(it)
                }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        if (isVlcActive) {
            val engine = vlcEngine ?: return
            val maxDur = engine.getDurationMs().takeIf { it > 0L } ?: Long.MAX_VALUE
            val target = positionMs.coerceIn(0L, maxDur)
            engine.seekTo(target)
            _state.update { it.copy(positionMs = target) }
            return
        }
        val player = exoPlayer ?: return
        val cur = _state.value
        val maxDur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, maxDur)
        val jumpMs = kotlin.math.abs(target - player.currentPosition)
        if (cur.isOnline) {
            lastOnlineSeekTimeMs = android.os.SystemClock.elapsedRealtime()
            pendingOnlineSeekTargetMs = target
            onlineSeekRecoveryAttempts = 0
            bufferingStallStartedAtMs = 0L
            lastObservedBufferedPosMs = -1L
            player.setSeekParameters(SeekParameters.PREVIOUS_SYNC)
            // For huge jumps (e.g., >= 5 minutes forward/backward on an online stream), if the target
            // is far outside the buffered window, cleanly re-request the HTTP range directly at target
            // so slow CDNs don't stall trying to drain old TCP buffers!
            val bufferedPos = player.bufferedPosition.coerceAtLeast(0L)
            val farOutsideBuffer = jumpMs >= 5 * 60_000L && (target > bufferedPos + 60_000L || target < player.currentPosition - 60_000L)
            val uriStr = cur.currentUri
            if (farOutsideBuffer && uriStr != null && player.playbackState != Player.STATE_IDLE) {
                val keepPlaying = player.playWhenReady || player.isPlaying
                val mime = lastForcedMimeType ?: detectExplicitMimeType(uriStr)
                val freshItem = buildMediaItem(uriStr, cur.title, mime)
                player.stop()
                player.setMediaItem(freshItem, target)
                player.prepare()
                player.playWhenReady = keepPlaying
                _state.update { it.copy(positionMs = target, isBuffering = true, errorMessage = null) }
                return
            }
        }
        LiveAudioCaptureBuffer.resetSamples()
        player.seekTo(target)
        _state.update { it.copy(positionMs = target) }
    }

    fun seekRelative(deltaMs: Long) {
        seekTo(getCurrentPositionMs() + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        if (kotlin.math.abs(_state.value.playbackSpeed - clamped) < 0.005f) return
        if (isVlcActive) {
            vlcEngine?.setSpeed(clamped)
        } else {
            exoPlayer?.playbackParameters = PlaybackParameters(clamped, 1.0f)
        }
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    /**
     * Extra Sound Booster (100% normal -> up to 200% amplified volume).
     * Works natively on BOTH LibVLC (`mp.volume = 100..200`) and Media3 ExoPlayer (`LoudnessEnhancer` up to +15 dB).
     */
    fun setVolumeBoostPercent(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        if (isVlcActive) {
            vlcEngine?.setVolumeBoostPercent(clamped)
        } else {
            exoPlayer?.let { applyExoVolumeBoost(it, clamped) }
        }
        _state.update { it.copy(volumeBoostPercent = clamped) }
    }

    fun setMuted(muted: Boolean) {
        if (isVlcActive) {
            vlcEngine?.setMuted(muted)
        } else {
            exoPlayer?.volume = if (muted) 0f else 1f
        }
        _state.update { it.copy(isMuted = muted) }
    }

    fun setCinemaEqPreset(preset: CinemaEqPreset) {
        _state.update { it.copy(cinemaEqPreset = preset) }
        val sessionId = exoPlayer?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
        if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
            cinemaAudioFx.applyPreset(sessionId, preset)
        }
    }

    private fun applyExoVolumeBoost(player: ExoPlayer, boostPercent: Int) {
        try {
            val sessionId = player.audioSessionId
            if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
            if (boostPercent <= 100) {
                loudnessEnhancer?.enabled = false
                loudnessEnhancer?.setTargetGain(0)
                return
            }
            val enhancer = loudnessEnhancer ?: android.media.audiofx.LoudnessEnhancer(sessionId).also {
                loudnessEnhancer = it
            }
            // +15 dB (1500 millibels) at 200% boost — clear, loud, distortion-guarded cinema amplification
            val gainMb = ((boostPercent - 100) * 15).coerceIn(0, 1500)
            enhancer.setTargetGain(gainMb)
            enhancer.enabled = true
        } catch (t: Throwable) {
            Log.w("PlayerManager", "LoudnessEnhancer unavailable on this audio session: ${t.message}")
        }
    }

    private fun releaseLoudnessEnhancer() {
        runCatching { loudnessEnhancer?.enabled = false }
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        cinemaAudioFx.release()
    }

    fun cycleAspectRatio(): AspectRatioMode {
        val modes = AspectRatioMode.entries
        val next = modes[(_state.value.aspectRatioMode.ordinal + 1) % modes.size]
        if (isVlcActive) {
            vlcEngine?.setAspectRatio(next)
        }
        _state.update { it.copy(aspectRatioMode = next) }
        return next
    }

    fun selectAudioTrack(option: MediaTrackOption) {
        if (isVlcActive) {
            option.vlcTrackId?.let { vlcEngine?.selectAudioTrack(it) }
            return
        }
        val selector = trackSelector ?: return
        val group = option.trackGroup ?: return
        selector.parameters = selector.buildUponParameters()
            .setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
            .build()
    }

    fun selectVideoQuality(option: MediaTrackOption?) {
        if (isVlcActive) return
        val selector = trackSelector ?: return
        if (option == null) {
            selector.parameters = selector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .build()
            _state.update { cur ->
                cur.copy(
                    isAutoVideoQuality = true,
                    videoQualityTracks = cur.videoQualityTracks.map { it.copy(isSelected = false) }
                )
            }
            return
        }
        val group = option.trackGroup ?: return
        selector.parameters = selector.buildUponParameters()
            .setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
            .build()
        _state.update { cur ->
            cur.copy(
                isAutoVideoQuality = false,
                videoQualityTracks = cur.videoQualityTracks.map { it.copy(isSelected = it.id == option.id) }
            )
        }
    }

    fun selectEmbeddedSubtitleTrack(option: MediaTrackOption, initialOffsetMs: Long = 0L) {
        val matchedExtracted = matchExtractedEmbeddedTrack(
            embeddedTracks = _state.value.embeddedSubtitleTracks,
            selectedOption = option,
            extractedTracks = _state.value.extractedEmbeddedTracks
        )
        if (isVlcActive) {
            val trackId = option.vlcTrackId ?: -1
            // If MS Player extracted text cues for this EXACT track, render via Compose overlay (supports Tap-to-Sync & AI Sub);
            // otherwise let LibVLC render this exact track natively (e.g. PGS/VobSub/DVB or non-extracted language)!
            vlcEngine?.selectSpuTrack(trackId, suppressBuiltIn = matchedExtracted != null)
        } else {
            val selector = trackSelector ?: return
            val group = option.trackGroup ?: return
            selector.parameters = selector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
                .build()
        }
        calibrationSession.clear()
        offsetUndoStack.clear()
        _state.update { cur ->
            val updatedSubList = cur.embeddedSubtitleTracks.map { tr ->
                tr.copy(isSelected = tr.id == option.id)
            }
            cur.copy(
                subtitlesEnabled = true,
                useExternalSubtitle = false,
                embeddedSubtitleTracks = updatedSubList,
                extractedEmbeddedSubtitleTrack = matchedExtracted,
                liveEmbeddedCues = emptyList(),
                capturedEmbeddedCues = emptyList(),
                subtitleOffsetMs = initialOffsetMs,
                canUndoSubtitleOffset = false,
                calibrationSampleCount = 0,
                lastSyncSummary = null
            )
        }
    }

    fun setExtractedEmbeddedTracks(
        videoUri: String,
        tracks: List<com.example.subtitle.ExtractedEmbeddedTrack>
    ) {
        var matchedActive: ParsedSubtitleTrack? = null
        var usingExternal = false
        _state.update { cur ->
            if (cur.currentUri != videoUri) return@update cur
            val selectedOpt = cur.embeddedSubtitleTracks.firstOrNull { it.isSelected }
            val matched = matchExtractedEmbeddedTrack(
                embeddedTracks = cur.embeddedSubtitleTracks,
                selectedOption = selectedOpt,
                extractedTracks = tracks
            )
            matchedActive = matched
            usingExternal = cur.useExternalSubtitle
            cur.copy(
                extractedEmbeddedTracks = tracks,
                extractedEmbeddedSubtitleTrack = matched
            )
        }
        if (isVlcActive) {
            vlcEngine?.setSuppressBuiltInSubtitles(matchedActive != null || usingExternal)
        }
    }

    internal fun matchExtractedEmbeddedTrack(
        embeddedTracks: List<MediaTrackOption>,
        selectedOption: MediaTrackOption?,
        extractedTracks: List<com.example.subtitle.ExtractedEmbeddedTrack>
    ): ParsedSubtitleTrack? {
        if (extractedTracks.isEmpty()) return null
        val preferredEnglish = extractedTracks.firstOrNull { ext ->
            val norm = normalizeIsoLang(ext.language)
            norm == "en" || ext.label.contains("english", ignoreCase = true)
        }
        if (selectedOption == null) {
            return (preferredEnglish ?: extractedTracks.first()).parsedTrack
        }

        // 1. Exact label + normalized language match
        val selNormLang = normalizeIsoLang(selectedOption.language)
        val selLabelClean = selectedOption.label.trim().lowercase(Locale.ROOT)
        extractedTracks.firstOrNull { ext ->
            ext.label.trim().lowercase(Locale.ROOT) == selLabelClean &&
                (selNormLang == null || normalizeIsoLang(ext.language) == selNormLang)
        }?.let { return it.parsedTrack }

        // 2. When extracted count matches embedded count 1-to-1, ordinal index is exact (handles multiple same-language tracks)
        val ordIdx = embeddedTracks.indexOfFirst { it.id == selectedOption.id }
        if (embeddedTracks.size == extractedTracks.size && ordIdx in extractedTracks.indices) {
            val candidate = extractedTracks[ordIdx]
            val candLang = normalizeIsoLang(candidate.language)
            if (selNormLang == null || candLang == null || candLang == selNormLang) {
                return candidate.parsedTrack
            }
        }

        // 3. Same-language occurrence index match (e.g. 2nd English or 1st Arabic track when bitmap tracks exist in between)
        if (selNormLang != null) {
            val sameLangEmbedded = embeddedTracks.filter { normalizeIsoLang(it.language) == selNormLang }
            val sameLangExtracted = extractedTracks.filter { normalizeIsoLang(it.language) == selNormLang }
            val langRank = sameLangEmbedded.indexOfFirst { it.id == selectedOption.id }
            if (langRank in sameLangExtracted.indices) {
                return sameLangExtracted[langRank].parsedTrack
            }
            sameLangExtracted.firstOrNull()?.let { return it.parsedTrack }
        }

        // 4. Label / language display-name token match (e.g. "Hindi • Full" vs "Hindi")
        val selTokens = selLabelClean.split("•", "-", "(", ")", "[", "]", " ")
            .map { it.trim() }
            .filter { it.length >= 3 && it != "subtitle" && it != "track" }
        if (selTokens.isNotEmpty()) {
            extractedTracks.firstOrNull { ext ->
                val extLabel = ext.label.lowercase(Locale.ROOT)
                selTokens.any { tok -> extLabel.contains(tok) }
            }?.let { return it.parsedTrack }
        }

        // 5. IMPORTANT: Never fall back to English when user explicitly chose a DIFFERENT embedded track!
        // Returning null lets ExoPlayer's live onCues() / SubtitleView or LibVLC render the EXACT chosen track!
        return null
    }

    private fun normalizeIsoLang(raw: String?): String? {
        val code = raw?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_')
            ?.takeIf { it.isNotBlank() && it != "und" } ?: return null
        return ISO3_TO_ISO1[code] ?: code
    }

    private val ISO3_TO_ISO1 = mapOf(
        "eng" to "en", "ben" to "bn", "hin" to "hi", "urd" to "ur", "ara" to "ar",
        "spa" to "es", "fre" to "fr", "fra" to "fr", "por" to "pt", "rus" to "ru",
        "chi" to "zh", "zho" to "zh", "jpn" to "ja", "kor" to "ko", "tur" to "tr",
        "ind" to "id", "may" to "ms", "msa" to "ms", "tha" to "th", "vie" to "vi",
        "ger" to "de", "deu" to "de", "ita" to "it", "per" to "fa", "fas" to "fa",
        "tam" to "ta", "tel" to "te", "mar" to "mr", "guj" to "gu", "kan" to "kn",
        "tgl" to "tl", "fil" to "tl", "pol" to "pl", "dut" to "nl", "nld" to "nl",
        "ukr" to "uk", "gre" to "el", "ell" to "el", "heb" to "he", "swa" to "sw",
        "cze" to "cs", "ces" to "cs", "swe" to "sv", "rum" to "ro", "ron" to "ro",
        "hun" to "hu", "fin" to "fi", "dan" to "da", "nor" to "no", "nob" to "no",
        "hrv" to "hr", "bul" to "bg", "slo" to "sk", "slk" to "sk", "slv" to "sl",
        "lit" to "lt", "lav" to "lv", "est" to "et", "alb" to "sq", "sqi" to "sq",
        "geo" to "ka", "kat" to "ka", "mac" to "mk", "mkd" to "mk", "wel" to "cy",
        "cym" to "cy", "gle" to "ga", "ice" to "is", "isl" to "is", "cat" to "ca",
        "glg" to "gl", "epo" to "eo", "afr" to "af", "bel" to "be", "hat" to "ht",
        "mlt" to "mt", "mal" to "ml", "pan" to "pa", "nep" to "ne", "sin" to "si",
        "mya" to "my", "bur" to "my", "khm" to "km"
    )

    fun disableSubtitles() {
        if (isVlcActive) {
            vlcEngine?.setSuppressBuiltInSubtitles(true)
        } else {
            trackSelector?.let { selector ->
                selector.parameters = selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
        }
        _state.update { it.copy(subtitlesEnabled = false) }
    }

    fun attachExternalSubtitle(track: ParsedSubtitleTrack, initialOffsetMs: Long = 0L) {
        if (isVlcActive) {
            vlcEngine?.setSuppressBuiltInSubtitles(true)
        } else {
            trackSelector?.let { selector ->
                selector.parameters = selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }
        }
        calibrationSession.clear()
        offsetUndoStack.clear()
        _state.update {
            it.copy(
                externalSubtitleTrack = track,
                useExternalSubtitle = true,
                subtitlesEnabled = true,
                subtitleOffsetMs = initialOffsetMs,
                canUndoSubtitleOffset = false,
                calibrationSampleCount = 0,
                lastSyncSummary = null
            )
        }
    }

    private fun pushUndoOffset(previousOffsetMs: Long) {
        if (offsetUndoStack.lastOrNull() != previousOffsetMs) {
            offsetUndoStack.addLast(previousOffsetMs)
            if (offsetUndoStack.size > 20) {
                offsetUndoStack.removeFirst()
            }
        }
    }

    fun setSubtitleOffset(
        offsetMs: Long,
        recordUndo: Boolean = true,
        clearCalibration: Boolean = false
    ) {
        val prev = _state.value.subtitleOffsetMs
        if (recordUndo && prev != offsetMs) {
            pushUndoOffset(prev)
        }
        if (clearCalibration) {
            calibrationSession.clear()
        }
        _state.update {
            it.copy(
                subtitleOffsetMs = offsetMs,
                canUndoSubtitleOffset = offsetUndoStack.isNotEmpty(),
                calibrationSampleCount = if (clearCalibration) 0 else it.calibrationSampleCount,
                lastSyncSummary = if (clearCalibration) null else it.lastSyncSummary
            )
        }
    }

    fun adjustSubtitleOffset(deltaMs: Long) {
        val prev = _state.value.subtitleOffsetMs
        pushUndoOffset(prev)
        val updated = prev + deltaMs
        _state.update {
            it.copy(
                subtitleOffsetMs = updated,
                canUndoSubtitleOffset = offsetUndoStack.isNotEmpty(),
                lastSyncSummary = "${SubtitleSyncEngine.formatOffsetMs(updated)} (${SubtitleSyncEngine.formatOffsetSeconds(updated)})"
            )
        }
    }

    /**
     * Universal Tap-to-Sync with Multi-Tap Calibration Refinement:
     * - Records exact ExoPlayer playback timestamp.
     * - Compares against tapped subtitle word/line timestamp.
     * - Refines accuracy across multiple consistent taps.
     * - Shifts the entire subtitle track instantaneously without restarting playback.
     */
    fun applyTapSync(targetOriginalMs: Long, label: String): CalibrationResult {
        val prev = _state.value.subtitleOffsetMs
        pushUndoOffset(prev)
        val currentPlaybackMs = getCurrentPositionMs()
        val result = calibrationSession.recordTap(
            currentPlaybackMs = currentPlaybackMs,
            targetOriginalMs = targetOriginalMs,
            label = label
        )
        val summary = buildString {
            append(SubtitleSyncEngine.formatOffsetMs(result.appliedOffsetMs))
            append(" (")
            append(SubtitleSyncEngine.formatOffsetSeconds(result.appliedOffsetMs))
            append(")")
            if (result.sampleCount > 1) {
                append(" • ${result.sampleCount}x")
            }
        }
        _state.update {
            it.copy(
                subtitleOffsetMs = result.appliedOffsetMs,
                canUndoSubtitleOffset = offsetUndoStack.isNotEmpty(),
                calibrationSampleCount = result.sampleCount,
                lastSyncSummary = summary
            )
        }
        return result
    }

    fun applyAudioMatchOffset(newOffsetMs: Long, matchedLabel: String) {
        val prev = _state.value.subtitleOffsetMs
        pushUndoOffset(prev)
        val summary = "$matchedLabel → ${SubtitleSyncEngine.formatOffsetMs(newOffsetMs)} (${SubtitleSyncEngine.formatOffsetSeconds(newOffsetMs)})"
        _state.update {
            it.copy(
                subtitleOffsetMs = newOffsetMs,
                canUndoSubtitleOffset = offsetUndoStack.isNotEmpty(),
                lastSyncSummary = summary
            )
        }
    }

    fun undoSubtitleOffset(): Long? {
        val previous = offsetUndoStack.removeLastOrNull() ?: return null
        _state.update {
            it.copy(
                subtitleOffsetMs = previous,
                canUndoSubtitleOffset = offsetUndoStack.isNotEmpty(),
                lastSyncSummary = "${SubtitleSyncEngine.formatOffsetMs(previous)} (${SubtitleSyncEngine.formatOffsetSeconds(previous)})"
            )
        }
        return previous
    }

    fun resetSubtitleOffset() {
        val prev = _state.value.subtitleOffsetMs
        if (prev != 0L) {
            pushUndoOffset(prev)
        }
        calibrationSession.clear()
        _state.update {
            it.copy(
                subtitleOffsetMs = 0L,
                canUndoSubtitleOffset = offsetUndoStack.isNotEmpty(),
                calibrationSampleCount = 0,
                lastSyncSummary = null
            )
        }
    }

    private fun updateAvailableTracks(tracks: Tracks) {
        val audioList = mutableListOf<MediaTrackOption>()
        val subList = mutableListOf<MediaTrackOption>()
        val videoList = mutableListOf<MediaTrackOption>()
        val hasVideoOverride = trackSelector?.parameters?.overrides?.values?.any {
            it.type == C.TRACK_TYPE_VIDEO
        } == true

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (trackIdx in 0 until group.length) {
                        if (!group.isTrackSupported(trackIdx)) continue
                        val format = group.getTrackFormat(trackIdx)
                        val height = format.height.coerceAtLeast(0)
                        val width = format.width.coerceAtLeast(0)
                        val shortSide = if (height > 0 && width > 0) minOf(height, width) else height
                        val displayHeight = if (shortSide > 0) shortSide else height
                        val bitrateKbps = if (format.bitrate > 0) format.bitrate / 1000 else 0
                        val qualName = when {
                            displayHeight >= 2160 -> "2160p 4K"
                            displayHeight >= 1440 -> "1440p 2K"
                            displayHeight >= 1080 -> "1080p Full HD"
                            displayHeight >= 720 -> "720p HD"
                            displayHeight >= 540 -> "540p"
                            displayHeight >= 480 -> "480p SD"
                            displayHeight >= 360 -> "360p"
                            displayHeight >= 240 -> "240p"
                            displayHeight > 0 -> "${displayHeight}p"
                            else -> format.label?.takeIf { it.isNotBlank() } ?: "Video Track ${videoList.size + 1}"
                        }
                        val bitrateTag = when {
                            bitrateKbps >= 1000 -> String.format(Locale.US, "%.1f Mbps", bitrateKbps / 1000.0)
                            bitrateKbps > 0 -> "$bitrateKbps kbps"
                            else -> null
                        }
                        val label = listOfNotNull(qualName, bitrateTag).joinToString(" • ")
                        videoList.add(
                            MediaTrackOption(
                                id = "video_${groupIdx}_$trackIdx",
                                label = label,
                                language = null,
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                isSelected = group.isTrackSelected(trackIdx),
                                trackGroup = group.mediaTrackGroup,
                                resolutionHeight = displayHeight,
                                bitrateKbps = bitrateKbps
                            )
                        )
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    for (trackIdx in 0 until group.length) {
                        val format = group.getTrackFormat(trackIdx)
                        val lang = format.language?.takeIf { it != "und" }
                        val langDisplay = lang?.let { Locale.forLanguageTag(it).displayLanguage }
                        val channels = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                        val label = listOfNotNull(
                            format.label?.takeIf { it.isNotBlank() },
                            langDisplay?.takeIf { it.isNotBlank() },
                            channels.takeIf { it.isNotBlank() }
                        ).distinct().joinToString(" • ").ifBlank { "Audio Track ${audioList.size + 1}" }
                        audioList.add(
                            MediaTrackOption(
                                id = "audio_${groupIdx}_$trackIdx",
                                label = label,
                                language = lang,
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                isSelected = group.isTrackSelected(trackIdx),
                                trackGroup = group.mediaTrackGroup
                            )
                        )
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (trackIdx in 0 until group.length) {
                        val format = group.getTrackFormat(trackIdx)
                        val lang = format.language?.takeIf { it != "und" }
                        val langDisplay = lang?.let { Locale.forLanguageTag(it).displayLanguage }
                        val label = listOfNotNull(
                            format.label?.takeIf { it.isNotBlank() },
                            langDisplay?.takeIf { it.isNotBlank() }
                        ).distinct().joinToString(" • ").ifBlank { "Subtitle ${subList.size + 1}" }
                        subList.add(
                            MediaTrackOption(
                                id = "sub_${groupIdx}_$trackIdx",
                                label = label,
                                language = lang,
                                groupIndex = groupIdx,
                                trackIndex = trackIdx,
                                isSelected = group.isTrackSelected(trackIdx),
                                trackGroup = group.mediaTrackGroup
                            )
                        )
                    }
                }
            }
        }

        val sortedVideoList = videoList.sortedWith(
            compareByDescending<MediaTrackOption> { it.resolutionHeight }
                .thenByDescending { it.bitrateKbps }
        )

        _state.update { cur ->
            val selectedSub = subList.firstOrNull { it.isSelected }
            val matchedExtracted = matchExtractedEmbeddedTrack(
                embeddedTracks = subList,
                selectedOption = selectedSub,
                extractedTracks = cur.extractedEmbeddedTracks
            )
            cur.copy(
                audioTracks = audioList,
                videoQualityTracks = sortedVideoList,
                isAutoVideoQuality = !hasVideoOverride,
                embeddedSubtitleTracks = subList,
                extractedEmbeddedSubtitleTrack = matchedExtracted
            )
        }
    }

    fun getCurrentPositionMs(): Long {
        if (isVlcActive) {
            return vlcEngine?.getCurrentPositionMs()?.coerceAtLeast(0L) ?: _state.value.positionMs
        }
        return exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
    }
}
