package com.example.editor

import android.app.Activity
import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.VideoRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class VideoMediaInfo(
    val title: String,
    val fileName: String,
    val locationPath: String,
    val folderName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val bitrateKbps: Int,
    val frameRate: String?,
    val dateAddedMs: Long
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width} × ${height}" else "Unknown"
}

enum class SpaceSaverPreset(
    val label: String,
    val targetHeight: Int,
    val estimatedSaving: String
) {
    BALANCED_720P("Balanced HD (720p)", 720, "~45% smaller"),
    COMPACT_480P("Compact SD (480p)", 480, "~70% smaller"),
    ULTRA_LIGHT_360P("Ultra Light (360p)", 360, "~82% smaller")
}

sealed class UtilityTaskState {
    data object Idle : UtilityTaskState()
    data class Running(
        val taskKind: String,
        val title: String,
        val progressPercent: Int,
        val detail: String
    ) : UtilityTaskState()

    data class Completed(
        val taskKind: String,
        val title: String,
        val message: String,
        val outputUri: String?,
        val savedBytes: Long = 0L,
        val sourceVideo: VideoRecordEntity? = null
    ) : UtilityTaskState()

    data class Error(
        val taskKind: String,
        val message: String
    ) : UtilityTaskState()
}

sealed class RenameVideoOutcome {
    data class Renamed(val newTitle: String, val updatedUri: String) : RenameVideoOutcome()
    data class NeedsWriteConfirmation(
        val requestId: String,
        val targetUri: Uri,
        val originalRecordUri: String,
        val newFileName: String,
        val newTitle: String,
        val intentSender: IntentSender,
        val pendingIntent: PendingIntent? = null
    ) : RenameVideoOutcome()

    data class Failed(val reason: String) : RenameVideoOutcome()
}

/**
 * Real on-device video utilities powering the Video Three-Dot menu:
 * - Convert to MP3/Audio (`Media3 Transformer` removeVideo -> saved in `Music/MS Player MP3`)
 * - Save More Space Video Compressor (`Media3 Transformer` Presentation downscale -> `Movies/MS Player Compressed`)
 * - File Info inspector (`MediaMetadataRetriever` + MediaStore)
 * - Scoped-Storage-compliant Rename (Android 7–16 including `MediaStore.createWriteRequest`)
 */
class VideoUtilityEngine(context: Context) {

    companion object {
        private const val TAG = "VideoUtilityEngine"
        const val AUDIO_EXPORT_SUBFOLDER = "MS Player MP3"
        const val COMPRESSED_VIDEO_SUBFOLDER = "MS Player Compressed"
        const val KIND_MP3 = "MP3"
        const val KIND_COMPRESS = "COMPRESS"
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _taskState = MutableStateFlow<UtilityTaskState>(UtilityTaskState.Idle)
    val taskState: StateFlow<UtilityTaskState> = _taskState.asStateFlow()

    private var activeTransformer: Transformer? = null
    private var activeTempFile: File? = null
    private var progressRunnable: Runnable? = null

    fun resetTaskState() {
        _taskState.value = UtilityTaskState.Idle
    }

    fun cancelActiveTask() {
        mainHandler.post {
            stopProgressPolling()
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
            runCatching { activeTempFile?.delete() }
            activeTempFile = null
            _taskState.value = UtilityTaskState.Idle
        }
    }

    @OptIn(UnstableApi::class)
    fun convertVideoToAudio(
        video: VideoRecordEntity,
        onCompleted: (outputUri: String) -> Unit
    ) {
        mainHandler.post {
            cancelInternalBeforeStart()
            val cleanBase = sanitizeFileBase(video.title)
            val tempOut = File(appContext.cacheDir, "ms_mp3_${System.currentTimeMillis()}.m4a")
            activeTempFile = tempOut

            _taskState.value = UtilityTaskState.Running(
                taskKind = KIND_MP3,
                title = "Converting to Audio",
                progressPercent = 2,
                detail = "Extracting audio from ${video.title}..."
            )

            try {
                val mediaItem = MediaItem.fromUri(Uri.parse(video.uri))
                val edited = EditedMediaItem.Builder(mediaItem)
                    .setRemoveVideo(true)
                    .build()

                val transformer = Transformer.Builder(appContext)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            stopProgressPolling()
                            activeTransformer = null
                            Thread {
                                try {
                                    val finalName = "${cleanBase}_MS.m4a"
                                    val savedUri = commitAudioToMediaStore(tempOut, finalName)
                                    runCatching { tempOut.delete() }
                                    activeTempFile = null
                                    if (savedUri != null) {
                                        _taskState.value = UtilityTaskState.Completed(
                                            taskKind = KIND_MP3,
                                            title = "Converted to Audio",
                                            message = "Saved \"$finalName\" in Music/$AUDIO_EXPORT_SUBFOLDER",
                                            outputUri = savedUri.toString(),
                                            sourceVideo = video
                                        )
                                        mainHandler.post { onCompleted(savedUri.toString()) }
                                    } else {
                                        _taskState.value = UtilityTaskState.Error(
                                            KIND_MP3,
                                            "Could not save extracted audio to Music storage."
                                        )
                                    }
                                } catch (e: Exception) {
                                    runCatching { tempOut.delete() }
                                    _taskState.value = UtilityTaskState.Error(
                                        KIND_MP3,
                                        e.localizedMessage ?: "Audio export failed."
                                    )
                                }
                            }.start()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            stopProgressPolling()
                            activeTransformer = null
                            runCatching { tempOut.delete() }
                            activeTempFile = null
                            Log.e(TAG, "Convert to audio failed", exportException)
                            _taskState.value = UtilityTaskState.Error(
                                KIND_MP3,
                                exportException.localizedMessage
                                    ?: "Could not extract audio from this video format."
                            )
                        }
                    })
                    .build()

                activeTransformer = transformer
                transformer.start(edited, tempOut.absolutePath)
                startProgressPolling(
                    taskKind = KIND_MP3,
                    title = "Converting to Audio",
                    detail = "Extracting clean audio track..."
                )
            } catch (e: Exception) {
                stopProgressPolling()
                runCatching { tempOut.delete() }
                activeTempFile = null
                _taskState.value = UtilityTaskState.Error(
                    KIND_MP3,
                    e.localizedMessage ?: "Unable to start audio conversion."
                )
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun compressVideoToSaveSpace(
        video: VideoRecordEntity,
        preset: SpaceSaverPreset,
        onCompleted: (outputUri: String) -> Unit
    ) {
        mainHandler.post {
            cancelInternalBeforeStart()
            val cleanBase = sanitizeFileBase(video.title)
            val tempOut = File(appContext.cacheDir, "ms_compress_${System.currentTimeMillis()}.mp4")
            activeTempFile = tempOut

            _taskState.value = UtilityTaskState.Running(
                taskKind = KIND_COMPRESS,
                title = "Save More Space (${preset.targetHeight}p)",
                progressPercent = 2,
                detail = "Compressing ${video.title}..."
            )

            try {
                val mediaItem = MediaItem.fromUri(Uri.parse(video.uri))
                val effects = Effects(
                    emptyList(),
                    listOf(Presentation.createForHeight(preset.targetHeight))
                )
                val edited = EditedMediaItem.Builder(mediaItem)
                    .setEffects(effects)
                    .build()

                val transformer = Transformer.Builder(appContext)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            stopProgressPolling()
                            activeTransformer = null
                            Thread {
                                try {
                                    val newSize = tempOut.length()
                                    val savedBytes = (video.sizeBytes - newSize).coerceAtLeast(0L)
                                    val finalName = "${cleanBase}_${preset.targetHeight}p.mp4"
                                    val savedUri = commitVideoToMediaStore(tempOut, finalName)
                                    runCatching { tempOut.delete() }
                                    activeTempFile = null
                                    if (savedUri != null) {
                                        val origMb = String.format(Locale.US, "%.1f MB", video.sizeBytes / (1024f * 1024f))
                                        val newMb = String.format(Locale.US, "%.1f MB", newSize / (1024f * 1024f))
                                        val savedMb = String.format(Locale.US, "%.1f MB", savedBytes / (1024f * 1024f))
                                        val msg = if (savedBytes > 0L) {
                                            "Compressed $origMb → $newMb (Saved $savedMb!) in Movies/$COMPRESSED_VIDEO_SUBFOLDER"
                                        } else {
                                            "Saved optimized copy ($newMb) in Movies/$COMPRESSED_VIDEO_SUBFOLDER"
                                        }
                                        _taskState.value = UtilityTaskState.Completed(
                                            taskKind = KIND_COMPRESS,
                                            title = "Space Saved!",
                                            message = msg,
                                            outputUri = savedUri.toString(),
                                            savedBytes = savedBytes,
                                            sourceVideo = video
                                        )
                                        mainHandler.post { onCompleted(savedUri.toString()) }
                                    } else {
                                        _taskState.value = UtilityTaskState.Error(
                                            KIND_COMPRESS,
                                            "Could not save compressed video to Movies."
                                        )
                                    }
                                } catch (e: Exception) {
                                    runCatching { tempOut.delete() }
                                    _taskState.value = UtilityTaskState.Error(
                                        KIND_COMPRESS,
                                        e.localizedMessage ?: "Video compression failed."
                                    )
                                }
                            }.start()
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            stopProgressPolling()
                            activeTransformer = null
                            runCatching { tempOut.delete() }
                            activeTempFile = null
                            Log.e(TAG, "Save More Space compression failed", exportException)
                            _taskState.value = UtilityTaskState.Error(
                                KIND_COMPRESS,
                                exportException.localizedMessage
                                    ?: "Could not compress this video codec on this device."
                            )
                        }
                    })
                    .build()

                activeTransformer = transformer
                transformer.start(edited, tempOut.absolutePath)
                startProgressPolling(
                    taskKind = KIND_COMPRESS,
                    title = "Save More Space (${preset.targetHeight}p)",
                    detail = "Optimizing video size..."
                )
            } catch (e: Exception) {
                stopProgressPolling()
                runCatching { tempOut.delete() }
                activeTempFile = null
                _taskState.value = UtilityTaskState.Error(
                    KIND_COMPRESS,
                    e.localizedMessage ?: "Unable to start compression."
                )
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun startProgressPolling(taskKind: String, title: String, detail: String) {
        stopProgressPolling()
        val holder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                val t = activeTransformer ?: return
                val state = t.getProgress(holder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val pct = holder.progress.coerceIn(1, 99)
                    _taskState.value = UtilityTaskState.Running(
                        taskKind = taskKind,
                        title = title,
                        progressPercent = pct,
                        detail = "$detail ($pct%)"
                    )
                }
                mainHandler.postDelayed(this, 250L)
            }
        }
        progressRunnable = runnable
        mainHandler.postDelayed(runnable, 250L)
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private fun cancelInternalBeforeStart() {
        stopProgressPolling()
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        runCatching { activeTempFile?.delete() }
        activeTempFile = null
    }

    private fun commitAudioToMediaStore(tempFile: File, fileName: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MUSIC}/$AUDIO_EXPORT_SUBFOLDER"
                )
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            return try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out, 64 * 1024) }
                } ?: return null
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                AUDIO_EXPORT_SUBFOLDER
            ).apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileInputStream(tempFile).use { input ->
                FileOutputStream(outFile).use { out -> input.copyTo(out, 64 * 1024) }
            }
            MediaScannerConnection.scanFile(appContext, arrayOf(outFile.absolutePath), arrayOf("audio/mp4"), null)
            return Uri.fromFile(outFile)
        }
    }

    private fun commitVideoToMediaStore(tempFile: File, fileName: String): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/$COMPRESSED_VIDEO_SUBFOLDER"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            return try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tempFile).use { input -> input.copyTo(out, 64 * 1024) }
                } ?: return null
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                COMPRESSED_VIDEO_SUBFOLDER
            ).apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileInputStream(tempFile).use { input ->
                FileOutputStream(outFile).use { out -> input.copyTo(out, 64 * 1024) }
            }
            MediaScannerConnection.scanFile(appContext, arrayOf(outFile.absolutePath), arrayOf("video/mp4"), null)
            return Uri.fromFile(outFile)
        }
    }

    private fun sanitizeFileBase(raw: String): String {
        return raw.substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .take(56)
            .ifBlank { "MS_Video" }
    }

    suspend fun inspectVideoInfo(video: VideoRecordEntity): VideoMediaInfo = withContext(Dispatchers.IO) {
        val uri = Uri.parse(video.uri)
        var fileName = video.title
        var locationPath = video.folderName.ifBlank { "Internal Storage" }
        var sizeBytes = video.sizeBytes
        var durationMs = video.durationMs
        var mimeType = video.mimeType
        var dateAddedMs = video.addedAt

        // Query MediaStore for exact DISPLAY_NAME, DATA/RELATIVE_PATH, SIZE, MIME_TYPE
        if (uri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                val projection = mutableListOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.MediaColumns.DATE_ADDED
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    projection.add(MediaStore.MediaColumns.RELATIVE_PATH)
                }
                @Suppress("DEPRECATION")
                projection.add(MediaStore.MediaColumns.DATA)

                appContext.contentResolver.query(uri, projection.toTypedArray(), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }

                        val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                        if (sizeIdx >= 0) c.getLong(sizeIdx).takeIf { it > 0L }?.let { sizeBytes = it }

                        val mimeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                        if (mimeIdx >= 0) c.getString(mimeIdx)?.takeIf { it.isNotBlank() }?.let { mimeType = it }

                        val addedIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                        if (addedIdx >= 0) c.getLong(addedIdx).takeIf { it > 0L }?.let { dateAddedMs = it * 1000L }

                        @Suppress("DEPRECATION")
                        val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                        val fullData = if (dataIdx >= 0) c.getString(dataIdx) else null
                        if (!fullData.isNullOrBlank()) {
                            locationPath = fullData
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val relIdx = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                            val rel = if (relIdx >= 0) c.getString(relIdx) else null
                            if (!rel.isNullOrBlank()) {
                                locationPath = "/storage/emulated/0/$rel$fileName"
                            }
                        }
                    }
                }
            }
        } else if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            locationPath = uri.path!!
            val f = File(uri.path!!)
            if (f.exists()) {
                fileName = f.name
                if (sizeBytes <= 0L) sizeBytes = f.length()
            }
        }

        var width = 0
        var height = 0
        var bitrateKbps = 0
        var frameRate: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(appContext, uri)
            }
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) {
                val tmp = width
                width = height
                height = tmp
            }
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (dur > 0L) durationMs = dur
            val br = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            if (br > 0L) bitrateKbps = (br / 1000L).toInt()
            val fpsRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            if (!fpsRaw.isNullOrBlank()) {
                frameRate = "${fpsRaw.toFloatOrNull()?.let { String.format(Locale.US, "%.1f", it) } ?: fpsRaw} fps"
            }
            val retMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            if (!retMime.isNullOrBlank() && mimeType == "video/mp4") {
                mimeType = retMime
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaMetadataRetriever partial read for ${video.title}: ${e.message}")
        } finally {
            runCatching { retriever.release() }
        }

        VideoMediaInfo(
            title = video.title,
            fileName = fileName,
            locationPath = locationPath,
            folderName = video.folderName.ifBlank { "Videos" },
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            width = width,
            height = height,
            mimeType = mimeType,
            bitrateKbps = bitrateKbps,
            frameRate = frameRate,
            dateAddedMs = dateAddedMs
        )
    }

    /**
     * Scoped-Storage-compliant file rename for local videos (Android 7–16).
     */
    suspend fun renameVideoFile(video: VideoRecordEntity, requestedTitle: String): RenameVideoOutcome =
        withContext(Dispatchers.IO) {
            val cleanNewTitle = requestedTitle
                .trim()
                .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                .trim()
            if (cleanNewTitle.isEmpty()) {
                return@withContext RenameVideoOutcome.Failed("Please enter a valid video name.")
            }

            val uri = Uri.parse(video.uri)
            val ext = inferVideoExtension(video.title, video.mimeType)
            val finalFileName = if (cleanNewTitle.contains('.')) cleanNewTitle else "$cleanNewTitle.$ext"

            // Case 1: Direct file:// URI
            if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                val src = File(uri.path!!)
                val dst = File(src.parentFile, finalFileName)
                return@withContext if (src.exists() && src.renameTo(dst)) {
                    MediaScannerConnection.scanFile(
                        appContext,
                        arrayOf(src.absolutePath, dst.absolutePath),
                        null,
                        null
                    )
                    RenameVideoOutcome.Renamed(cleanNewTitle.substringBeforeLast('.'), Uri.fromFile(dst).toString())
                } else {
                    RenameVideoOutcome.Failed("Could not rename file on storage.")
                }
            }

            // Case 2: SAF Document URI
            if (DocumentsContract.isDocumentUri(appContext, uri) &&
                uri.authority != "com.android.providers.media.documents"
            ) {
                return@withContext try {
                    val renamedUri = DocumentsContract.renameDocument(appContext.contentResolver, uri, finalFileName)
                    if (renamedUri != null) {
                        RenameVideoOutcome.Renamed(cleanNewTitle.substringBeforeLast('.'), renamedUri.toString())
                    } else {
                        RenameVideoOutcome.Failed("Storage provider did not allow renaming this document.")
                    }
                } catch (e: Exception) {
                    RenameVideoOutcome.Failed(e.localizedMessage ?: "Rename failed.")
                }
            }

            // Case 3: MediaStore content:// URI
            val canonicalUri = resolveMediaStoreVideoUri(uri) ?: uri
            try {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, finalFileName)
                }
                val rows = appContext.contentResolver.update(canonicalUri, values, null, null)
                if (rows > 0) {
                    return@withContext RenameVideoOutcome.Renamed(
                        newTitle = cleanNewTitle.substringBeforeLast('.'),
                        updatedUri = canonicalUri.toString()
                    )
                }
            } catch (sec: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val pi = runCatching {
                        MediaStore.createWriteRequest(appContext.contentResolver, listOf(canonicalUri))
                    }.getOrNull()
                    if (pi != null) {
                        return@withContext RenameVideoOutcome.NeedsWriteConfirmation(
                            requestId = UUID.randomUUID().toString(),
                            targetUri = canonicalUri,
                            originalRecordUri = video.uri,
                            newFileName = finalFileName,
                            newTitle = cleanNewTitle.substringBeforeLast('.'),
                            intentSender = pi.intentSender,
                            pendingIntent = pi
                        )
                    }
                } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                    val pi = sec.userAction.actionIntent
                    return@withContext RenameVideoOutcome.NeedsWriteConfirmation(
                        requestId = UUID.randomUUID().toString(),
                        targetUri = canonicalUri,
                        originalRecordUri = video.uri,
                        newFileName = finalFileName,
                        newTitle = cleanNewTitle.substringBeforeLast('.'),
                        intentSender = pi.intentSender,
                        pendingIntent = pi
                    )
                }
                return@withContext RenameVideoOutcome.Failed("Android denied rename permission for this file.")
            } catch (e: Exception) {
                Log.e(TAG, "Rename failed for ${video.uri}", e)
                return@withContext RenameVideoOutcome.Failed(e.localizedMessage ?: "Could not rename video.")
            }

            // If update returned 0 rows on API 30+, request explicit MediaStore write access
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pi = runCatching {
                    MediaStore.createWriteRequest(appContext.contentResolver, listOf(canonicalUri))
                }.getOrNull()
                if (pi != null) {
                    return@withContext RenameVideoOutcome.NeedsWriteConfirmation(
                        requestId = UUID.randomUUID().toString(),
                        targetUri = canonicalUri,
                        originalRecordUri = video.uri,
                        newFileName = finalFileName,
                        newTitle = cleanNewTitle.substringBeforeLast('.'),
                        intentSender = pi.intentSender,
                        pendingIntent = pi
                    )
                }
            }
            RenameVideoOutcome.Failed("Could not rename this video file.")
        }

    suspend fun finalizeRenameAfterWritePermission(
        pending: RenameVideoOutcome.NeedsWriteConfirmation,
        resultCode: Int
    ): RenameVideoOutcome = withContext(Dispatchers.IO) {
        if (resultCode != Activity.RESULT_OK) {
            return@withContext RenameVideoOutcome.Failed("Rename cancelled.")
        }
        return@withContext try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, pending.newFileName)
            }
            val rows = appContext.contentResolver.update(pending.targetUri, values, null, null)
            if (rows > 0) {
                RenameVideoOutcome.Renamed(pending.newTitle, pending.targetUri.toString())
            } else {
                RenameVideoOutcome.Failed("Rename did not complete on storage.")
            }
        } catch (e: Exception) {
            RenameVideoOutcome.Failed(e.localizedMessage ?: "Rename failed after permission.")
        }
    }

    private fun resolveMediaStoreVideoUri(uri: Uri): Uri? {
        if (uri.authority == MediaStore.AUTHORITY) return uri
        if (uri.authority == "com.android.providers.media.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
            val parts = docId.split(":")
            val id = parts.lastOrNull()?.toLongOrNull() ?: return null
            return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
        }
        return null
    }

    private fun inferVideoExtension(title: String, mimeType: String): String {
        val fromTitle = title.substringAfterLast('.', "").lowercase()
        if (fromTitle in setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "ts", "flv", "m4v")) {
            return fromTitle
        }
        return when {
            mimeType.contains("matroska", ignoreCase = true) -> "mkv"
            mimeType.contains("webm", ignoreCase = true) -> "webm"
            mimeType.contains("avi", ignoreCase = true) -> "avi"
            mimeType.contains("quicktime", ignoreCase = true) -> "mov"
            else -> "mp4"
        }
    }
}
