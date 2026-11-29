package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_records")
data class VideoRecordEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val folderName: String,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val isOnline: Boolean = false,
    val isFavorite: Boolean = false,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "subtitle_sync",
    primaryKeys = ["videoUri", "subtitleKey"]
)
data class SubtitleSyncEntity(
    val videoUri: String,
    val subtitleKey: String,
    val subtitleUri: String? = null,
    val subtitleTitle: String? = null,
    val offsetMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "video_folders")
data class VideoFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "music_playlists")
data class MusicPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "music_playlist_tracks",
    primaryKeys = ["playlistId", "audioUri"]
)
data class PlaylistTrackEntity(
    val playlistId: String,
    val audioUri: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey val id: String,
    val direction: String, // "SENT" or "RECEIVED"
    val fileName: String,
    val fileSizeBytes: Long,
    val peerName: String,
    val transportLabel: String, // "Wi-Fi Direct", "Local Wi-Fi", "Hotspot", "Bluetooth"
    val averageSpeedMbps: Float,
    val verifiedSha256: Boolean,
    val status: String, // "COMPLETED", "CANCELLED", "FAILED"
    val savedUri: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloaded_videos")
data class DownloadedVideoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceUrl: String,
    val localUri: String,
    val localPath: String,
    val sizeBytes: Long,
    val mimeType: String = "video/mp4",
    val downloadedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "track_lyrics")
data class TrackLyricsEntity(
    @PrimaryKey val audioUri: String,
    val lrcContent: String,
    val sourceLabel: String = "Manual",
    val updatedAt: Long = System.currentTimeMillis()
)


