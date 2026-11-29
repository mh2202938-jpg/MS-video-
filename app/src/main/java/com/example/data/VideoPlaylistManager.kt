package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class VideoPlaylist(
    val id: String,
    val name: String,
    val videoUris: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Lightweight, zero-migration JSON persistence for user-created Video Playlists.
 */
class VideoPlaylistManager(context: Context) {

    companion object {
        private const val TAG = "VideoPlaylistManager"
        private const val FILE_NAME = "ms_video_playlists.json"
    }

    private val storeFile = File(context.applicationContext.filesDir, FILE_NAME)
    private val lock = Any()

    private val _playlists = MutableStateFlow<List<VideoPlaylist>>(emptyList())
    val playlists: StateFlow<List<VideoPlaylist>> = _playlists.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        synchronized(lock) {
            _playlists.value = readLocked().sortedByDescending { it.createdAtMs }
        }
    }

    fun createPlaylist(name: String, initialVideoUri: String? = null): VideoPlaylist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        synchronized(lock) {
            val current = readLocked().toMutableList()
            val created = VideoPlaylist(
                id = UUID.randomUUID().toString(),
                name = clean,
                videoUris = listOfNotNull(initialVideoUri),
                createdAtMs = System.currentTimeMillis()
            )
            current.add(0, created)
            writeLocked(current)
            _playlists.value = current.sortedByDescending { it.createdAtMs }
            return created
        }
    }

    fun deletePlaylist(playlistId: String) {
        synchronized(lock) {
            val updated = readLocked().filterNot { it.id == playlistId }
            writeLocked(updated)
            _playlists.value = updated.sortedByDescending { it.createdAtMs }
        }
    }

    fun addVideoToPlaylist(playlistId: String, videoUri: String): Boolean {
        synchronized(lock) {
            var added = false
            val updated = readLocked().map { pl ->
                if (pl.id == playlistId) {
                    if (videoUri in pl.videoUris) {
                        pl
                    } else {
                        added = true
                        pl.copy(videoUris = pl.videoUris + videoUri)
                    }
                } else {
                    pl
                }
            }
            if (added) {
                writeLocked(updated)
                _playlists.value = updated.sortedByDescending { it.createdAtMs }
            }
            return added
        }
    }

    fun removeVideoFromPlaylist(playlistId: String, videoUri: String) {
        synchronized(lock) {
            val updated = readLocked().map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(videoUris = pl.videoUris.filterNot { it == videoUri })
                } else {
                    pl
                }
            }
            writeLocked(updated)
            _playlists.value = updated.sortedByDescending { it.createdAtMs }
        }
    }

    fun removeVideoFromAllPlaylists(videoUri: String) {
        synchronized(lock) {
            val current = readLocked()
            val updated = current.map { pl ->
                pl.copy(videoUris = pl.videoUris.filterNot { it == videoUri })
            }
            writeLocked(updated)
            _playlists.value = updated.sortedByDescending { it.createdAtMs }
        }
    }

    private fun readLocked(): List<VideoPlaylist> {
        if (!storeFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(storeFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val urisJson = o.optJSONArray("videoUris")
                    val uris = buildList {
                        if (urisJson != null) {
                            for (j in 0 until urisJson.length()) {
                                val u = urisJson.optString(j)
                                if (u.isNotBlank()) add(u)
                            }
                        }
                    }
                    add(
                        VideoPlaylist(
                            id = o.optString("id"),
                            name = o.optString("name", "Playlist"),
                            videoUris = uris,
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeLocked(list: List<VideoPlaylist>) {
        runCatching {
            val arr = JSONArray()
            for (pl in list) {
                val urisArr = JSONArray()
                pl.videoUris.forEach { urisArr.put(it) }
                arr.put(
                    JSONObject().apply {
                        put("id", pl.id)
                        put("name", pl.name)
                        put("videoUris", urisArr)
                        put("createdAtMs", pl.createdAtMs)
                    }
                )
            }
            storeFile.writeText(arr.toString())
        }.onFailure {
            Log.e(TAG, "Failed writing video playlists", it)
        }
    }
}
