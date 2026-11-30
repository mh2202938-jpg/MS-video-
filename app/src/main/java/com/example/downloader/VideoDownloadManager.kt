package com.example.downloader

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.nio.ByteBuffer
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.example.MainActivity
import com.example.R
import com.example.data.DownloadedVideoEntity
import com.example.data.VideoUrlNormalizer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    CANCELLED,
    FAILED
}

data class ActiveVideoDownload(
    val id: String,
    val title: String,
    val url: String,
    val referer: String?,
    val mimeType: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val activeThreads: Int = 1,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val errorMessage: String? = null,
    val savedUri: String? = null,
    val tempFilePath: String,
    val qualityLabel: String? = null,
    val targetTranscodeHeight: Int? = null,
    val isAudioOnly: Boolean = false,
    val targetAudioBitrateKbps: Int? = null,
    val statusDetail: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt()
}

data class DownloadEligibility(
    val canDownload: Boolean,
    val reason: String? = null
)

data class DownloadQualityProbeResult(
    val title: String?,
    val platform: VideoPlatform,
    val referer: String?,
    val options: List<DownloadQualityOption> = emptyList(),
    val errorReason: String? = null,
    val openInBrowserUrl: String? = null
)

/**
 * High-Speed Multi-Segment Turbo HTTP/HTTPS Video Downloader for MS Player.
 *
 * Performance & Reliability:
 * - Probes target server for HTTP Range support and Content-Length.
 * - Uses up to 6 parallel HTTP Range streams with 256 KB I/O buffers to maximize full
 *   mobile SIM (4G/5G) and Wi-Fi bandwidth without artificial throttling.
 * - Automatically persists per-segment progress in a lightweight sidecar file so Pause/Resume
 *   continues multi-segment downloads cleanly without losing downloaded bytes.
 * - Seamlessly falls back to high-speed 256 KB single-stream when servers do not support ranges.
 * - Saves completed videos directly to public Movies/MS Player Downloads.
 */
class VideoDownloadManager(
    private val context: Context,
    private val onDownloadCompleted: suspend (DownloadedVideoEntity) -> Unit
) {
    companion object {
        const val DOWNLOADS_SUBFOLDER = "MS Player Downloads"
        const val AUDIO_DOWNLOADS_SUBFOLDER = "MS Player Audio"
        const val TURBO_SEGMENT_COUNT = 6
        const val MIN_MULTIPART_SIZE_BYTES = 2L * 1024L * 1024L // 2 MB
        const val ACTION_PAUSE_DOWNLOAD = "com.example.downloader.ACTION_PAUSE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "com.example.downloader.ACTION_RESUME_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.example.downloader.ACTION_CANCEL_DOWNLOAD"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"

        private const val IO_BUFFER_BYTES = 256 * 1024 // 256 KB high-throughput buffer
        private const val CHANNEL_ID = "ms_player_downloads"
        private const val CHANNEL_PROGRESS_ID = "ms_player_downloads_progress"
        private const val MAX_REDIRECTS = 6
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private val DIRECT_VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "m4v", "avi", "3gp", "ts")
        private val DIRECT_AUDIO_EXTENSIONS = setOf("m4a", "mp3", "aac", "ogg", "flac", "wav")
        private val PROTECTED_DRM_HINTS = listOf("widevine", "playready", "fairplay", "drm", "license", "clearkey")

        @Volatile
        private var activeInstance: VideoDownloadManager? = null

        fun handleNotificationAction(context: Context, action: String, downloadId: String) {
            val mgr = activeInstance
            if (mgr == null) {
                if (action == ACTION_CANCEL_DOWNLOAD) {
                    runCatching {
                        NotificationManagerCompat.from(context).cancel(8200 + (downloadId.hashCode() and 0x0FFF))
                    }
                }
                return
            }
            when (action) {
                ACTION_PAUSE_DOWNLOAD -> mgr.pauseDownload(downloadId)
                ACTION_RESUME_DOWNLOAD -> mgr.resumeDownload(downloadId)
                ACTION_CANCEL_DOWNLOAD -> mgr.cancelDownload(downloadId)
            }
        }

        fun checkDownloadEligibility(rawUrl: String?): DownloadEligibility {
            if (rawUrl.isNullOrBlank()) {
                return DownloadEligibility(false, "No video URL provided.")
            }
            val normalized = VideoUrlNormalizer.extractAndNormalize(rawUrl)
                ?: return DownloadEligibility(false, "Only valid HTTP or HTTPS video URLs can be downloaded.")
            val url = normalized.playableUrl
            val lower = url.lowercase(Locale.US)
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                return DownloadEligibility(false, "Only HTTP and HTTPS direct links are supported.")
            }
            if (PROTECTED_DRM_HINTS.any { lower.contains(it) }) {
                return DownloadEligibility(false, "Protected or DRM-restricted streams cannot be downloaded.")
            }
            if (lower.contains(".m3u8") || lower.contains(".mpd")) {
                return DownloadEligibility(
                    false,
                    "Adaptive HLS/DASH streams can be played directly in MS Player; direct file download supports standard MP4/MKV/WebM/MOV files."
                )
            }
            return DownloadEligibility(true)
        }

        fun sanitizeFileName(rawTitle: String, fallbackExt: String = "mp4"): String {
            val base = rawTitle
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                .trim()
                .take(80)
                .ifBlank { "MS_Video_${System.currentTimeMillis()}" }
            val ext = base.substringAfterLast('.', "").lowercase(Locale.US)
            return if (ext in DIRECT_VIDEO_EXTENSIONS || ext in DIRECT_AUDIO_EXTENSIONS) base else "$base.$fallbackExt"
        }

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return "0 KB/s"
            val mb = bytesPerSec / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.2f MB/s", mb)
            } else {
                String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
            }
        }
    }

    private data class RemoteProbe(
        val finalUrl: String,
        val totalBytes: Long,
        val supportsRanges: Boolean,
        val contentType: String
    )

    private data class SegmentRange(
        val start: Long,
        val end: Long,
        var downloaded: Long
    ) {
        val length: Long get() = (end - start) + 1L
        val isComplete: Boolean get() = downloaded >= length
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val _downloads = MutableStateFlow<List<ActiveVideoDownload>>(emptyList())
    val downloads: StateFlow<List<ActiveVideoDownload>> = _downloads.asStateFlow()

    private val stagingDir: File
        get() = File(context.cacheDir, "ms_downloads_staging").apply { mkdirs() }

    init {
        activeInstance = this
    }

    private fun metaFileFor(tempFile: File): File = File("${tempFile.absolutePath}.segments")

    /**
     * Probes available real video quality options (and live Content-Length file sizes) for a link
     * BEFORE downloading so the user can choose exact resolution (1080p / 720p / 480p / 360p / Original).
     */
    suspend fun probeDownloadQualities(
        rawUrl: String,
        customReferer: String? = null
    ): DownloadQualityProbeResult = withContext(Dispatchers.IO) {
        val platform = SocialVideoLinkResolver.detectPlatform(rawUrl)
        when (val resolved = SocialVideoLinkResolver.resolve(rawUrl, customReferer)) {
            is VideoResolutionResult.RestrictedOrUnsupported -> {
                DownloadQualityProbeResult(
                    title = null,
                    platform = resolved.platform,
                    referer = customReferer,
                    options = emptyList(),
                    errorReason = resolved.reason,
                    openInBrowserUrl = resolved.openInBrowserUrl
                )
            }
            is VideoResolutionResult.DirectMedia -> {
                val baseOptions = resolved.qualityOptions.ifEmpty {
                    val h = SocialVideoLinkResolver.inferResolutionHeightFromUrl(resolved.mediaUrl)
                    listOf(
                        DownloadQualityOption(
                            id = "original",
                            label = if (h > 0) "${SocialVideoLinkResolver.qualityLabelForHeight(h)} (Original)" else "Original Quality",
                            resolutionHeight = h,
                            mediaUrl = resolved.mediaUrl,
                            referer = resolved.referer ?: customReferer,
                            mimeType = resolved.mimeType,
                            badge = SocialVideoLinkResolver.qualityBadgeForHeight(h) ?: "ORIGINAL",
                            isDirectServerVariant = true
                        )
                    )
                }.take(5)

                // Probe real Content-Length file size for each discovered server variant in parallel
                val probedOptions = coroutineScope {
                    baseOptions.map { opt ->
                        async(Dispatchers.IO) {
                            val probe = withTimeoutOrNull(4_500L) {
                                runCatching {
                                    probeRemoteFile(opt.mediaUrl, opt.referer ?: resolved.referer ?: customReferer)
                                }.getOrNull()
                            }
                            if (probe != null && !probe.contentType.contains("text/html")) {
                                val resolvedMime = probe.contentType.substringBefore(';')
                                    .takeIf { it.startsWith("video/") } ?: opt.mimeType
                                opt.copy(
                                    mediaUrl = probe.finalUrl,
                                    fileSizeBytes = probe.totalBytes,
                                    mimeType = resolvedMime
                                )
                            } else {
                                opt
                            }
                        }
                    }.awaitAll()
                }

                // Build Audio Quality tiers (320 kbps High, 192 kbps Standard, 128 kbps Data Saver)
                val highAudioSource = probedOptions.first()
                val lowAudioSource = probedOptions.lastOrNull() ?: probedOptions.first()
                val alreadyAudio = guessExtension(lowAudioSource.mediaUrl) in DIRECT_AUDIO_EXTENSIONS
                val audioOptions = if (alreadyAudio) {
                    val extLabel = guessExtension(lowAudioSource.mediaUrl).uppercase(Locale.US)
                    listOf(
                        DownloadQualityOption(
                            id = "opt_audio_original",
                            label = "Direct Audio ($extLabel) • Original",
                            resolutionHeight = 0,
                            mediaUrl = lowAudioSource.mediaUrl,
                            referer = lowAudioSource.referer ?: resolved.referer ?: customReferer,
                            mimeType = guessMimeFromExt(guessExtension(lowAudioSource.mediaUrl)),
                            fileSizeBytes = lowAudioSource.fileSizeBytes,
                            bitrateKbps = 320,
                            badge = "ORIGINAL AUDIO",
                            isDirectServerVariant = true,
                            targetTranscodeHeight = null,
                            isAudioOnly = true
                        ),
                        DownloadQualityOption(
                            id = "opt_audio_192",
                            label = "Audio Standard (192 kbps)",
                            resolutionHeight = 0,
                            mediaUrl = lowAudioSource.mediaUrl,
                            referer = lowAudioSource.referer ?: resolved.referer ?: customReferer,
                            mimeType = "audio/mp4",
                            fileSizeBytes = -1L,
                            bitrateKbps = 192,
                            badge = "192 KBPS",
                            isDirectServerVariant = false,
                            targetTranscodeHeight = null,
                            isAudioOnly = true
                        ),
                        DownloadQualityOption(
                            id = "opt_audio_128",
                            label = "Audio Saver (128 kbps)",
                            resolutionHeight = 0,
                            mediaUrl = lowAudioSource.mediaUrl,
                            referer = lowAudioSource.referer ?: resolved.referer ?: customReferer,
                            mimeType = "audio/mp4",
                            fileSizeBytes = -1L,
                            bitrateKbps = 128,
                            badge = "128 KBPS",
                            isDirectServerVariant = false,
                            targetTranscodeHeight = null,
                            isAudioOnly = true
                        )
                    )
                } else {
                    listOf(
                        DownloadQualityOption(
                            id = "opt_audio_320",
                            label = "Audio High (320 kbps)",
                            resolutionHeight = 0,
                            mediaUrl = highAudioSource.mediaUrl,
                            referer = highAudioSource.referer ?: resolved.referer ?: customReferer,
                            mimeType = "audio/mp4",
                            fileSizeBytes = -1L,
                            bitrateKbps = 320,
                            badge = "320 KBPS",
                            isDirectServerVariant = false,
                            targetTranscodeHeight = null,
                            isAudioOnly = true
                        ),
                        DownloadQualityOption(
                            id = "opt_audio_192",
                            label = "Audio Standard (192 kbps)",
                            resolutionHeight = 0,
                            mediaUrl = lowAudioSource.mediaUrl,
                            referer = lowAudioSource.referer ?: resolved.referer ?: customReferer,
                            mimeType = "audio/mp4",
                            fileSizeBytes = -1L,
                            bitrateKbps = 192,
                            badge = "192 KBPS",
                            isDirectServerVariant = false,
                            targetTranscodeHeight = null,
                            isAudioOnly = true
                        ),
                        DownloadQualityOption(
                            id = "opt_audio_128",
                            label = "Audio Data Saver (128 kbps)",
                            resolutionHeight = 0,
                            mediaUrl = lowAudioSource.mediaUrl,
                            referer = lowAudioSource.referer ?: resolved.referer ?: customReferer,
                            mimeType = "audio/mp4",
                            fileSizeBytes = -1L,
                            bitrateKbps = 128,
                            badge = "128 KBPS",
                            isDirectServerVariant = false,
                            targetTranscodeHeight = null,
                            isAudioOnly = true
                        )
                    )
                }

                val finalOptions = if (probedOptions.size >= 2) {
                    probedOptions + audioOptions
                } else {
                    val orig = probedOptions.first()
                    val sourceH = orig.resolutionHeight
                    buildList {
                        add(orig)
                        val resizeTiers = listOf(
                            Triple(720, "720p HD", "HD"),
                            Triple(480, "480p SD", "SD"),
                            Triple(360, "360p Standard", "DATA SAVER")
                        )
                        for ((h, lbl, badge) in resizeTiers) {
                            if (sourceH <= 0 || h < sourceH) {
                                add(
                                    orig.copy(
                                        id = "opt_${h}p",
                                        label = lbl,
                                        resolutionHeight = h,
                                        fileSizeBytes = -1L,
                                        badge = badge,
                                        isDirectServerVariant = false,
                                        targetTranscodeHeight = h
                                    )
                                )
                            }
                        }
                        addAll(audioOptions)
                    }
                }

                DownloadQualityProbeResult(
                    title = resolved.title,
                    platform = resolved.platform,
                    referer = resolved.referer ?: customReferer,
                    options = finalOptions
                )
            }
        }
    }

    fun startDownload(
        rawUrl: String,
        title: String? = null,
        referer: String? = null,
        qualityLabel: String? = null,
        targetTranscodeHeight: Int? = null,
        isAudioOnly: Boolean = false,
        targetAudioBitrateKbps: Int? = null
    ): Result<String> {
        val eligibility = checkDownloadEligibility(rawUrl)
        if (!eligibility.canDownload) {
            return Result.failure(IllegalArgumentException(eligibility.reason ?: "Unsupported download URL"))
        }
        val normalized = VideoUrlNormalizer.extractAndNormalize(rawUrl)
            ?: return Result.failure(IllegalArgumentException("Invalid video URL"))

        val resolvedAudioKbps = targetAudioBitrateKbps ?: if (isAudioOnly && qualityLabel != null) {
            Regex("(\\d{2,3})\\s*kbps", RegexOption.IGNORE_CASE)
                .find(qualityLabel)?.groupValues?.getOrNull(1)?.toIntOrNull()
        } else null

        val id = "dl_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val urlExt = guessExtension(normalized.playableUrl)
        val ext = when {
            isAudioOnly && urlExt in DIRECT_AUDIO_EXTENSIONS && resolvedAudioKbps == null -> urlExt
            isAudioOnly && urlExt in DIRECT_AUDIO_EXTENSIONS && qualityLabel?.contains("Original", ignoreCase = true) == true -> urlExt
            isAudioOnly -> "m4a"
            targetTranscodeHeight != null -> "mp4"
            else -> urlExt
        }
        val rawName = title?.takeIf { it.isNotBlank() } ?: normalized.suggestedTitle
        val strippedStem = rawName.let { name ->
            val currentExt = name.substringAfterLast('.', "").lowercase(Locale.US)
            if (currentExt in DIRECT_VIDEO_EXTENSIONS || currentExt in DIRECT_AUDIO_EXTENSIONS) {
                name.substringBeforeLast('.')
            } else {
                name
            }
        }
        val taggedName = when {
            isAudioOnly -> {
                val kbpsSuffix = resolvedAudioKbps?.let { "_${it}kbps" }.orEmpty()
                if (strippedStem.contains("Audio", ignoreCase = true)) "$strippedStem$kbpsSuffix.$ext" else "${strippedStem}_Audio$kbpsSuffix.$ext"
            }
            targetTranscodeHeight != null && !rawName.contains("${targetTranscodeHeight}p", ignoreCase = true) -> {
                "${strippedStem}_${targetTranscodeHeight}p.$ext"
            }
            else -> rawName
        }
        val cleanTitle = sanitizeFileName(taggedName, ext)
        val tempFile = File(stagingDir, "$id.part")

        val item = ActiveVideoDownload(
            id = id,
            title = cleanTitle,
            url = normalized.playableUrl,
            referer = referer?.trim()?.takeIf { it.isNotBlank() },
            mimeType = guessMimeFromExt(ext),
            status = DownloadStatus.QUEUED,
            tempFilePath = tempFile.absolutePath,
            qualityLabel = qualityLabel?.takeIf { it.isNotBlank() } ?: if (isAudioOnly) "Audio High (320 kbps)" else null,
            targetTranscodeHeight = if (isAudioOnly) null else targetTranscodeHeight,
            isAudioOnly = isAudioOnly,
            targetAudioBitrateKbps = if (isAudioOnly) resolvedAudioKbps else null
        )
        _downloads.update { listOf(item) + it }
        launchDownloadJob(id)
        return Result.success(id)
    }

    fun pauseDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        val current = _downloads.value.firstOrNull { it.id == id }
        updateItem(id) {
            if (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED) {
                it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
            } else it
        }
        if (current != null) {
            postPausedNotification(id, current.title, current.downloadedBytes, current.totalBytes)
        }
    }

    fun resumeDownload(id: String) {
        val current = _downloads.value.firstOrNull { it.id == id } ?: return
        if (current.status == DownloadStatus.PAUSED || current.status == DownloadStatus.FAILED) {
            updateItem(id) { it.copy(status = DownloadStatus.QUEUED, errorMessage = null) }
            launchDownloadJob(id)
        }
    }

    fun cancelDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        cancelProgressNotification(id)
        val item = _downloads.value.firstOrNull { it.id == id }
        if (item != null) {
            val part = File(item.tempFilePath)
            runCatching { part.delete() }
            runCatching { metaFileFor(part).delete() }
        }
        updateItem(id) {
            it.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L)
        }
    }

    fun dismissDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        cancelProgressNotification(id)
        val item = _downloads.value.firstOrNull { it.id == id }
        if (item != null && item.status != DownloadStatus.COMPLETED) {
            val part = File(item.tempFilePath)
            runCatching { part.delete() }
            runCatching { metaFileFor(part).delete() }
        }
        _downloads.update { list -> list.filterNot { it.id == id } }
    }

    private fun launchDownloadJob(id: String) {
        activeJobs[id]?.cancel()
        val job = scope.launch {
            val snapshot = _downloads.value.firstOrNull { it.id == id } ?: return@launch
            val tempFile = File(snapshot.tempFilePath)
            tempFile.parentFile?.mkdirs()

            val detectedPlatform = SocialVideoLinkResolver.detectPlatform(snapshot.url)
            updateItem(id) {
                it.copy(
                    status = DownloadStatus.DOWNLOADING,
                    errorMessage = null
                )
            }
            postProgressNotification(id, snapshot.title, 0L, snapshot.totalBytes, 0L)

            try {
                var targetUrl = snapshot.url
                var targetReferer = snapshot.referer
                var resolvedTitle = snapshot.title

                // If link is a social/web page (Facebook, TikTok, Instagram, X, Reddit, Vimeo, etc.),
                // resolve its public direct video stream first!
                val needsSocialResolve = !SocialVideoLinkResolver.isDirectMediaUrl(targetUrl) ||
                    detectedPlatform in setOf(
                        VideoPlatform.FACEBOOK,
                        VideoPlatform.TIKTOK,
                        VideoPlatform.INSTAGRAM,
                        VideoPlatform.YOUTUBE,
                        VideoPlatform.X_TWITTER,
                        VideoPlatform.REDDIT,
                        VideoPlatform.VIMEO,
                        VideoPlatform.DAILYMOTION,
                        VideoPlatform.PINTEREST
                    )

                if (needsSocialResolve) {
                    when (val resolved = SocialVideoLinkResolver.resolve(targetUrl, targetReferer)) {
                        is VideoResolutionResult.DirectMedia -> {
                            targetUrl = resolved.mediaUrl
                            if (targetReferer.isNullOrBlank()) {
                                targetReferer = resolved.referer
                            }
                            if (!resolved.title.isNullOrBlank() &&
                                (resolvedTitle.contains("Video", ignoreCase = true) || resolvedTitle.startsWith("MS_Video_"))
                            ) {
                                val resolvedExt = if (snapshot.isAudioOnly) {
                                    guessExtension(targetUrl).takeIf { it in DIRECT_AUDIO_EXTENSIONS } ?: "m4a"
                                } else {
                                    guessExtension(targetUrl)
                                }
                                resolvedTitle = sanitizeFileName(resolved.title, resolvedExt)
                            }
                            updateItem(id) {
                                it.copy(
                                    title = resolvedTitle,
                                    url = targetUrl,
                                    referer = targetReferer
                                )
                            }
                        }
                        is VideoResolutionResult.RestrictedOrUnsupported -> {
                            cancelProgressNotification(id)
                            updateItem(id) {
                                it.copy(
                                    status = DownloadStatus.FAILED,
                                    speedBytesPerSec = 0L,
                                    errorMessage = resolved.reason
                                )
                            }
                            return@launch
                        }
                    }
                }

                var probe = probeRemoteFile(targetUrl, targetReferer)
                if (probe.contentType.contains("text/html") && !needsSocialResolve) {
                    // Secondary fallback if a generic URL turned out to be an HTML video page
                    when (val resolved = SocialVideoLinkResolver.resolve(targetUrl, targetReferer)) {
                        is VideoResolutionResult.DirectMedia -> {
                            targetUrl = resolved.mediaUrl
                            if (targetReferer.isNullOrBlank()) targetReferer = resolved.referer
                            probe = probeRemoteFile(targetUrl, targetReferer)
                        }
                        is VideoResolutionResult.RestrictedOrUnsupported -> {
                            cancelProgressNotification(id)
                            updateItem(id) {
                                it.copy(
                                    status = DownloadStatus.FAILED,
                                    speedBytesPerSec = 0L,
                                    errorMessage = resolved.reason
                                )
                            }
                            return@launch
                        }
                    }
                }

                if (probe.contentType.contains("text/html")) {
                    cancelProgressNotification(id)
                    updateItem(id) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            errorMessage = "Link points to a webpage or requires login. Only public, non-DRM video links can be downloaded."
                        )
                    }
                    return@launch
                }

                val resolvedMime = probe.contentType
                    .substringBefore(';')
                    .takeIf { it.startsWith("video/") || it.startsWith("audio/") }
                    ?: snapshot.mimeType

                val useMultiSegment = probe.supportsRanges && probe.totalBytes >= MIN_MULTIPART_SIZE_BYTES
                val threadCount = if (useMultiSegment) TURBO_SEGMENT_COUNT else 1

                updateItem(id) {
                    it.copy(
                        title = resolvedTitle,
                        totalBytes = probe.totalBytes,
                        mimeType = resolvedMime,
                        activeThreads = threadCount
                    )
                }

                val finalDownloadedBytes = if (useMultiSegment) {
                    downloadMultiSegment(
                        id = id,
                        finalUrl = probe.finalUrl,
                        referer = targetReferer,
                        totalBytes = probe.totalBytes,
                        tempFile = tempFile
                    )
                } else {
                    downloadSingleStream(
                        id = id,
                        finalUrl = probe.finalUrl,
                        referer = targetReferer,
                        tempFile = tempFile
                    )
                }

                if (!isActive) return@launch

                val finalItem = _downloads.value.firstOrNull { it.id == id } ?: snapshot
                var fileToCommit = tempFile
                var committedBytes = finalDownloadedBytes
                var committedMime = finalItem.mimeType
                var transformedFile: File? = null
                var containerSrcFile: File? = null

                fun prepareNamedSourceFile(): File {
                    containerSrcFile?.let { if (it.exists()) return it }
                    val srcExt = guessExtension(probe.finalUrl).ifBlank {
                        when {
                            resolvedMime.contains("matroska") -> "mkv"
                            resolvedMime.contains("webm") -> "webm"
                            resolvedMime.contains("quicktime") -> "mov"
                            resolvedMime.contains("mpeg") -> "mp3"
                            else -> "mp4"
                        }
                    }
                    val named = File(stagingDir, "${id}_src.$srcExt")
                    if (named.exists()) named.delete()
                    if (!tempFile.renameTo(named)) {
                        tempFile.copyTo(named, overwrite = true)
                    }
                    containerSrcFile = named
                    return named
                }

                if (finalItem.isAudioOnly) {
                    val alreadyAudioStream = finalItem.mimeType.startsWith("audio/") ||
                        guessExtension(probe.finalUrl) in DIRECT_AUDIO_EXTENSIONS
                    val needsBitrateTranscode = finalItem.targetAudioBitrateKbps in 64..256
                    if (!alreadyAudioStream || needsBitrateTranscode) {
                        val kbpsLabel = finalItem.targetAudioBitrateKbps?.let { "${it} kbps " }.orEmpty()
                        updateItem(id) {
                            it.copy(
                                speedBytesPerSec = 0L,
                                statusDetail = "Extracting ${kbpsLabel}M4A audio..."
                            )
                        }
                        val srcForExtract = prepareNamedSourceFile()
                        val outM4a = File(stagingDir, "${id}_audio.m4a")
                        val ok = extractAudioFromDownloadedFile(srcForExtract, outM4a, finalItem.targetAudioBitrateKbps)
                        if (ok && outM4a.exists() && outM4a.length() > 1024L) {
                            transformedFile = outM4a
                            fileToCommit = outM4a
                            committedBytes = outM4a.length()
                            committedMime = "audio/mp4"
                        } else {
                            runCatching { outM4a.delete() }
                            throw IllegalStateException("Could not extract audio track from this video.")
                        }
                    } else {
                        committedMime = resolvedMime.takeIf { it.startsWith("audio/") } ?: "audio/mp4"
                    }
                } else {
                    // If user selected a target resolution on a single-source direct link, transcode via Media3 Transformer
                    val targetHeight = finalItem.targetTranscodeHeight
                    if (targetHeight != null && targetHeight in 240..1080) {
                        updateItem(id) {
                            it.copy(
                                speedBytesPerSec = 0L,
                                statusDetail = "Optimizing video to ${targetHeight}p..."
                            )
                        }
                        val srcForTranscode = prepareNamedSourceFile()
                        val outMp4 = File(stagingDir, "${id}_${targetHeight}p.mp4")
                        val ok = transcodeDownloadedFileToHeight(srcForTranscode, outMp4, targetHeight)
                        if (ok && outMp4.exists() && outMp4.length() > 1024L) {
                            transformedFile = outMp4
                            fileToCommit = outMp4
                            committedBytes = outMp4.length()
                            committedMime = "video/mp4"
                        } else {
                            runCatching { outMp4.delete() }
                        }
                    }
                }

                if (!isActive) {
                    runCatching { transformedFile?.delete() }
                    runCatching { containerSrcFile?.delete() }
                    return@launch
                }

                val saved = if (finalItem.isAudioOnly) {
                    commitAudioToPublicMusicFolder(
                        tempFile = fileToCommit,
                        fileName = finalItem.title,
                        mimeType = committedMime
                    )
                } else {
                    commitToPublicDownloadsFolder(
                        tempFile = fileToCommit,
                        fileName = finalItem.title,
                        mimeType = committedMime
                    )
                }
                runCatching { tempFile.delete() }
                runCatching { containerSrcFile?.delete() }
                runCatching { transformedFile?.delete() }
                runCatching { metaFileFor(tempFile).delete() }

                val entity = DownloadedVideoEntity(
                    id = id,
                    title = finalItem.title,
                    sourceUrl = finalItem.url,
                    localUri = saved.first,
                    localPath = saved.second,
                    sizeBytes = committedBytes,
                    mimeType = committedMime,
                    downloadedAt = System.currentTimeMillis()
                )
                onDownloadCompleted(entity)
                cancelProgressNotification(id)
                val destLabel = if (finalItem.isAudioOnly) {
                    "Music/$AUDIO_DOWNLOADS_SUBFOLDER"
                } else {
                    "Movies/$DOWNLOADS_SUBFOLDER"
                }
                postCompletionNotification(id, finalItem.title, destLabel)

                updateItem(id) {
                    it.copy(
                        downloadedBytes = committedBytes,
                        totalBytes = committedBytes,
                        speedBytesPerSec = 0L,
                        status = DownloadStatus.COMPLETED,
                        savedUri = saved.first,
                        statusDetail = null
                    )
                }
            } catch (err: Exception) {
                if (!isActive) return@launch
                postStatusNotification(
                    id = id,
                    title = snapshot.title,
                    statusText = "Download failed: ${err.message ?: "Interrupted"}",
                    ongoing = false
                )
                updateItem(id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = err.message ?: "Download interrupted"
                    )
                }
            } finally {
                activeJobs.remove(id)
            }
        }
        activeJobs[id] = job
    }

    /**
     * Probes redirects, Content-Length, and HTTP Range capability cleanly using a 1-byte Range GET
     * (works even on CDNs that reject HTTP HEAD requests).
     */
    private fun probeRemoteFile(initialUrl: String, referer: String?): RemoteProbe {
        var conn: HttpURLConnection? = null
        return try {
            val (opened, finalUrl) = openSafeRedirectedConnection(
                initialUrl = initialUrl,
                referer = referer,
                rangeHeader = "bytes=0-0"
            )
            conn = opened
            val code = opened.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                val msg = when (code) {
                    401, 403 -> "Access denied ($code). Protected or login-required media cannot be downloaded."
                    404 -> "Video file not found (404)."
                    else -> "Server returned HTTP $code."
                }
                throw IllegalStateException(msg)
            }
            val contentType = opened.contentType.orEmpty().lowercase(Locale.US)
            if (code == HttpURLConnection.HTTP_PARTIAL) {
                val contentRange = opened.getHeaderField("Content-Range").orEmpty()
                val totalFromRange = contentRange.substringAfter('/', "").trim().toLongOrNull() ?: -1L
                RemoteProbe(
                    finalUrl = finalUrl,
                    totalBytes = totalFromRange,
                    supportsRanges = totalFromRange > 0L,
                    contentType = contentType
                )
            } else {
                val acceptRanges = opened.getHeaderField("Accept-Ranges").orEmpty().lowercase(Locale.US)
                val len = opened.contentLengthLong
                RemoteProbe(
                    finalUrl = finalUrl,
                    totalBytes = len,
                    supportsRanges = acceptRanges.contains("bytes") && len > 0L,
                    contentType = contentType
                )
            }
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * High-speed 6-stream parallel Range downloader maximizing full Wi-Fi / 4G / 5G throughput.
     */
    private suspend fun downloadMultiSegment(
        id: String,
        finalUrl: String,
        referer: String?,
        totalBytes: Long,
        tempFile: File
    ): Long = coroutineScope {
        val metaFile = metaFileFor(tempFile)
        val segments = loadOrCreateSegments(metaFile, tempFile, totalBytes, TURBO_SEGMENT_COUNT)

        // Preallocate file on disk once so parallel workers can seek safely without contention
        RandomAccessFile(tempFile, "rw").use { raf ->
            if (raf.length() != totalBytes) {
                raf.setLength(totalBytes)
            }
        }

        val totalDownloadedAtomic = AtomicLong(segments.sumOf { it.downloaded })
        val windowBytesAtomic = AtomicLong(0L)

        // Live progress & combined speed reporter coroutine
        val progressReporter = launch {
            var lastTickMs = System.currentTimeMillis()
            var lastNotifyMs = 0L
            while (isActive) {
                delay(300L)
                val now = System.currentTimeMillis()
                val elapsed = (now - lastTickMs).coerceAtLeast(1L)
                val deltaBytes = windowBytesAtomic.getAndSet(0L)
                val speed = (deltaBytes * 1000L) / elapsed
                val downloadedNow = totalDownloadedAtomic.get().coerceAtMost(totalBytes)
                saveSegments(metaFile, totalBytes, segments)
                updateItem(id) {
                    it.copy(
                        downloadedBytes = downloadedNow,
                        totalBytes = totalBytes,
                        speedBytesPerSec = speed
                    )
                }
                if (now - lastNotifyMs >= 600L) {
                    val title = _downloads.value.firstOrNull { it.id == id }?.title ?: "Video"
                    postProgressNotification(id, title, downloadedNow, totalBytes, speed)
                    lastNotifyMs = now
                }
                lastTickMs = now
            }
        }

        try {
            val workers = segments.map { segment ->
                async(Dispatchers.IO) {
                    if (segment.isComplete) return@async
                    var conn: HttpURLConnection? = null
                    try {
                        val rangeStart = segment.start + segment.downloaded
                        val rangeEnd = segment.end
                        val (opened, _) = openSafeRedirectedConnection(
                            initialUrl = finalUrl,
                            referer = referer,
                            rangeHeader = "bytes=$rangeStart-$rangeEnd"
                        )
                        conn = opened
                        val code = opened.responseCode
                        if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                            throw IllegalStateException("Segment stream returned HTTP $code")
                        }

                        val buffer = ByteArray(IO_BUFFER_BYTES)
                        RandomAccessFile(tempFile, "rw").use { raf ->
                            raf.seek(rangeStart)
                            opened.inputStream.use { input ->
                                var remaining = (rangeEnd - rangeStart) + 1L
                                while (isActive && remaining > 0L) {
                                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                    val read = input.read(buffer, 0, toRead)
                                    if (read < 0) break
                                    raf.write(buffer, 0, read)
                                    segment.downloaded += read
                                    remaining -= read
                                    totalDownloadedAtomic.addAndGet(read.toLong())
                                    windowBytesAtomic.addAndGet(read.toLong())
                                }
                            }
                        }
                    } finally {
                        runCatching { conn?.disconnect() }
                    }
                }
            }
            workers.awaitAll()
            saveSegments(metaFile, totalBytes, segments)
        } finally {
            progressReporter.cancel()
        }

        totalDownloadedAtomic.get().coerceAtMost(totalBytes)
    }

    private suspend fun downloadSingleStream(
        id: String,
        finalUrl: String,
        referer: String?,
        tempFile: File
    ): Long {
        var existingBytes = if (tempFile.exists()) tempFile.length() else 0L
        var connection: HttpURLConnection? = null
        try {
            val rangeHeader = if (existingBytes > 0L) "bytes=$existingBytes-" else null
            val (opened, _) = openSafeRedirectedConnection(finalUrl, referer, rangeHeader)
            connection = opened
            val code = opened.responseCode
            val isResumed = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw IllegalStateException("Server returned HTTP $code")
            }
            if (!isResumed) existingBytes = 0L

            val contentLength = opened.contentLengthLong
            val totalExpected = if (contentLength > 0L) {
                if (isResumed) existingBytes + contentLength else contentLength
            } else -1L

            updateItem(id) {
                it.copy(downloadedBytes = existingBytes, totalBytes = totalExpected)
            }

            var downloaded = existingBytes
            RandomAccessFile(tempFile, "rw").use { out ->
                if (isResumed) out.seek(existingBytes) else out.setLength(0L)
                val buffer = ByteArray(IO_BUFFER_BYTES)
                var windowBytes = 0L
                var windowStartMs = System.currentTimeMillis()
                var lastNotifyMs = 0L
                opened.inputStream.use { input ->
                    while (currentCoroutineContext().isActive) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (!currentCoroutineContext().isActive) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        windowBytes += read

                        val now = System.currentTimeMillis()
                        val elapsed = now - windowStartMs
                        if (elapsed >= 300L) {
                            val speed = (windowBytes * 1000L) / elapsed.coerceAtLeast(1L)
                            updateItem(id) {
                                it.copy(downloadedBytes = downloaded, speedBytesPerSec = speed)
                            }
                            if (now - lastNotifyMs >= 600L) {
                                val title = _downloads.value.firstOrNull { it.id == id }?.title ?: "Video"
                                postProgressNotification(id, title, downloaded, totalExpected, speed)
                                lastNotifyMs = now
                            }
                            windowBytes = 0L
                            windowStartMs = now
                        }
                    }
                }
            }
            return downloaded
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun loadOrCreateSegments(
        metaFile: File,
        tempFile: File,
        totalBytes: Long,
        count: Int
    ): List<SegmentRange> {
        if (metaFile.exists() && tempFile.exists() && tempFile.length() == totalBytes) {
            val loaded = runCatching {
                val lines = metaFile.readLines().filter { it.isNotBlank() }
                if (lines.firstOrNull()?.toLongOrNull() == totalBytes && lines.size > 1) {
                    lines.drop(1).mapNotNull { line ->
                        val parts = line.split(',')
                        if (parts.size == 3) {
                            val s = parts[0].toLongOrNull() ?: return@mapNotNull null
                            val e = parts[1].toLongOrNull() ?: return@mapNotNull null
                            val d = parts[2].toLongOrNull() ?: return@mapNotNull null
                            SegmentRange(s, e, d.coerceIn(0L, (e - s) + 1L))
                        } else null
                    }
                } else null
            }.getOrNull()
            if (!loaded.isNullOrEmpty()) return loaded
        }

        val chunkSize = totalBytes / count
        return List(count) { idx ->
            val start = idx * chunkSize
            val end = if (idx == count - 1) totalBytes - 1L else ((idx + 1) * chunkSize) - 1L
            SegmentRange(start = start, end = end, downloaded = 0L)
        }
    }

    private fun saveSegments(metaFile: File, totalBytes: Long, segments: List<SegmentRange>) {
        runCatching {
            val text = buildString {
                appendLine(totalBytes)
                segments.forEach { seg ->
                    appendLine("${seg.start},${seg.end},${seg.downloaded}")
                }
            }
            metaFile.writeText(text)
        }
    }

    private fun openSafeRedirectedConnection(
        initialUrl: String,
        referer: String?,
        rangeHeader: String?
    ): Pair<HttpURLConnection, String> {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            val parsed = URL(currentUrl)
            require(parsed.protocol.equals("http", true) || parsed.protocol.equals("https", true)) {
                "Unsupported protocol"
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Connection", "keep-alive")
                if (!referer.isNullOrBlank()) {
                    setRequestProperty("Referer", referer)
                }
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
            }
            val code = conn.responseCode
            if (code in 301..308 && code != 304) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect location missing")
                currentUrl = URL(parsed, loc).toString()
                redirects++
            } else {
                return conn to currentUrl
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    @OptIn(UnstableApi::class)
    private suspend fun transcodeDownloadedFileToHeight(
        inputFile: File,
        outputFile: File,
        targetHeight: Int
    ): Boolean = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            try {
                if (outputFile.exists()) outputFile.delete()
                val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
                val effects = Effects(
                    emptyList(),
                    listOf(Presentation.createForHeight(targetHeight))
                )
                val edited = EditedMediaItem.Builder(mediaItem)
                    .setEffects(effects)
                    .build()

                val transformer = Transformer.Builder(context.applicationContext)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) cont.resume(false)
                        }
                    })
                    .build()

                cont.invokeOnCancellation {
                    mainHandler.post {
                        runCatching { transformer.cancel() }
                        runCatching { outputFile.delete() }
                    }
                }

                transformer.start(edited, outputFile.absolutePath)
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(false)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun extractAudioFromDownloadedFile(
        inputFile: File,
        outputFile: File,
        targetBitrateKbps: Int? = null
    ): Boolean {
        val transformerOk = suspendCancellableCoroutine<Boolean> { cont ->
            val mainHandler = Handler(Looper.getMainLooper())
            mainHandler.post {
                try {
                    if (outputFile.exists()) outputFile.delete()
                    val mediaItem = MediaItem.fromUri(Uri.fromFile(inputFile))
                    val edited = EditedMediaItem.Builder(mediaItem)
                        .setRemoveVideo(true)
                        .build()

                    val transformerBuilder = Transformer.Builder(context.applicationContext)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                if (cont.isActive) cont.resume(true)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException
                            ) {
                                if (cont.isActive) cont.resume(false)
                            }
                        })
                    if (targetBitrateKbps != null && targetBitrateKbps in 64..320) {
                        val encoderFactory = DefaultEncoderFactory.Builder(context.applicationContext)
                            .setRequestedAudioEncoderSettings(
                                AudioEncoderSettings.Builder()
                                    .setBitrate(targetBitrateKbps * 1000)
                                    .build()
                            )
                            .build()
                        transformerBuilder.setEncoderFactory(encoderFactory)
                    }
                    val transformer = transformerBuilder.build()

                    cont.invokeOnCancellation {
                        mainHandler.post {
                            runCatching { transformer.cancel() }
                            runCatching { outputFile.delete() }
                        }
                    }

                    transformer.start(edited, outputFile.absolutePath)
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(false)
                }
            }
        }
        if (transformerOk && outputFile.exists() && outputFile.length() > 1024L) {
            return true
        }
        // Fallback: direct MediaExtractor + MediaMuxer audio track remux into M4A container
        return withContext(Dispatchers.IO) {
            extractAudioViaMediaMuxer(inputFile, outputFile)
        }
    }

    private fun extractAudioViaMediaMuxer(inputFile: File, outputFile: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            if (outputFile.exists()) outputFile.delete()
            extractor.setDataSource(inputFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return false

            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val maxInput = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(64 * 1024, 1024 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocate(maxInput)
            val bufferInfo = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                extractor.advance()
            }
            outputFile.exists() && outputFile.length() > 1024L
        } catch (_: Throwable) {
            runCatching { outputFile.delete() }
            false
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun commitToPublicDownloadsFolder(
        tempFile: File,
        fileName: String,
        mimeType: String
    ): Pair<String, String> {
        val safeName = sanitizeFileName(fileName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = "${Environment.DIRECTORY_MOVIES}/$DOWNLOADS_SUBFOLDER"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                put(MediaStore.Video.Media.RELATIVE_PATH, relPath)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val inserted = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create file in Movies/$DOWNLOADS_SUBFOLDER")

            resolver.openOutputStream(inserted)?.use { out ->
                FileInputStream(tempFile).use { input ->
                    input.copyTo(out, IO_BUFFER_BYTES)
                }
            } ?: throw IllegalStateException("Could not write downloaded video")

            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(inserted, values, null, null)
            return inserted.toString() to "$relPath/$safeName"
        } else {
            @Suppress("DEPRECATION")
            val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val targetDir = File(moviesDir, DOWNLOADS_SUBFOLDER).apply { mkdirs() }
            var outFile = File(targetDir, safeName)
            if (outFile.exists()) {
                val stem = safeName.substringBeforeLast('.')
                val ext = safeName.substringAfterLast('.', "mp4")
                outFile = File(targetDir, "${stem}_${System.currentTimeMillis() % 10000}.$ext")
            }
            FileInputStream(tempFile).use { input ->
                FileOutputStream(outFile).use { out ->
                    input.copyTo(out, IO_BUFFER_BYTES)
                }
            }
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
            return Uri.fromFile(outFile).toString() to outFile.absolutePath
        }
    }

    private fun commitAudioToPublicMusicFolder(
        tempFile: File,
        fileName: String,
        mimeType: String
    ): Pair<String, String> {
        val currentExt = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val fallbackExt = if (currentExt in DIRECT_AUDIO_EXTENSIONS) currentExt else "m4a"
        val safeName = sanitizeFileName(fileName, fallbackExt)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = "${Environment.DIRECTORY_MUSIC}/$AUDIO_DOWNLOADS_SUBFOLDER"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Audio.Media.TITLE, safeName.substringBeforeLast('.'))
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val inserted = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create file in Music/$AUDIO_DOWNLOADS_SUBFOLDER")

            resolver.openOutputStream(inserted)?.use { out ->
                FileInputStream(tempFile).use { input ->
                    input.copyTo(out, IO_BUFFER_BYTES)
                }
            } ?: throw IllegalStateException("Could not write downloaded audio")

            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(inserted, values, null, null)
            return inserted.toString() to "$relPath/$safeName"
        } else {
            @Suppress("DEPRECATION")
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val targetDir = File(musicDir, AUDIO_DOWNLOADS_SUBFOLDER).apply { mkdirs() }
            var outFile = File(targetDir, safeName)
            if (outFile.exists()) {
                val stem = safeName.substringBeforeLast('.')
                val ext = safeName.substringAfterLast('.', "m4a")
                outFile = File(targetDir, "${stem}_${System.currentTimeMillis() % 10000}.$ext")
            }
            FileInputStream(tempFile).use { input ->
                FileOutputStream(outFile).use { out ->
                    input.copyTo(out, IO_BUFFER_BYTES)
                }
            }
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
            return Uri.fromFile(outFile).toString() to outFile.absolutePath
        }
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun notificationIdFor(downloadId: String): Int = 8200 + (downloadId.hashCode() and 0x0FFF)

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_PROGRESS_ID,
                "MS Player Download Progress",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "MS Player Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
    }

    private fun formatMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun buildNotificationActionPendingIntent(
        action: String,
        downloadId: String,
        requestOffset: Int
    ): PendingIntent {
        val intent = Intent(context, DownloadNotificationActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
        val reqCode = (notificationIdFor(downloadId) * 10) + requestOffset
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildOpenAppPendingIntent(downloadId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            notificationIdFor(downloadId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postProgressNotification(
        id: String,
        title: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long
    ) {
        if (!canPostNotifications()) return
        ensureNotificationChannels()
        val indeterminate = totalBytes <= 0L
        val pct = if (!indeterminate) {
            ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else 0
        val detail = buildString {
            if (!indeterminate) {
                append("$pct% • ${formatMb(downloadedBytes)} / ${formatMb(totalBytes)}")
            } else {
                append(formatMb(downloadedBytes))
            }
            if (speedBytesPerSec > 0L) {
                append(" • ${formatSpeed(speedBytesPerSec)}")
            }
        }
        val pauseIntent = buildNotificationActionPendingIntent(ACTION_PAUSE_DOWNLOAD, id, 1)
        val cancelIntent = buildNotificationActionPendingIntent(ACTION_CANCEL_DOWNLOAD, id, 2)
        val notification = NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(buildOpenAppPendingIntent(id))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, pct, indeterminate)
            .addAction(android.R.drawable.ic_media_pause, "Pause", pauseIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(id), notification)
        }
    }

    private fun postPausedNotification(
        id: String,
        title: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!canPostNotifications()) return
        ensureNotificationChannels()
        val pct = if (totalBytes > 0L) {
            ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else 0
        val detail = if (totalBytes > 0L) {
            "Paused at $pct% • ${formatMb(downloadedBytes)} / ${formatMb(totalBytes)}"
        } else {
            "Paused • ${formatMb(downloadedBytes)}"
        }
        val resumeIntent = buildNotificationActionPendingIntent(ACTION_RESUME_DOWNLOAD, id, 3)
        val cancelIntent = buildNotificationActionPendingIntent(ACTION_CANCEL_DOWNLOAD, id, 2)
        val notification = NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(buildOpenAppPendingIntent(id))
            .setOnlyAlertOnce(true)
            .setOngoing(false)
            .setSilent(true)
            .setProgress(100, pct, totalBytes <= 0L)
            .addAction(android.R.drawable.ic_media_play, "Resume", resumeIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(id), notification)
        }
    }

    private fun postStatusNotification(
        id: String,
        title: String,
        statusText: String,
        ongoing: Boolean
    ) {
        if (!canPostNotifications()) return
        ensureNotificationChannels()
        val notification = NotificationCompat.Builder(context, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setContentIntent(buildOpenAppPendingIntent(id))
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(id), notification)
        }
    }

    private fun cancelProgressNotification(id: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdFor(id))
        }
    }

    private fun postCompletionNotification(
        id: String,
        title: String,
        folderLabel: String = "Movies/$DOWNLOADS_SUBFOLDER"
    ) {
        if (!canPostNotifications()) return
        ensureNotificationChannels()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download Complete")
            .setContentText("$title saved to $folderLabel")
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(id) + 5000, notification)
        }
    }

    private fun updateItem(id: String, transform: (ActiveVideoDownload) -> ActiveVideoDownload) {
        _downloads.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun guessExtension(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            ext in DIRECT_VIDEO_EXTENSIONS -> ext
            ext in DIRECT_AUDIO_EXTENSIONS -> ext
            else -> "mp4"
        }
    }

    private fun guessMimeFromExt(ext: String): String = when (ext.lowercase(Locale.US)) {
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "avi" -> "video/x-msvideo"
        "3gp" -> "video/3gpp"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "aac" -> "audio/aac"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        else -> "video/mp4"
    }
}
