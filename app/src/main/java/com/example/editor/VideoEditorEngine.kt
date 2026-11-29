package com.example.editor

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

enum class EditorAspectRatio(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_1_1("1:1", 1f)
}

data class CropRectNormalized(
    val left: Float = 0f,    // 0f..0.45f from left edge
    val right: Float = 1f,   // 0.55f..1f from left edge
    val top: Float = 0f,     // 0f..0.45f from top edge
    val bottom: Float = 1f   // 0.55f..1f from top edge
) {
    val isCropped: Boolean
        get() = left > 0.01f || right < 0.99f || top > 0.01f || bottom < 0.99f

    /**
     * Converts standard UI [0..1] crop edges into Media3 GL NDC coordinates [-1..1]
     * (where bottom = -1, top = +1, left = -1, right = +1).
     */
    fun toMedia3Ndc(): FloatArray {
        val ndcLeft = (left.coerceIn(0f, 0.45f) * 2f) - 1f
        val ndcRight = (right.coerceIn(0.55f, 1f) * 2f) - 1f
        val ndcTop = 1f - (top.coerceIn(0f, 0.45f) * 2f)
        val ndcBottom = 1f - (bottom.coerceIn(0.55f, 1f) * 2f)
        return floatArrayOf(ndcLeft, ndcRight, ndcBottom, ndcTop)
    }
}

data class VideoEditSpec(
    val sourceUri: String,
    val sourceTitle: String,
    val sourceDurationMs: Long,
    val sourceSizeBytes: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val rotationDegrees: Int = 0, // 0, 90, 180, 270
    val aspectRatio: EditorAspectRatio = EditorAspectRatio.ORIGINAL,
    val crop: CropRectNormalized = CropRectNormalized(),
    val brightness: Float = 0f, // -1f..+1f (0f = neutral)
    val contrast: Float = 0f,   // -1f..+1f (0f = neutral)
    val muteAudio: Boolean = false,
    val outputFileName: String = ""
)

sealed class VideoExportState {
    data object Idle : VideoExportState()
    data class Exporting(val progressPercent: Int, val stage: String) : VideoExportState()
    data class Completed(
        val outputUri: String,
        val outputDisplayName: String,
        val sizeBytes: Long
    ) : VideoExportState()
    data object Cancelled : VideoExportState()
    data class Error(val message: String) : VideoExportState()
}

/**
 * Pure validation & storage safety helpers for the Video Editor.
 */
object VideoEditorValidator {
    const val EDITED_VIDEOS_SUBFOLDER = "MS Player Edited"
    const val MIN_TRIM_DURATION_MS = 500L
    const val STORAGE_SAFETY_MARGIN_BYTES = 32L * 1024L * 1024L // 32 MB buffer

    fun sanitizeOutputFileName(rawName: String, fallbackBase: String): String {
        val base = rawName.trim()
            .substringBeforeLast(".mp4", rawName.trim())
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .ifBlank {
                val cleanedFallback = fallbackBase
                    .substringBeforeLast('.')
                    .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                    .trim()
                    .ifBlank { "MS_Edited" }
                "${cleanedFallback}_edited"
            }
        return "$base.mp4"
    }

    fun validateSpec(spec: VideoEditSpec): String? {
        if (spec.sourceUri.isBlank()) return "Please select a video to edit."
        if (spec.trimStartMs < 0L) return "Trim start cannot be negative."
        if (spec.sourceDurationMs > 0L) {
            val effectiveEnd = spec.trimEndMs.coerceAtMost(spec.sourceDurationMs)
            if (effectiveEnd - spec.trimStartMs < MIN_TRIM_DURATION_MS) {
                return "Selected clip must be at least 0.5 seconds long."
            }
        }
        if (spec.rotationDegrees !in setOf(0, 90, 180, 270)) {
            return "Rotation must be 0°, 90°, 180°, or 270°."
        }
        if (spec.crop.right - spec.crop.left < 0.1f || spec.crop.bottom - spec.crop.top < 0.1f) {
            return "Crop area is too small."
        }
        return null
    }

    fun estimateRequiredBytes(spec: VideoEditSpec): Long {
        val sourceSize = spec.sourceSizeBytes.coerceAtLeast(10L * 1024L * 1024L)
        val fraction = if (spec.sourceDurationMs > 0L) {
            val clipLen = (spec.trimEndMs - spec.trimStartMs).coerceIn(MIN_TRIM_DURATION_MS, spec.sourceDurationMs)
            (clipLen.toDouble() / spec.sourceDurationMs.toDouble()).coerceIn(0.15, 1.0)
        } else {
            1.0
        }
        return (sourceSize * fraction * 1.15).toLong() + STORAGE_SAFETY_MARGIN_BYTES
    }

    fun getAvailableBytes(dir: File): Long {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        }.getOrDefault(Long.MAX_VALUE)
    }
}

/**
 * Real Native Android Video Editor Engine powered by Media3 Transformer + media3-effect.
 *
 * Guarantees:
 * - Exports real edited MP4 using Media3 Transformer (Trim, Crop, Rotate, Aspect Ratio, Brightness, Contrast, Mute/Keep Audio).
 * - Checks free storage space before starting export.
 * - Exports into private staging first, then saves cleanly into `Movies/MS Player Edited` via MediaStore.
 * - NEVER overwrites, modifies, or deletes the original video file!
 * - Cleanly cancels active Transformer jobs and wipes temporary staging files on cancel/failure.
 */
@OptIn(UnstableApi::class)
class VideoEditorEngine(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _exportState = MutableStateFlow<VideoExportState>(VideoExportState.Idle)
    val exportState: StateFlow<VideoExportState> = _exportState.asStateFlow()

    private var activeTransformer: Transformer? = null
    private var activeStagingFile: File? = null
    private var progressRunnable: Runnable? = null

    fun resetState() {
        _exportState.value = VideoExportState.Idle
    }

    fun startExport(spec: VideoEditSpec, onExportCompleted: (() -> Unit)? = null) {
        val validationError = VideoEditorValidator.validateSpec(spec)
        if (validationError != null) {
            _exportState.value = VideoExportState.Error(validationError)
            return
        }

        // Pre-export storage space safety check
        val stagingDir = File(appContext.cacheDir, "ms_editor_staging").apply { mkdirs() }
        val neededBytes = VideoEditorValidator.estimateRequiredBytes(spec)
        val availableBytes = VideoEditorValidator.getAvailableBytes(stagingDir)
        if (availableBytes < neededBytes) {
            val needMb = (neededBytes / (1024 * 1024)).coerceAtLeast(1)
            val freeMb = (availableBytes / (1024 * 1024)).coerceAtLeast(0)
            _exportState.value = VideoExportState.Error(
                "Not enough storage space to export. Need ~${needMb} MB free, available: ${freeMb} MB."
            )
            return
        }

        val finalDisplayName = VideoEditorValidator.sanitizeOutputFileName(
            rawName = spec.outputFileName,
            fallbackBase = spec.sourceTitle
        )
        val stagingFile = File(stagingDir, "edit_${System.currentTimeMillis()}.mp4")
        activeStagingFile = stagingFile

        _exportState.value = VideoExportState.Exporting(progressPercent = 0, stage = "Preparing video pipeline...")

        mainHandler.post {
            try {
                val mediaItemBuilder = MediaItem.Builder()
                    .setUri(Uri.parse(spec.sourceUri))

                val hasTrim = spec.sourceDurationMs > 0L &&
                    (spec.trimStartMs > 0L || spec.trimEndMs < spec.sourceDurationMs - 100L)
                if (hasTrim) {
                    val clipBuilder = MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(spec.trimStartMs.coerceAtLeast(0L))
                    if (spec.trimEndMs > spec.trimStartMs) {
                        clipBuilder.setEndPositionMs(spec.trimEndMs)
                    }
                    mediaItemBuilder.setClippingConfiguration(clipBuilder.build())
                }

                val videoEffects = mutableListOf<Effect>()
                if (spec.crop.isCropped) {
                    val ndc = spec.crop.toMedia3Ndc()
                    videoEffects.add(Crop(ndc[0], ndc[1], ndc[2], ndc[3]))
                }
                if (spec.rotationDegrees != 0) {
                    // Counter-clockwise degrees in Media3 ScaleAndRotateTransformation; invert clockwise UI rotation
                    val ccwDegrees = ((360 - spec.rotationDegrees) % 360).toFloat()
                    videoEffects.add(
                        ScaleAndRotateTransformation.Builder()
                            .setRotationDegrees(ccwDegrees)
                            .build()
                    )
                }
                spec.aspectRatio.ratio?.let { ratio ->
                    videoEffects.add(
                        Presentation.createForAspectRatio(ratio, Presentation.LAYOUT_SCALE_TO_FIT)
                    )
                }
                if (kotlin.math.abs(spec.brightness) > 0.01f) {
                    videoEffects.add(Brightness(spec.brightness.coerceIn(-1f, 1f)))
                }
                if (kotlin.math.abs(spec.contrast) > 0.01f) {
                    videoEffects.add(Contrast(spec.contrast.coerceIn(-1f, 1f)))
                }

                val editedItem = EditedMediaItem.Builder(mediaItemBuilder.build())
                    .setRemoveAudio(spec.muteAudio)
                    .setEffects(Effects(emptyList(), videoEffects))
                    .build()

                val transformer = Transformer.Builder(appContext)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            stopProgressPolling()
                            activeTransformer = null
                            _exportState.value = VideoExportState.Exporting(98, "Saving to Movies/${VideoEditorValidator.EDITED_VIDEOS_SUBFOLDER}...")
                            Thread {
                                val saved = commitStagingFileToMediaStore(stagingFile, finalDisplayName)
                                runCatching { stagingFile.delete() }
                                activeStagingFile = null
                                if (saved != null) {
                                    _exportState.value = VideoExportState.Completed(
                                        outputUri = saved.first.toString(),
                                        outputDisplayName = finalDisplayName,
                                        sizeBytes = saved.second
                                    )
                                    onExportCompleted?.invoke()
                                } else {
                                    _exportState.value = VideoExportState.Error(
                                        "Export rendered, but saving to Movies storage failed. Original video is untouched."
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
                            runCatching { stagingFile.delete() }
                            activeStagingFile = null
                            _exportState.value = VideoExportState.Error(
                                exportException.localizedMessage
                                    ?: "Video export failed on this codec/device. Original video was kept untouched."
                            )
                        }
                    })
                    .build()

                activeTransformer = transformer
                transformer.start(editedItem, stagingFile.absolutePath)
                startProgressPolling(transformer)
            } catch (e: Exception) {
                stopProgressPolling()
                activeTransformer = null
                runCatching { stagingFile.delete() }
                activeStagingFile = null
                _exportState.value = VideoExportState.Error(
                    e.localizedMessage ?: "Unable to start video export. Original video is untouched."
                )
            }
        }
    }

    fun cancelExport() {
        mainHandler.post {
            stopProgressPolling()
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
            activeStagingFile?.let { runCatching { it.delete() } }
            activeStagingFile = null
            _exportState.value = VideoExportState.Cancelled
        }
    }

    private fun startProgressPolling(transformer: Transformer) {
        stopProgressPolling()
        val holder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (activeTransformer !== transformer) return
                val state = runCatching { transformer.getProgress(holder) }.getOrDefault(Transformer.PROGRESS_STATE_NOT_STARTED)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val pct = holder.progress.coerceIn(0, 97)
                    _exportState.value = VideoExportState.Exporting(pct, "Encoding edited video ($pct%)...")
                } else if (state == Transformer.PROGRESS_STATE_WAITING_FOR_AVAILABILITY) {
                    _exportState.value = VideoExportState.Exporting(5, "Initializing hardware encoder...")
                }
                mainHandler.postDelayed(this, 200L)
            }
        }
        progressRunnable = runnable
        mainHandler.postDelayed(runnable, 200L)
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private fun commitStagingFileToMediaStore(stagingFile: File, displayName: String): Pair<Uri, Long>? {
        if (!stagingFile.exists() || stagingFile.length() <= 0L) return null
        val fileLength = stagingFile.length()
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/${VideoEditorValidator.EDITED_VIDEOS_SUBFOLDER}"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = appContext.contentResolver
            val insertedUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            try {
                resolver.openOutputStream(insertedUri, "w")?.use { out ->
                    stagingFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Cannot write exported video to storage")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    resolver.update(insertedUri, done, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    resolver.query(insertedUri, arrayOf(MediaStore.Video.Media.DATA), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val path = c.getString(0)
                            if (!path.isNullOrBlank()) {
                                MediaScannerConnection.scanFile(appContext, arrayOf(path), arrayOf("video/mp4"), null)
                            }
                        }
                    }
                }
                insertedUri to fileLength
            } catch (e: Exception) {
                runCatching { resolver.delete(insertedUri, null, null) }
                throw e
            }
        }.getOrNull()
    }
}
