package com.example.data

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class VideoPermissionAccess {
    FULL,
    PARTIAL_SELECTED,
    DENIED
}

data class MediaPermissionSnapshot(
    val videoAccess: VideoPermissionAccess = VideoPermissionAccess.DENIED,
    val audioGranted: Boolean = false
) {
    val hasAnyVideoAccess: Boolean
        get() = videoAccess == VideoPermissionAccess.FULL || videoAccess == VideoPermissionAccess.PARTIAL_SELECTED

    val isPartialVideoAccess: Boolean
        get() = videoAccess == VideoPermissionAccess.PARTIAL_SELECTED

    val hasFullMediaAccess: Boolean
        get() = videoAccess == VideoPermissionAccess.FULL && audioGranted
}

object LocalVideoScanner {

    /**
     * Supports up to 6,000+ device videos smoothly without overflowing Android SQLite CursorWindow.
     */
    const val DEFAULT_MAX_VIDEOS = 6000

    private val SUPPORTED_VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "m4v", "flv", "wmv", "3gp", "ts", "mts", "m2ts", "mpeg", "mpg"
    )

    fun requiredVideoPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    /**
     * Runtime permissions requested from inside the app for Video & Music library access.
     * - Android 14+ (API 34+): READ_MEDIA_VIDEO, READ_MEDIA_AUDIO, READ_MEDIA_VISUAL_USER_SELECTED
     * - Android 13 (API 33): READ_MEDIA_VIDEO, READ_MEDIA_AUDIO
     * - Android 11-12 (API 30-32): READ_EXTERNAL_STORAGE
     * - Android 7-10 (API 24-29): READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE
     */
    fun requiredVideoPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    /**
     * Permissions used on Android 14+ when user already granted Selected Media access
     * and wants to select additional videos or upgrade to full video access.
     */
    fun requiredVideoReSelectionPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
        } else {
            requiredVideoPermissions()
        }
    }

    fun getVideoPermissionAccess(context: Context): VideoPermissionAccess {
        val mainGranted = runCatching {
            ContextCompat.checkSelfPermission(
                context,
                requiredVideoPermission()
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (mainGranted) return VideoPermissionAccess.FULL

        // Android 14+ (API 34+) partial selected photos/videos permission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val partialGranted = runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
            if (partialGranted) return VideoPermissionAccess.PARTIAL_SELECTED
        }
        return VideoPermissionAccess.DENIED
    }

    fun hasVideoStoragePermission(context: Context): Boolean {
        return getVideoPermissionAccess(context) != VideoPermissionAccess.DENIED
    }

    fun isVideoPermissionPermanentlyDenied(
        activity: Activity?,
        denialCount: Int,
        runtimePermanentlyDenied: Boolean = false
    ): Boolean {
        if (activity == null) return false
        if (hasVideoStoragePermission(activity)) return false
        if (runtimePermanentlyDenied) {
            return !ActivityCompat.shouldShowRequestPermissionRationale(activity, requiredVideoPermission())
        }
        // Only treat as permanently denied after at least 2 real denials (Android 11+ "Don't ask again"
        // threshold) when Android stops showing the rationale flag.
        if (denialCount < 2) return false
        return !ActivityCompat.shouldShowRequestPermissionRationale(activity, requiredVideoPermission())
    }

    fun buildAppSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
    }

    /**
     * Extracts the numeric MediaStore video row _ID from either a MediaStore content URI
     * (any volume: external, external_primary, or SD card UUID) or a MediaDocumentsProvider URI.
     */
    fun extractMediaStoreVideoId(uri: Uri): Long? {
        if (!uri.scheme.equals("content", ignoreCase = true)) return null
        if (uri.authority == MediaStore.AUTHORITY) {
            val path = uri.path.orEmpty()
            if (!path.contains("/picker/") && path.contains("/video/media/")) {
                return runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L }
            }
        }
        if (uri.authority == "com.android.providers.media.documents") {
            val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull().orEmpty()
            val parts = docId.split(":")
            if (parts.size == 2 && parts[0].equals("video", ignoreCase = true)) {
                return parts[1].toLongOrNull()?.takeIf { it > 0L }
            }
        }
        return null
    }

    /**
     * Returns all equivalent MediaStore URI string representations for a given video URI so Room,
     * caches, and Video list deduplication stay synchronized across external/external_primary/SD volumes.
     */
    fun buildRelatedMediaStoreUris(uri: Uri): List<String> {
        val raw = uri.toString()
        val id = extractMediaStoreVideoId(uri) ?: return listOf(raw)
        val out = LinkedHashSet<String>(4)
        out.add(raw)
        out.add(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            out.add(
                ContentUris.withAppendedId(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    id
                ).toString()
            )
            out.add(
                ContentUris.withAppendedId(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
                    id
                ).toString()
            )
        }
        return out.toList()
    }

    /**
     * Converts a primary-volume MediaStore URI (`external_primary`) to the standard `external`
     * form ONLY as a fallback if a device's OEM MediaProvider rejects `external_primary` in
     * `MediaStore.createDeleteRequest()`. Never alters removable SD card volume URIs.
     */
    fun toPrimaryLegacyFallbackUri(uri: Uri): Uri? {
        if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY) return null
        val path = uri.path.orEmpty()
        if (!path.startsWith("/${MediaStore.VOLUME_EXTERNAL_PRIMARY}/video/media/")) return null
        val id = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it > 0L } ?: return null
        return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
    }

    /**
     * Checks whether a MediaStore item is owned by this app (e.g., downloaded, edited, or received
     * by MS Player). On Android 11+, files NOT owned by this app must be deleted via
     * `MediaStore.createDeleteRequest()` rather than direct `ContentResolver.delete()`.
     */
    fun isMediaStoreItemOwnedByApp(context: Context, uri: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        if (!uri.scheme.equals("content", ignoreCase = true) || uri.authority != MediaStore.AUTHORITY) {
            return false
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    val owner = cursor.getString(0)
                    owner != null && owner.equals(context.packageName, ignoreCase = true)
                } else {
                    false
                }
            } ?: false
        }.getOrDefault(false)
    }

    /**
     * Resolves a MediaStore video URI with its exact, verified external storage volume
     * (e.g. `external_primary` for internal storage or `<uuid>` for removable SD card)
     * so `MediaStore.createDeleteRequest()` works reliably across all accessible volumes.
     */
    fun resolveCanonicalVolumeVideoUri(
        context: Context,
        uri: Uri,
        displayNameHint: String? = null,
        sizeBytesHint: Long = 0L
    ): Uri? {
        val resolver = context.contentResolver
        val validVolumes: Set<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { MediaStore.getExternalVolumeNames(context) }.getOrDefault(emptySet())
        } else {
            emptySet()
        }

        fun buildVerifiedVolumeUri(id: Long, volName: String?): Uri {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !volName.isNullOrBlank()) {
                val safeVol = when {
                    volName.equals(MediaStore.VOLUME_EXTERNAL, ignoreCase = true) -> null
                    validVolumes.isEmpty() || volName in validVolumes -> volName
                    else -> null
                }
                if (safeVol != null) {
                    return ContentUris.withAppendedId(MediaStore.Video.Media.getContentUri(safeVol), id)
                }
            }
            return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
        }

        // 1. Direct lookup by MediaStore _ID (handles MediaStore URIs AND MediaDocumentsProvider URIs)
        val parsedId = extractMediaStoreVideoId(uri)
        if (parsedId != null && parsedId > 0L) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val allExternal = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
                val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    arrayOf(
                        MediaStore.Video.Media._ID,
                        MediaStore.Video.Media.VOLUME_NAME,
                        MediaStore.Video.Media.IS_TRASHED
                    )
                } else {
                    arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.VOLUME_NAME)
                }
                val queried = runCatching {
                    resolver.query(
                        allExternal,
                        cols,
                        "${MediaStore.Video.Media._ID} = ?",
                        arrayOf(parsedId.toString()),
                        null
                    )?.use { c ->
                        if (!c.moveToFirst()) return@use null
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && c.columnCount > 2 && !c.isNull(2)) {
                            if (c.getInt(2) == 1) return@use null
                        }
                        val vol = if (!c.isNull(1)) c.getString(1)?.takeIf { it.isNotBlank() } else null
                        buildVerifiedVolumeUri(parsedId, vol)
                    }
                }.getOrNull()
                if (queried != null) return queried
            } else {
                // Pre-API 29: confirm row exists on external content URI
                val direct = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, parsedId)
                val exists = runCatching {
                    resolver.query(direct, arrayOf(MediaStore.Video.Media._ID), null, null, null)?.use { it.moveToFirst() }
                }.getOrDefault(false)
                if (exists == true) return direct
            }
        }

        // 2. Fallback lookup across all external volumes by DISPLAY_NAME (+ SIZE when known)
        val cleanName = displayNameHint?.trim().orEmpty()
        if (cleanName.isBlank()) {
            return if (uri.scheme.equals("content", ignoreCase = true) && uri.authority == MediaStore.AUTHORITY) uri else null
        }

        return runCatching {
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.VOLUME_NAME)
            } else {
                arrayOf(MediaStore.Video.Media._ID)
            }
            val selection = if (sizeBytesHint > 0L) {
                "${MediaStore.Video.Media.DISPLAY_NAME} = ? AND ${MediaStore.Video.Media.SIZE} = ?"
            } else {
                "${MediaStore.Video.Media.DISPLAY_NAME} = ?"
            }
            val args = if (sizeBytesHint > 0L) {
                arrayOf(cleanName, sizeBytesHint.toString())
            } else {
                arrayOf(cleanName)
            }
            resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    val vol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cursor.columnCount > 1 && !cursor.isNull(1)) {
                        cursor.getString(1)?.takeIf { it.isNotBlank() }
                    } else null
                    buildVerifiedVolumeUri(id, vol)
                } else null
            }
        }.getOrNull()
    }

    fun resolveRealFilePath(context: Context, uri: Uri): String? {
        if (uri.scheme.equals("file", ignoreCase = true)) return uri.path
        if (!uri.scheme.equals("content", ignoreCase = true)) return null
        return runCatching {
            @Suppress("DEPRECATION")
            val projection = arrayOf(MediaStore.MediaColumns.DATA)
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (col >= 0 && !cursor.isNull(col)) cursor.getString(col) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun isVideoFile(name: String?, mimeType: String?): Boolean {
        if (mimeType != null && mimeType.startsWith("video/", ignoreCase = true)) {
            return true
        }
        val ext = name?.substringAfterLast('.', "")?.lowercase() ?: return false
        return ext in SUPPORTED_VIDEO_EXTENSIONS
    }

    /**
     * Automatically scans device memory videos across all accessible external storage volumes
     * (Internal Storage + SD Card) via Android MediaStore, including Android 14 selected-media access.
     * Builds volume-accurate MediaStore URIs so playback and MediaStore.createDeleteRequest work on every volume.
     */
    suspend fun scanDeviceMediaStore(
        context: Context,
        maxVideos: Int = DEFAULT_MAX_VIDEOS
    ): List<VideoRecordEntity> = withContext(Dispatchers.IO) {
        if (!hasVideoStoragePermission(context)) return@withContext emptyList()

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projectionList = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_MODIFIED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Video.Media.VOLUME_NAME)
            projectionList.add(MediaStore.Video.Media.IS_PENDING)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projectionList.add(MediaStore.Video.Media.IS_TRASHED)
        }

        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
        val results = ArrayList<VideoRecordEntity>(256)

        runCatching {
            context.contentResolver.query(
                collection,
                projectionList.toTypedArray(),
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.VOLUME_NAME)
                } else -1
                val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.IS_PENDING)
                } else -1
                val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Video.Media.IS_TRASHED)
                } else -1

                if (idCol < 0) return@use

                while (cursor.moveToNext() && results.size < maxVideos) {
                    if (pendingCol >= 0 && !cursor.isNull(pendingCol) && cursor.getInt(pendingCol) == 1) continue
                    if (trashedCol >= 0 && !cursor.isNull(trashedCol) && cursor.getInt(trashedCol) == 1) continue

                    val id = cursor.getLong(idCol)
                    val name = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                        cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: "Video_$id"
                    } else {
                        "Video_$id"
                    }
                    val folder = if (bucketCol >= 0 && !cursor.isNull(bucketCol)) {
                        cursor.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Device Storage"
                    } else {
                        "Device Storage"
                    }
                    val durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) {
                        cursor.getLong(durationCol).coerceAtLeast(0L)
                    } else 0L
                    val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                        cursor.getLong(sizeCol).coerceAtLeast(0L)
                    } else 0L
                    val mime = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) {
                        cursor.getString(mimeCol) ?: guessMimeType(name)
                    } else guessMimeType(name)
                    val dateModifiedSec = if (dateCol >= 0 && !cursor.isNull(dateCol)) {
                        cursor.getLong(dateCol)
                    } else 0L

                    if (sizeBytes <= 0L) continue

                    val volumeName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        volumeCol >= 0 && !cursor.isNull(volumeCol)
                    ) {
                        cursor.getString(volumeCol)?.takeIf { it.isNotBlank() }
                    } else null

                    val itemCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && volumeName != null) {
                        MediaStore.Video.Media.getContentUri(volumeName)
                    } else {
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    }

                    val contentUri = ContentUris.withAppendedId(itemCollection, id)
                    results.add(
                        VideoRecordEntity(
                            uri = contentUri.toString(),
                            title = name,
                            folderName = folder,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            mimeType = mime,
                            isOnline = false,
                            addedAt = if (dateModifiedSec > 0L) dateModifiedSec * 1000L else System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        results
    }

    suspend fun scanFolderTree(context: Context, treeUri: Uri): Pair<String, List<VideoRecordEntity>> =
        withContext(Dispatchers.IO) {
            val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
                ?: return@withContext ("Folder" to emptyList())
            val rootName = rootDoc.name ?: "Videos"
            val collected = mutableListOf<VideoRecordEntity>()
            traverseDirectory(rootDoc, rootName, collected, depth = 0)
            rootName to collected
        }

    private fun traverseDirectory(
        dir: DocumentFile,
        folderName: String,
        output: MutableList<VideoRecordEntity>,
        depth: Int
    ) {
        if (depth > 4 || output.size >= DEFAULT_MAX_VIDEOS) return
        val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
        for (child in children) {
            if (output.size >= DEFAULT_MAX_VIDEOS) break
            if (child.isDirectory) {
                val subName = child.name ?: folderName
                traverseDirectory(child, subName, output, depth + 1)
            } else if (child.isFile) {
                val name = child.name ?: continue
                val mime = child.type
                if (isVideoFile(name, mime)) {
                    output.add(
                        VideoRecordEntity(
                            uri = child.uri.toString(),
                            title = name,
                            folderName = folderName,
                            durationMs = 0L,
                            sizeBytes = child.length().coerceAtLeast(0L),
                            mimeType = mime ?: guessMimeType(name),
                            isOnline = false,
                            addedAt = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    suspend fun inspectSingleDocument(
        context: Context,
        uri: Uri,
        defaultFolder: String = "Imported"
    ): VideoRecordEntity = withContext(Dispatchers.IO) {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        var sizeBytes = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: guessMimeType(displayName)
        val durationMs = extractDurationMs(context, uri)
        VideoRecordEntity(
            uri = uri.toString(),
            title = displayName,
            folderName = defaultFolder,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            isOnline = false,
            addedAt = System.currentTimeMillis()
        )
    }

    private fun extractDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun guessMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "ts", "mts", "m2ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            else -> "video/*"
        }
    }
}
