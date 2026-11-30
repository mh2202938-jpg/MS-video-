package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Scalable media repository engineered to handle 5,000+ device videos cleanly.
 *
 * Device MediaStore videos are held in-memory inside StateFlows rather than bulk-inserted into
 * SQLite (preventing Android's 2 MB SQLite CursorWindow overflow and OOM crashes).
 * Room persists only user-interacted records: watch history/resume positions, favorites,
 * online stream links, manually picked files, custom SAF folders, and per-video+subtitle sync offsets.
 */
class MediaRepository(
    private val context: Context,
    private val dao: MediaDao
) {
    private val deviceMediaStoreVideos = MutableStateFlow<List<VideoRecordEntity>>(emptyList())
    private val safFolderVideos = MutableStateFlow<List<VideoRecordEntity>>(emptyList())
    private val hiddenLocalUris = MutableStateFlow<Set<String>>(emptySet())

    val localVideos: Flow<List<VideoRecordEntity>> = combine(
        deviceMediaStoreVideos,
        safFolderVideos,
        dao.observeLocalVideos(),
        hiddenLocalUris
    ) { mediaStoreList, safList, dbRecords, hidden ->
        fun canonicalKey(uriString: String): String {
            val parsed = runCatching { Uri.parse(uriString) }.getOrNull()
            val mediaId = parsed?.let { LocalVideoScanner.extractMediaStoreVideoId(it) }
            return if (mediaId != null) "ms_video:$mediaId" else uriString
        }

        val hiddenKeys = hidden.map(::canonicalKey).toSet()
        val dbByKey = HashMap<String, VideoRecordEntity>(dbRecords.size.coerceAtLeast(16))
        for (rec in dbRecords) {
            val key = canonicalKey(rec.uri)
            val existing = dbByKey[key]
            if (existing == null || rec.lastPlayedAt >= existing.lastPlayedAt) {
                dbByKey[key] = rec
            }
        }

        val merged = LinkedHashMap<String, VideoRecordEntity>(mediaStoreList.size + safList.size + dbRecords.size)

        for (v in mediaStoreList) {
            val key = canonicalKey(v.uri)
            if (v.uri in hidden || key in hiddenKeys) continue
            val saved = dbByKey[key]
            merged[key] = if (saved != null) {
                v.copy(
                    lastPositionMs = saved.lastPositionMs,
                    isFavorite = saved.isFavorite,
                    lastPlayedAt = saved.lastPlayedAt,
                    durationMs = if (v.durationMs > 0L) v.durationMs else saved.durationMs
                )
            } else {
                v
            }
        }

        for (v in safList) {
            val key = canonicalKey(v.uri)
            if (v.uri in hidden || key in hiddenKeys || merged.containsKey(key)) continue
            val saved = dbByKey[key]
            merged[key] = if (saved != null) {
                v.copy(
                    lastPositionMs = saved.lastPositionMs,
                    isFavorite = saved.isFavorite,
                    lastPlayedAt = saved.lastPlayedAt,
                    durationMs = if (v.durationMs > 0L) v.durationMs else saved.durationMs
                )
            } else {
                v
            }
        }

        // Also include manually imported non-MediaStore local files (skip stale MediaStore DB rows
        // that were deleted from device storage so moved/deleted videos never reappear as ghosts)
        for (rec in dbRecords) {
            val key = canonicalKey(rec.uri)
            if (rec.uri in hidden || key in hiddenKeys || merged.containsKey(key)) continue
            val isStaleMediaStoreRow = key.startsWith("ms_video:") && LocalVideoScanner.hasVideoStoragePermission(context)
            if (!isStaleMediaStoreRow) {
                merged[key] = rec
            }
        }

        merged.values.toList()
    }.flowOn(Dispatchers.Default)

    val history: Flow<List<VideoRecordEntity>> = dao.observeHistory()
    val onlineHistory: Flow<List<VideoRecordEntity>> = dao.observeOnlineHistory()
    val favorites: Flow<List<VideoRecordEntity>> = dao.observeFavorites()
    val folders: Flow<List<VideoFolderEntity>> = dao.observeFolders()
    val musicPlaylists: Flow<List<MusicPlaylistEntity>> = dao.observeMusicPlaylists()
    val musicPlaylistTracks: Flow<List<PlaylistTrackEntity>> = dao.observeAllPlaylistTracks()
    val transferHistory: Flow<List<TransferHistoryEntity>> = dao.observeTransferHistory()
    val downloadedVideos: Flow<List<DownloadedVideoEntity>> = dao.observeDownloadedVideos()

    suspend fun addAndScanFolder(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val (folderName, foundVideos) = LocalVideoScanner.scanFolderTree(context, treeUri)
        dao.upsertFolder(VideoFolderEntity(treeUri = treeUri.toString(), displayName = folderName))
        if (foundVideos.isNotEmpty()) {
            val combined = LinkedHashMap<String, VideoRecordEntity>()
            safFolderVideos.value.forEach { combined[it.uri] = it }
            foundVideos.forEach { combined[it.uri] = it }
            safFolderVideos.value = combined.values.toList()
        }
        foundVideos.size
    }

    suspend fun syncDeviceMemoryVideos(): Int = withContext(Dispatchers.IO) {
        val deviceVideos = LocalVideoScanner.scanDeviceMediaStore(context)
        deviceMediaStoreVideos.value = deviceVideos

        val savedFolders = runCatching { dao.getAllFolders() }.getOrDefault(emptyList())
        val safCollected = LinkedHashMap<String, VideoRecordEntity>()
        for (folder in savedFolders) {
            val uri = runCatching { Uri.parse(folder.treeUri) }.getOrNull() ?: continue
            val (_, found) = LocalVideoScanner.scanFolderTree(context, uri)
            found.forEach { safCollected[it.uri] = it }
        }
        safFolderVideos.value = safCollected.values.toList()
        deviceVideos.size + safCollected.size
    }

    suspend fun removeFolder(treeUri: String) {
        dao.deleteFolder(treeUri)
        syncDeviceMemoryVideos()
    }

    suspend fun importLocalVideos(uris: List<Uri>): List<VideoRecordEntity> = withContext(Dispatchers.IO) {
        val imported = mutableListOf<VideoRecordEntity>()
        for (uri in uris) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val existing = dao.getVideoByUri(uri.toString())
            if (existing != null) {
                imported.add(existing)
            } else {
                val entity = LocalVideoScanner.inspectSingleDocument(context, uri)
                dao.upsertVideo(entity)
                imported.add(entity)
            }
        }
        imported
    }

    suspend fun registerOnlineStream(
        normalized: NormalizedVideoUrl,
        customTitle: String?,
        recordHistory: Boolean
    ): VideoRecordEntity {
        val url = normalized.playableUrl
        val existing = dao.getVideoByUri(url)
        val cleanTitle = customTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: existing?.title?.takeIf { it.isNotBlank() }
            ?: normalized.suggestedTitle
        val now = if (recordHistory) System.currentTimeMillis() else 0L
        val record = existing?.copy(
            title = cleanTitle,
            lastPlayedAt = if (recordHistory) now else existing.lastPlayedAt
        ) ?: VideoRecordEntity(
            uri = url,
            title = cleanTitle,
            folderName = "Online Stream",
            mimeType = guessStreamMime(url),
            isOnline = true,
            lastPlayedAt = now,
            addedAt = System.currentTimeMillis()
        )
        if (recordHistory || existing != null) {
            dao.upsertVideo(record)
        }
        return record
    }

    suspend fun savePlaybackProgress(
        uri: String,
        title: String,
        folderName: String,
        sizeBytes: Long,
        mimeType: String,
        isOnline: Boolean,
        positionMs: Long,
        durationMs: Long,
        recordHistory: Boolean
    ) {
        if (!recordHistory) return
        val existing = dao.getVideoByUri(uri)
        val now = System.currentTimeMillis()
        if (existing != null) {
            dao.updatePlaybackProgress(uri, positionMs.coerceAtLeast(0L), durationMs.coerceAtLeast(0L), now)
        } else {
            dao.upsertVideo(
                VideoRecordEntity(
                    uri = uri,
                    title = title,
                    folderName = folderName.ifBlank { if (isOnline) "Online Stream" else "Device Storage" },
                    durationMs = durationMs.coerceAtLeast(0L),
                    lastPositionMs = positionMs.coerceAtLeast(0L),
                    sizeBytes = sizeBytes,
                    mimeType = mimeType,
                    isOnline = isOnline,
                    lastPlayedAt = now
                )
            )
        }
    }

    suspend fun getVideo(uri: String): VideoRecordEntity? = dao.getVideoByUri(uri)

    suspend fun toggleFavorite(video: VideoRecordEntity) {
        val existing = dao.getVideoByUri(video.uri)
        if (existing != null) {
            dao.updateFavorite(video.uri, !existing.isFavorite)
        } else {
            dao.upsertVideo(video.copy(isFavorite = true))
        }
    }

    suspend fun deleteVideoRecord(uri: String) {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull()
        val relatedUris = if (parsed != null) {
            LocalVideoScanner.buildRelatedMediaStoreUris(parsed)
        } else {
            listOf(uri)
        }
        val relatedSet = relatedUris.toSet()
        hiddenLocalUris.value = hiddenLocalUris.value + relatedSet
        for (u in relatedSet) {
            dao.deleteVideo(u)
            dao.deleteDownloadedVideoByUri(u)
        }
        deviceMediaStoreVideos.value = deviceMediaStoreVideos.value.filterNot { it.uri in relatedSet }
        safFolderVideos.value = safFolderVideos.value.filterNot { it.uri in relatedSet }
    }

    suspend fun clearHistoryForUri(uri: String) {
        dao.clearHistoryForUri(uri)
    }

    suspend fun clearHistoryForUris(uris: List<String>) {
        if (uris.isEmpty()) return
        uris.chunked(200).forEach { batch ->
            dao.clearHistoryForUris(batch)
        }
    }

    suspend fun clearAllHistory() {
        dao.clearLocalHistory()
        dao.clearNonFavoriteOnlineHistory()
        dao.resetFavoriteOnlineHistory()
    }

    // Music Playlists
    suspend fun createMusicPlaylist(name: String): MusicPlaylistEntity {
        val entity = MusicPlaylistEntity(
            id = "pl_${java.util.UUID.randomUUID().toString().replace("-", "").take(12)}",
            name = name.trim()
        )
        dao.upsertMusicPlaylist(entity)
        return entity
    }

    suspend fun deleteMusicPlaylist(playlistId: String) {
        dao.clearPlaylistTracks(playlistId)
        dao.deleteMusicPlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: String, audioUri: String) {
        dao.addTrackToPlaylist(PlaylistTrackEntity(playlistId = playlistId, audioUri = audioUri))
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, audioUri: String) {
        dao.removeTrackFromPlaylist(playlistId, audioUri)
    }

    // Transfer History
    suspend fun recordTransferHistory(entry: TransferHistoryEntity) {
        dao.upsertTransferHistory(entry)
    }

    suspend fun clearTransferHistory() {
        dao.clearTransferHistory()
    }

    // Downloaded Videos
    suspend fun saveDownloadedVideo(video: DownloadedVideoEntity) {
        dao.upsertDownloadedVideo(video)
    }

    suspend fun deleteDownloadedVideoRecord(id: String, localUri: String) {
        dao.deleteDownloadedVideoById(id)
        dao.deleteVideo(localUri)
    }

    /**
     * Removes ONLY the download list entry under Online Streaming while keeping the
     * actual downloaded video file 100% intact on device storage and in the Videos tab.
     */
    suspend fun removeDownloadedFromListOnly(id: String) {
        dao.deleteDownloadedVideoById(id)
    }

    suspend fun getSubtitleSync(videoUri: String, subtitleKey: String): SubtitleSyncEntity? =
        dao.getSubtitleSync(videoUri, subtitleKey)

    suspend fun getLatestSubtitleSyncForVideo(videoUri: String): SubtitleSyncEntity? =
        dao.getLatestSubtitleSyncForVideo(videoUri)

    suspend fun saveSubtitleSync(
        videoUri: String,
        subtitleKey: String,
        subtitleUri: String?,
        subtitleTitle: String?,
        offsetMs: Long
    ) {
        dao.upsertSubtitleSync(
            SubtitleSyncEntity(
                videoUri = videoUri,
                subtitleKey = subtitleKey,
                subtitleUri = subtitleUri,
                subtitleTitle = subtitleTitle,
                offsetMs = offsetMs,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearAllSubtitleSyncs() = dao.clearAllSubtitleSyncs()

    // Synchronized .LRC Lyrics persistence
    suspend fun getTrackLyrics(audioUri: String): TrackLyricsEntity? =
        withContext(Dispatchers.IO) { dao.getTrackLyrics(audioUri) }

    suspend fun saveTrackLyrics(audioUri: String, lrcContent: String, sourceLabel: String) =
        withContext(Dispatchers.IO) {
            dao.upsertTrackLyrics(
                TrackLyricsEntity(
                    audioUri = audioUri,
                    lrcContent = lrcContent,
                    sourceLabel = sourceLabel,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    suspend fun deleteTrackLyrics(audioUri: String) =
        withContext(Dispatchers.IO) { dao.deleteTrackLyrics(audioUri) }

    private fun guessStreamMime(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains(".m3u8") -> "application/x-mpegURL"
            lower.contains(".mpd") -> "application/dash+xml"
            lower.contains(".mkv") -> "video/x-matroska"
            lower.contains(".webm") -> "video/webm"
            else -> "video/mp4"
        }
    }
}
