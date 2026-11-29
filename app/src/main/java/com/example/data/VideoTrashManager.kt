package com.example.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class TrashedVideoItem(
    val id: String,
    val originalTitle: String,
    val originalUri: String,
    val originalFolder: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val mimeType: String,
    val trashedAtMs: Long,
    val trashFilePath: String
) {
    fun daysRemaining(nowMs: Long = System.currentTimeMillis()): Int {
        val elapsedMs = (nowMs - trashedAtMs).coerceAtLeast(0L)
        val elapsedDays = (elapsedMs / DAY_MS).toInt()
        return (RETENTION_DAYS - elapsedDays).coerceIn(0, RETENTION_DAYS)
    }

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        return (nowMs - trashedAtMs) >= RETENTION_DAYS * DAY_MS
    }

    companion object {
        const val RETENTION_DAYS = 30
        const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}

/**
 * Recoverable Trash File / Recycle Bin for MS Player videos.
 * Stores deleted videos safely inside app-private storage (`filesDir/ms_video_trash`) for 30 days
 * with instant Restore back to `Movies/MS Player Restored` or Permanent Delete.
 */
class VideoTrashManager(context: Context) {

    companion object {
        private const val TAG = "VideoTrashManager"
        private const val TRASH_DIR_NAME = "ms_video_trash"
        private const val MANIFEST_NAME = "trash_manifest.json"
        const val RESTORED_SUBFOLDER = "MS Player Restored"
    }

    private val appContext = context.applicationContext
    private val trashDir: File = File(appContext.filesDir, TRASH_DIR_NAME).apply { mkdirs() }
    private val manifestFile: File = File(trashDir, MANIFEST_NAME)
    private val lock = Any()

    private val _trashedVideos = MutableStateFlow<List<TrashedVideoItem>>(emptyList())
    val trashedVideos: StateFlow<List<TrashedVideoItem>> = _trashedVideos.asStateFlow()

    init {
        reloadAndPurgeExpired()
    }

    fun reloadAndPurgeExpired() {
        synchronized(lock) {
            val loaded = readManifestLocked()
            val now = System.currentTimeMillis()
            val kept = mutableListOf<TrashedVideoItem>()
            var changed = false
            for (item in loaded) {
                val file = File(item.trashFilePath)
                if (!file.exists() || item.isExpired(now)) {
                    runCatching { file.delete() }
                    changed = true
                } else {
                    kept.add(item)
                }
            }
            if (changed) {
                writeManifestLocked(kept)
            }
            _trashedVideos.value = kept.sortedByDescending { it.trashedAtMs }
        }
    }

    /**
     * Stages a copy of the video in the Trash directory BEFORE deleting the original from storage.
     * Call [commitStagedTrash] once original storage deletion succeeds, or [rollbackStagedTrash] if
     * the user cancels Android's system delete prompt.
     */
    suspend fun stageCopyToTrash(video: VideoRecordEntity): TrashedVideoItem? = withContext(Dispatchers.IO) {
        try {
            if (!trashDir.exists()) trashDir.mkdirs()
            val id = UUID.randomUUID().toString()
            val ext = inferExtension(video.title, video.mimeType)
            val destFile = File(trashDir, "$id.$ext")
            val uri = Uri.parse(video.uri)
            val copiedBytes = copyUriToFile(uri, destFile)
            if (copiedBytes <= 0L || !destFile.exists()) {
                runCatching { destFile.delete() }
                return@withContext null
            }
            TrashedVideoItem(
                id = id,
                originalTitle = video.title.ifBlank { "Video" },
                originalUri = video.uri,
                originalFolder = video.folderName.ifBlank { "Videos" },
                sizeBytes = if (copiedBytes > 0L) copiedBytes else video.sizeBytes,
                durationMs = video.durationMs,
                mimeType = video.mimeType.ifBlank { "video/mp4" },
                trashedAtMs = System.currentTimeMillis(),
                trashFilePath = destFile.absolutePath
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed staging video into trash: ${video.title}", e)
            null
        }
    }

    fun commitStagedTrash(item: TrashedVideoItem) {
        synchronized(lock) {
            val current = readManifestLocked().filterNot { it.id == item.id }.toMutableList()
            current.add(0, item)
            writeManifestLocked(current)
            _trashedVideos.value = current.sortedByDescending { it.trashedAtMs }
        }
    }

    fun commitStagedTrashBatch(items: List<TrashedVideoItem>) {
        if (items.isEmpty()) return
        synchronized(lock) {
            val ids = items.map { it.id }.toSet()
            val current = readManifestLocked().filterNot { it.id in ids }.toMutableList()
            current.addAll(0, items)
            writeManifestLocked(current)
            _trashedVideos.value = current.sortedByDescending { it.trashedAtMs }
        }
    }

    fun rollbackStagedTrash(item: TrashedVideoItem) {
        runCatching { File(item.trashFilePath).delete() }
    }

    fun rollbackStagedTrashBatch(items: List<TrashedVideoItem>) {
        items.forEach { rollbackStagedTrash(it) }
    }

    /**
     * Restores a trashed video back into public MediaStore `Movies/MS Player Restored` and removes it from Trash.
     */
    suspend fun restoreFromTrash(item: TrashedVideoItem): Uri? = withContext(Dispatchers.IO) {
        val srcFile = File(item.trashFilePath)
        if (!srcFile.exists()) {
            removeFromManifest(item.id)
            return@withContext null
        }

        val ext = inferExtension(item.originalTitle, item.mimeType)
        val cleanBase = item.originalTitle
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .ifBlank { "Restored_Video" }
        val fileName = "$cleanBase.$ext"
        val mime = item.mimeType.ifBlank { "video/mp4" }

        val restoredUri: Uri? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/$RESTORED_SUBFOLDER"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext null
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(srcFile).use { input -> input.copyTo(out, 64 * 1024) }
                    } ?: throw IllegalStateException("Could not open restore output stream")
                    val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                    uri
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val moviesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    RESTORED_SUBFOLDER
                ).apply { mkdirs() }
                var outFile = File(moviesDir, fileName)
                if (outFile.exists()) {
                    outFile = File(moviesDir, "${cleanBase}_${System.currentTimeMillis()}.$ext")
                }
                FileInputStream(srcFile).use { input ->
                    FileOutputStream(outFile).use { out -> input.copyTo(out, 64 * 1024) }
                }
                MediaScannerConnection.scanFile(appContext, arrayOf(outFile.absolutePath), arrayOf(mime), null)
                Uri.fromFile(outFile)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed restoring trashed video: ${item.originalTitle}", e)
            null
        }

        if (restoredUri != null) {
            runCatching { srcFile.delete() }
            removeFromManifest(item.id)
        }
        restoredUri
    }

    suspend fun deletePermanentlyFromTrash(id: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val current = readManifestLocked()
            val target = current.firstOrNull { it.id == id } ?: return@withContext false
            runCatching { File(target.trashFilePath).delete() }
            val updated = current.filterNot { it.id == id }
            writeManifestLocked(updated)
            _trashedVideos.value = updated.sortedByDescending { it.trashedAtMs }
            true
        }
    }

    suspend fun emptyTrash(): Int = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val current = readManifestLocked()
            val count = current.size
            current.forEach { runCatching { File(it.trashFilePath).delete() } }
            trashDir.listFiles()?.forEach { file ->
                if (file.name != MANIFEST_NAME) runCatching { file.delete() }
            }
            writeManifestLocked(emptyList())
            _trashedVideos.value = emptyList()
            count
        }
    }

    private fun removeFromManifest(id: String) {
        synchronized(lock) {
            val updated = readManifestLocked().filterNot { it.id == id }
            writeManifestLocked(updated)
            _trashedVideos.value = updated.sortedByDescending { it.trashedAtMs }
        }
    }

    private fun copyUriToFile(uri: Uri, destFile: File): Long {
        var total = 0L
        val inputStream = when (uri.scheme?.lowercase()) {
            "file" -> uri.path?.let { FileInputStream(File(it)) }
            else -> appContext.contentResolver.openInputStream(uri)
        } ?: return 0L
        inputStream.use { input ->
            FileOutputStream(destFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    total += read
                }
                output.flush()
            }
        }
        return total
    }

    private fun inferExtension(title: String, mimeType: String): String {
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

    private fun readManifestLocked(): List<TrashedVideoItem> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        TrashedVideoItem(
                            id = o.optString("id"),
                            originalTitle = o.optString("originalTitle", "Video"),
                            originalUri = o.optString("originalUri"),
                            originalFolder = o.optString("originalFolder", "Videos"),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            durationMs = o.optLong("durationMs", 0L),
                            mimeType = o.optString("mimeType", "video/mp4"),
                            trashedAtMs = o.optLong("trashedAtMs", System.currentTimeMillis()),
                            trashFilePath = o.optString("trashFilePath")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeManifestLocked(items: List<TrashedVideoItem>) {
        runCatching {
            if (!trashDir.exists()) trashDir.mkdirs()
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("originalTitle", item.originalTitle)
                        put("originalUri", item.originalUri)
                        put("originalFolder", item.originalFolder)
                        put("sizeBytes", item.sizeBytes)
                        put("durationMs", item.durationMs)
                        put("mimeType", item.mimeType)
                        put("trashedAtMs", item.trashedAtMs)
                        put("trashFilePath", item.trashFilePath)
                    }
                )
            }
            manifestFile.writeText(arr.toString())
        }.onFailure {
            Log.e(TAG, "Failed persisting trash manifest", it)
        }
    }
}
