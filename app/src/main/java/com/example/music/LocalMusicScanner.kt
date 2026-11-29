package com.example.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Scans device local audio files via MediaStore.Audio.Media with version-aware permissions:
 * - Android 13+ (API 33+): READ_MEDIA_AUDIO
 * - Android 7-12 (API 24-32): READ_EXTERNAL_STORAGE
 */
object LocalMusicScanner {

    private val ALBUM_ART_BASE_URI: Uri = Uri.parse("content://media/external/audio/albumart")

    fun requiredAudioPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasAudioPermission(context: Context): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                requiredAudioPermission()
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun scanDeviceAudio(context: Context): List<AudioTrack> {
        if (!hasAudioPermission(context)) return emptyList()

        val tracks = ArrayList<AudioTrack>(128)
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.Audio.Media.RELATIVE_PATH)
            projection.add(MediaStore.Audio.Media.VOLUME_NAME)
        } else {
            @Suppress("DEPRECATION")
            projection.add(MediaStore.Audio.Media.DATA)
        }

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 15000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection.toTypedArray(),
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                }
                val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (sizeBytes <= 0L) continue
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val volName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        volumeCol >= 0 && !cursor.isNull(volumeCol)
                    ) {
                        cursor.getString(volumeCol)?.takeIf { it.isNotBlank() }
                    } else null
                    val itemCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && volName != null) {
                        MediaStore.Audio.Media.getContentUri(volName)
                    } else {
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    }
                    val contentUri = ContentUris.withAppendedId(itemCollection, id).toString()
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol).orEmpty() else ""
                    val title = rawTitle.ifBlank { displayName.substringBeforeLast('.') }.ifBlank { "Audio Track" }
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty() else ""
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = if (albumCol >= 0) cursor.getString(albumCol).orEmpty() else ""
                    val album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "Unknown Album" else rawAlbum
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else -1L
                    val albumArt = if (albumId > 0L) {
                        ContentUris.withAppendedId(ALBUM_ART_BASE_URI, albumId).toString()
                    } else null
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty().ifBlank { "audio/mpeg" } else "audio/mpeg"
                    val addedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val folder = extractFolder(if (pathCol >= 0) cursor.getString(pathCol) else null)

                    tracks.add(
                        AudioTrack(
                            uri = contentUri,
                            title = title,
                            artist = artist,
                            album = album,
                            albumArtUri = albumArt,
                            folderName = folder,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            mimeType = mime,
                            addedAtMs = if (addedSec > 0L) addedSec * 1000L else System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        return tracks
    }

    private fun extractFolder(rawPath: String?): String {
        if (rawPath.isNullOrBlank()) return "Music"
        val cleaned = rawPath.trim().trimEnd('/', '\\')
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cleaned.substringAfterLast('/').ifBlank { "Music" }
        } else {
            runCatching { File(cleaned).parentFile?.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Music"
        }
    }
}
