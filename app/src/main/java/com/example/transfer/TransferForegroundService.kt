package com.example.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Keeps high-speed Wi-Fi / Socket File Transfers running reliably in the background
 * or when the screen locks, holding CPU Partial WakeLock + High-Perf WifiLock.
 */
class TransferForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    companion object {
        const val CHANNEL_ID = "ms_file_transfer_channel"
        const val NOTIFICATION_ID = 4425
        const val ACTION_UPDATE = "com.example.transfer.ACTION_UPDATE"
        const val ACTION_STOP = "com.example.transfer.ACTION_STOP"
        const val ACTION_CANCEL = "com.example.transfer.ACTION_CANCEL"

        @Volatile
        private var currentSession: ActiveTransferSession = ActiveTransferSession()

        @Volatile
        private var onCancelHandler: (() -> Unit)? = null

        fun syncSession(
            context: Context,
            session: ActiveTransferSession,
            onCancel: (() -> Unit)? = null
        ) {
            currentSession = session
            if (onCancel != null) {
                onCancelHandler = onCancel
            }
            val isOngoing = session.stage == TransferStage.WAITING_FOR_APPROVAL ||
                session.stage == TransferStage.TRANSFERRING ||
                session.stage == TransferStage.PAUSED ||
                session.stage == TransferStage.VERIFYING

            runCatching {
                if (isOngoing) {
                    val intent = Intent(context, TransferForegroundService::class.java).apply {
                        action = ACTION_UPDATE
                    }
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    val intent = Intent(context, TransferForegroundService::class.java).apply {
                        action = ACTION_STOP
                    }
                    context.startService(intent)
                }
            }
        }

        fun stopService(context: Context) {
            currentSession = ActiveTransferSession()
            runCatching {
                context.stopService(Intent(context, TransferForegroundService::class.java))
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        acquireLocks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val session = currentSession
        startForegroundSafely(buildNotification(session))

        when (intent?.action) {
            ACTION_CANCEL -> {
                onCancelHandler?.invoke()
                releaseLocks()
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                releaseLocks()
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val isOngoing = session.stage == TransferStage.WAITING_FOR_APPROVAL ||
            session.stage == TransferStage.TRANSFERRING ||
            session.stage == TransferStage.PAUSED ||
            session.stage == TransferStage.VERIFYING

        if (!isOngoing) {
            releaseLocks()
            stopForegroundSafely()
            stopSelf()
            return START_NOT_STICKY
        }

        acquireLocks()
        return START_STICKY
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MSPlayer:TransferWakeLock")
                    ?.apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(30 * 60 * 1000L) // Safety 30 min max cap
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "MSPlayer:TransferWifiLock")
                    ?.apply { setReferenceCounted(false) }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun startForegroundSafely(notification: Notification) {
        runCatching {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        }.onFailure {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun stopForegroundSafely() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    private fun buildNotification(session: ActiveTransferSession): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPi = PendingIntent.getActivity(
            this,
            200,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelPi = PendingIntent.getService(
            this,
            201,
            Intent(this, TransferForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dirLabel = if (session.direction == TransferDirection.SEND) "Sending" else "Receiving"
        val title = "$dirLabel (${session.progressPercent}%) • ${session.peerName.ifBlank { "MS Player" }}"
        val filePart = session.currentFileName.ifBlank { "Preparing..." }
        val speedPart = TransferProtocol.formatSpeedMbps(session.speedBytesPerSec)
        val etaPart = TransferProtocol.formatEta(session.etaSeconds)
        val contentText = "$filePart • $speedPart • ETA $etaPart"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, session.progressPercent.coerceIn(0, 100), session.stage == TransferStage.WAITING_FOR_APPROVAL)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openAppPi)
            .addAction(0, "Cancel", cancelPi)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "High-Speed File Transfer",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Keeps offline file transfers active while screen is locked or app is backgrounded."
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }
}
