package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    // Local & all video records
    @Query("SELECT * FROM video_records WHERE isOnline = 0 ORDER BY addedAt DESC")
    fun observeLocalVideos(): Flow<List<VideoRecordEntity>>

    @Query("SELECT * FROM video_records WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC")
    fun observeHistory(): Flow<List<VideoRecordEntity>>

    @Query("SELECT * FROM video_records WHERE isOnline = 1 ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeOnlineHistory(): Flow<List<VideoRecordEntity>>

    @Query("SELECT * FROM video_records WHERE isFavorite = 1 ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeFavorites(): Flow<List<VideoRecordEntity>>

    @Query("SELECT * FROM video_records WHERE uri = :uri LIMIT 1")
    suspend fun getVideoByUri(uri: String): VideoRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideo(video: VideoRecordEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertVideosIfAbsent(videos: List<VideoRecordEntity>)

    @Query("UPDATE video_records SET lastPositionMs = :positionMs, durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END, lastPlayedAt = :playedAt WHERE uri = :uri")
    suspend fun updatePlaybackProgress(uri: String, positionMs: Long, durationMs: Long, playedAt: Long)

    @Query("UPDATE video_records SET isFavorite = :isFavorite WHERE uri = :uri")
    suspend fun updateFavorite(uri: String, isFavorite: Boolean)

    @Query("DELETE FROM video_records WHERE uri = :uri")
    suspend fun deleteVideo(uri: String)

    @Query("UPDATE video_records SET lastPlayedAt = 0, lastPositionMs = 0 WHERE isOnline = 0")
    suspend fun clearLocalHistory()

    @Query("UPDATE video_records SET lastPlayedAt = 0, lastPositionMs = 0 WHERE uri = :uri")
    suspend fun clearHistoryForUri(uri: String)

    @Query("UPDATE video_records SET lastPlayedAt = 0, lastPositionMs = 0 WHERE uri IN (:uris)")
    suspend fun clearHistoryForUris(uris: List<String>)

    @Query("DELETE FROM video_records WHERE isOnline = 1 AND isFavorite = 0")
    suspend fun clearNonFavoriteOnlineHistory()

    @Query("UPDATE video_records SET lastPlayedAt = 0, lastPositionMs = 0 WHERE isOnline = 1 AND isFavorite = 1")
    suspend fun resetFavoriteOnlineHistory()

    // Folders
    @Query("SELECT * FROM video_folders ORDER BY addedAt DESC")
    fun observeFolders(): Flow<List<VideoFolderEntity>>

    @Query("SELECT * FROM video_folders")
    suspend fun getAllFolders(): List<VideoFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: VideoFolderEntity)

    @Query("DELETE FROM video_folders WHERE treeUri = :treeUri")
    suspend fun deleteFolder(treeUri: String)

    // Per-video + per-subtitle sync settings
    @Query("SELECT * FROM subtitle_sync WHERE videoUri = :videoUri AND subtitleKey = :subtitleKey LIMIT 1")
    suspend fun getSubtitleSync(videoUri: String, subtitleKey: String): SubtitleSyncEntity?

    @Query("SELECT * FROM subtitle_sync WHERE videoUri = :videoUri ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestSubtitleSyncForVideo(videoUri: String): SubtitleSyncEntity?

    @Query("SELECT * FROM subtitle_sync WHERE videoUri = :videoUri ORDER BY updatedAt DESC")
    fun observeSubtitleSyncsForVideo(videoUri: String): Flow<List<SubtitleSyncEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubtitleSync(entity: SubtitleSyncEntity)

    @Query("DELETE FROM subtitle_sync")
    suspend fun clearAllSubtitleSyncs()

    // Music playlists
    @Query("SELECT * FROM music_playlists ORDER BY createdAt DESC")
    fun observeMusicPlaylists(): Flow<List<MusicPlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMusicPlaylist(playlist: MusicPlaylistEntity)

    @Query("DELETE FROM music_playlists WHERE id = :playlistId")
    suspend fun deleteMusicPlaylist(playlistId: String)

    @Query("DELETE FROM music_playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Query("SELECT * FROM music_playlist_tracks ORDER BY addedAt ASC")
    fun observeAllPlaylistTracks(): Flow<List<PlaylistTrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrackToPlaylist(entry: PlaylistTrackEntity)

    @Query("DELETE FROM music_playlist_tracks WHERE playlistId = :playlistId AND audioUri = :audioUri")
    suspend fun removeTrackFromPlaylist(playlistId: String, audioUri: String)

    // File transfer history
    @Query("SELECT * FROM transfer_history ORDER BY timestampMs DESC LIMIT 100")
    fun observeTransferHistory(): Flow<List<TransferHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransferHistory(entry: TransferHistoryEntity)

    @Query("DELETE FROM transfer_history")
    suspend fun clearTransferHistory()

    // Downloaded videos
    @Query("SELECT * FROM downloaded_videos ORDER BY downloadedAt DESC")
    fun observeDownloadedVideos(): Flow<List<DownloadedVideoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadedVideo(video: DownloadedVideoEntity)

    @Query("DELETE FROM downloaded_videos WHERE id = :id")
    suspend fun deleteDownloadedVideoById(id: String)

    @Query("DELETE FROM downloaded_videos WHERE localUri = :uri")
    suspend fun deleteDownloadedVideoByUri(uri: String)

    // Synchronized .LRC Lyrics per audio track
    @Query("SELECT * FROM track_lyrics WHERE audioUri = :audioUri LIMIT 1")
    suspend fun getTrackLyrics(audioUri: String): TrackLyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrackLyrics(entity: TrackLyricsEntity)

    @Query("DELETE FROM track_lyrics WHERE audioUri = :audioUri")
    suspend fun deleteTrackLyrics(audioUri: String)
}


