package com.example.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Size
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import com.example.MainActivity
import com.example.R
import com.example.music.AudioTrack
import com.example.music.MusicPlayerManager
import com.example.ui.components.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ActiveMediaKind {
    VIDEO,
    MUSIC
}

/**
 * Unified Foreground Media Playback Service for MS Player.
 *
 * Powers the persistent system media notification & lock-screen controls for BOTH:
 * - Video playback (foreground, background playback, Video-to-Audio mode, and PiP-closed continuation)
 * - Music playback (full queue, album artwork, Previous / Play-Pause / Next, progress bar)
 */
@OptIn(UnstableApi::class)
class PlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeKind: ActiveMediaKind = ActiveMediaKind.VIDEO
    private var mediaSession: MediaSession? = null
    private var sessionBoundKind: ActiveMediaKind? = null
    private var tickerJob: Job? = null
    private var artworkJob: Job? = null
    private var cachedArtKey: String? = null
    private var cachedArtwork: Bitmap? = null
    private var isForegroundStarted = false

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val action = intent?.action ?: ACTION_SYNC_VIDEO

        when (action) {
            ACTION_SYNC_VIDEO -> {
                activeKind = ActiveMediaKind.VIDEO
                ensureSessionFor(ActiveMediaKind.VIDEO)
                refreshArtworkIfNeeded()
                postOrUpdateNotification(forceForeground = true)
                startTicker()
            }
            ACTION_SYNC_MUSIC -> {
                activeKind = ActiveMediaKind.MUSIC
                ensureSessionFor(ActiveMediaKind.MUSIC)
                refreshArtworkIfNeeded()
                postOrUpdateNotification(forceForeground = true)
                startTicker()
            }
            ACTION_PLAY_PAUSE -> {
                if (activeKind == ActiveMediaKind.MUSIC) {
                    MusicPlayerManager.togglePlayPause(applicationContext)
                } else {
                    PlayerManager.togglePlayPause(applicationContext)
                }
                postOrUpdateNotification(forceForeground = !isForegroundStarted)
            }
            ACTION_NEXT -> {
                if (activeKind == ActiveMediaKind.MUSIC) {
                    MusicPlayerManager.playNext(applicationContext)
                } else {
                    if (!PlayerManager.playNextVideo(applicationContext)) {
                        PlayerManager.seekRelative(10_000L)
                    }
                }
                refreshArtworkIfNeeded()
                postOrUpdateNotification(forceForeground = !isForegroundStarted)
            }
            ACTION_PREVIOUS -> {
                if (activeKind == ActiveMediaKind.MUSIC) {
                    MusicPlayerManager.playPrevious(applicationContext)
                } else {
                    if (!PlayerManager.playPreviousVideo(applicationContext)) {
                        PlayerManager.seekRelative(-10_000L)
                    }
                }
                refreshArtworkIfNeeded()
                postOrUpdateNotification(forceForeground = !isForegroundStarted)
            }
            ACTION_STOP -> {
                if (!isForegroundStarted) {
                    postOrUpdateNotification(forceForeground = true)
                }
                if (activeKind == ActiveMediaKind.MUSIC) {
                    MusicPlayerManager.pause(applicationContext)
                } else {
                    PlayerManager.pause(applicationContext)
                }
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                postOrUpdateNotification(forceForeground = !isForegroundStarted)
                startTicker()
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureSessionFor(kind: ActiveMediaKind) {
        if (mediaSession != null && sessionBoundKind == kind) return
        mediaSession?.release()
        mediaSession = null

        val targetPlayer: Player = when (kind) {
            ActiveMediaKind.VIDEO -> PlayerManager.getOrCreatePlayer(applicationContext)
            ActiveMediaKind.MUSIC -> MusicPlayerManager.getOrCreatePlayer(applicationContext)
        }
        val sessionActivityIntent = createOpenAppPendingIntent(kind)
        mediaSession = runCatching {
            MediaSession.Builder(this, targetPlayer)
                .setId("ms_player_${kind.name.lowercase()}_${System.currentTimeMillis()}")
                .setSessionActivity(sessionActivityIntent)
                .build()
        }.getOrNull()
        sessionBoundKind = kind
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = serviceScope.launch {
            while (isActive) {
                val playing = when (activeKind) {
                    ActiveMediaKind.VIDEO -> PlayerManager.state.value.isPlaying
                    ActiveMediaKind.MUSIC -> MusicPlayerManager.state.value.isPlaying
                }
                val hasMedia = when (activeKind) {
                    ActiveMediaKind.VIDEO -> PlayerManager.state.value.currentUri != null
                    ActiveMediaKind.MUSIC -> MusicPlayerManager.state.value.currentTrack != null
                }
                if (!hasMedia) {
                    stopForegroundCompat()
                    stopSelf()
                    break
                }
                if (activeKind == ActiveMediaKind.VIDEO) {
                    PlayerManager.syncPositionTick()
                }
                refreshArtworkIfNeeded()
                postOrUpdateNotification(forceForeground = !isForegroundStarted)
                delay(if (playing) 1000L else 2500L)
            }
        }
    }

    private fun refreshArtworkIfNeeded() {
        val key = when (activeKind) {
            ActiveMediaKind.VIDEO -> {
                val vs = PlayerManager.state.value
                if (vs.isVaultVideo || vs.isOnline) "vault_or_online" else "video:${vs.currentUri.orEmpty()}"
            }
            ActiveMediaKind.MUSIC -> {
                val track = MusicPlayerManager.state.value.currentTrack
                "music:${track?.uri.orEmpty()}:${track?.albumArtUri.orEmpty()}"
            }
        }
        if (key == cachedArtKey) return
        cachedArtKey = key
        cachedArtwork = null
        artworkJob?.cancel()

        if (key == "vault_or_online" || key.endsWith(":")) return

        artworkJob = serviceScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                when (activeKind) {
                    ActiveMediaKind.VIDEO -> {
                        val uriStr = PlayerManager.state.value.currentUri
                        if (!uriStr.isNullOrBlank()) loadVideoThumbnail(applicationContext, uriStr) else null
                    }
                    ActiveMediaKind.MUSIC -> {
                        val track = MusicPlayerManager.state.value.currentTrack
                        if (track != null) MusicPlayerManager.loadAlbumArtBitmap(applicationContext, track) else null
                    }
                }
            }
            if (cachedArtKey == key) {
                cachedArtwork = loaded
                postOrUpdateNotification(forceForeground = !isForegroundStarted)
            }
        }
    }

    private fun postOrUpdateNotification(forceForeground: Boolean) {
        val notification = buildNotification()
        val manager = getSystemService(NotificationManager::class.java)
        if (forceForeground || !isForegroundStarted) {
            runCatching {
                val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
                isForegroundStarted = true
            }.onFailure {
                runCatching { manager?.notify(NOTIFICATION_ID, notification) }
            }
        } else {
            runCatching { manager?.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun buildNotification(): Notification {
        val isMusic = activeKind == ActiveMediaKind.MUSIC
        val title: String
        val subtitle: String
        val isPlaying: Boolean
        val positionMs: Long
        val durationMs: Long

        if (isMusic) {
            val ms = MusicPlayerManager.state.value
            val track = ms.currentTrack
            title = track?.title?.ifBlank { "MS Player Music" } ?: "MS Player Music"
            val artistAlbum = listOfNotNull(
                track?.artist?.takeIf { it.isNotBlank() },
                track?.album?.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            positionMs = ms.positionMs.coerceAtLeast(0L)
            durationMs = ms.durationMs.coerceAtLeast(0L)
            val timeStr = if (durationMs > 0L) {
                "${formatDuration(positionMs)} / ${formatDuration(durationMs)}"
            } else {
                formatDuration(positionMs)
            }
            subtitle = if (artistAlbum.isNotBlank()) "$artistAlbum • $timeStr" else timeStr
            isPlaying = ms.isPlaying
        } else {
            val vs = PlayerManager.state.value
            title = if (vs.isVaultVideo) "Private Video" else vs.title.ifBlank { "MS Player" }
            positionMs = vs.positionMs.coerceAtLeast(0L)
            durationMs = vs.durationMs.coerceAtLeast(0L)
            val modeLabel = if (vs.isAudioOnlyMode) "Audio Mode" else "Video Playback"
            val timeStr = if (durationMs > 0L) {
                "${formatDuration(positionMs)} / ${formatDuration(durationMs)}"
            } else {
                formatDuration(positionMs)
            }
            subtitle = "$modeLabel • $timeStr"
            isPlaying = vs.isPlaying
        }

        val prevIntent = createServicePendingIntent(ACTION_PREVIOUS, 101)
        val playPauseIntent = createServicePendingIntent(ACTION_PLAY_PAUSE, 102)
        val nextIntent = createServicePendingIntent(ACTION_NEXT, 103)
        val stopIntent = createServicePendingIntent(ACTION_STOP, 104)

        val playPauseIcon = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (isPlaying) "Pause" else "Play"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(createOpenAppPendingIntent(activeKind))
            .setDeleteIntent(stopIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .setShowWhen(false)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevIntent)
            .addAction(playPauseIcon, playPauseLabel, playPauseIntent)
            .addAction(android.R.drawable.ic_media_next, "Next", nextIntent)

        cachedArtwork?.let { bmp ->
            builder.setLargeIcon(bmp)
        }

        if (durationMs > 0L) {
            val maxUnits = 1000
            val progressUnits = ((positionMs.toDouble() / durationMs.toDouble()) * maxUnits)
                .toInt()
                .coerceIn(0, maxUnits)
            builder.setProgress(maxUnits, progressUnits, false)
        }

        mediaSession?.let { session ->
            val mediaStyle = MediaStyleNotificationHelper.MediaStyle(session)
                .setShowActionsInCompactView(0, 1, 2)
            builder.setStyle(mediaStyle)
        }

        return builder.build()
    }

    private fun createOpenAppPendingIntent(kind: ActiveMediaKind): PendingIntent {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_KIND, kind.name)
        }
        return PendingIntent.getActivity(
            this,
            200 + kind.ordinal,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun createServicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "MS Player Playback Controls",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Persistent media playback controls for videos and music"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun stopForegroundCompat() {
        if (isForegroundStarted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            isForegroundStarted = false
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val videoPlaying = PlayerManager.state.value.isPlaying
        val musicPlaying = MusicPlayerManager.state.value.isPlaying
        if (!videoPlaying && !musicPlaying) {
            stopForegroundCompat()
            stopSelf()
        }
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        artworkJob?.cancel()
        mediaSession?.release()
        mediaSession = null
        serviceScope.cancel()
        stopForegroundCompat()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "ms_player_media_playback_channel"
        private const val NOTIFICATION_ID = 4101

        const val EXTRA_OPEN_KIND = "extra_open_kind"
        const val ACTION_SYNC_VIDEO = "com.example.player.ACTION_SYNC_VIDEO"
        const val ACTION_SYNC_MUSIC = "com.example.player.ACTION_SYNC_MUSIC"
        const val ACTION_PLAY_PAUSE = "com.example.player.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.player.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.example.player.ACTION_PREVIOUS"
        const val ACTION_STOP = "com.example.player.ACTION_STOP"

        fun notifyVideoActive(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, PlaybackService::class.java).apply {
                action = ACTION_SYNC_VIDEO
            }
            startSafely(appCtx, intent)
        }

        fun notifyMusicActive(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, PlaybackService::class.java).apply {
                action = ACTION_SYNC_MUSIC
            }
            startSafely(appCtx, intent)
        }

        fun stopNotification(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, PlaybackService::class.java))
            }
        }

        private fun startSafely(context: Context, intent: Intent) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure {
                runCatching { context.startService(intent) }
            }
        }

        private fun loadVideoThumbnail(context: Context, uriString: String): Bitmap? {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
                val thumb = runCatching {
                    context.contentResolver.loadThumbnail(uri, Size(384, 384), null)
                }.getOrNull()
                if (thumb != null) return thumb
            }
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}
