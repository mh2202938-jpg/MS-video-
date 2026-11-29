package com.example.sleepguard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R

/**
 * Foreground Service keeping Smart Auto Pause & Sleep Guard timers reliable even when
 * MS Player is in the background or screen is dimmed.
 *
 * Crash-hardened for Android 12–15:
 * - Always calls startForeground() inside runCatching before stopping when started via
 *   startForegroundService, preventing ForegroundServiceDidNotStartInTimeException.
 */
class SleepGuardService : Service() {

    companion object {
        const val CHANNEL_ID = "ms_sleep_guard_channel"
        const val NOTIFICATION_ID = 4410
        const val ACTION_START_OR_UPDATE = "com.example.sleepguard.START_OR_UPDATE"
        const val ACTION_PAUSE_TIMER = "com.example.sleepguard.PAUSE_TIMER"
        const val ACTION_RESUME_TIMER = "com.example.sleepguard.RESUME_TIMER"
        const val ACTION_STOP_GUARD = "com.example.sleepguard.STOP_GUARD"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { SleepGuardManager.initialize(this) }
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val initialState = SleepGuardManager.state.value
        // Satisfy Android 12+ startForegroundService() contract immediately before any stopSelf()
        startForegroundSafely(buildNotification(initialState))

        when (intent?.action) {
            ACTION_PAUSE_TIMER -> SleepGuardManager.pauseTimer(this)
            ACTION_RESUME_TIMER -> SleepGuardManager.resumeTimer(this)
            ACTION_STOP_GUARD -> {
                SleepGuardManager.stopSleepGuard(this)
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = SleepGuardManager.state.value
        if (!state.isEnabled) {
            stopForegroundSafely()
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafely(buildNotification(state))
        return START_STICKY
    }

    private fun startForegroundSafely(notification: Notification) {
        runCatching {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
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

    private fun buildNotification(state: SleepGuardState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPi = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleTimerAction = if (state.isTimerPaused) ACTION_RESUME_TIMER else ACTION_PAUSE_TIMER
        val toggleTimerLabel = if (state.isTimerPaused) "Resume Timer" else "Pause Timer"
        val togglePi = PendingIntent.getService(
            this,
            101,
            Intent(this, SleepGuardService::class.java).apply { action = toggleTimerAction },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPi = PendingIntent.getService(
            this,
            102,
            Intent(this, SleepGuardService::class.java).apply { action = ACTION_STOP_GUARD },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val activeText = SleepGuardTimeFormatter.formatHms(state.activeRemainingMs)
        val intervalText = SleepGuardTimeFormatter.formatHms(state.intervalRemainingMs)
        val statusLine = when {
            state.isSleepGuardLocked -> "Paused & Locked • Active left: $activeText"
            state.isTimerPaused -> "Timer Paused • Active left: $activeText"
            state.isVideoCurrentlyPlaying -> "Next auto-pause in $intervalText • Active left: $activeText"
            else -> "Waiting for playback • Next pause: $intervalText • Active: $activeText"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Smart Auto Pause & Sleep Guard")
            .setContentText(statusLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(statusLine))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppPi)
            .addAction(0, toggleTimerLabel, togglePi)
            .addAction(0, "Turn Off", stopPi)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Smart Auto Pause & Sleep Guard",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows live countdown for Smart Auto Pause & Sleep Guard."
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }
}

class SleepGuardAlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_INTERVAL_PAUSE = "com.example.sleepguard.ALARM_INTERVAL_PAUSE"
        const val ACTION_ACTIVE_EXPIRED = "com.example.sleepguard.ALARM_ACTIVE_EXPIRED"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        runCatching {
            SleepGuardManager.initialize(context)
            when (intent?.action) {
                ACTION_INTERVAL_PAUSE -> SleepGuardManager.triggerAutoPauseNow(context)
                ACTION_ACTIVE_EXPIRED -> SleepGuardManager.onActiveDurationAlarmExpired(context)
            }
        }
    }
}

class SleepGuardBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching { SleepGuardManager.onBootCompleted(context) }
        }
    }
}

class SleepGuardDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        runCatching { SleepGuardManager.autoEnableDeviceLockIfGranted(context) }
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        runCatching { SleepGuardManager.refreshSystemCapabilities(context) }
    }
}
