package com.example.sleepguard

import java.util.Locale

object SleepGuardPresets {
    val ACTIVE_HOURS_PRESETS: List<Int> = listOf(1, 2, 5, 10, 12, 24)
    val INTERVAL_MINUTES_PRESETS: List<Int> = listOf(5, 10, 15, 20, 30, 45, 60)
    // Delay after video auto-pauses before locking phone screen (seconds): Immediate, 10s, 30s, 1m, 2m, 5m
    val SCREEN_LOCK_DELAY_SECONDS_PRESETS: List<Int> = listOf(0, 10, 30, 60, 120, 300)
}

data class SleepGuardState(
    val isEnabled: Boolean = false,
    val isTimerPaused: Boolean = false,
    val isSleepGuardLocked: Boolean = false,
    val activeDurationHours: Int = 10,
    val intervalMinutes: Int = 30,
    val activeRemainingMs: Long = 10L * 60L * 60L * 1000L,
    val intervalRemainingMs: Long = 30L * 60L * 1000L,
    val autoLockPlayerOnPause: Boolean = true,
    val dimScreenOnPause: Boolean = true,
    val lockDeviceScreenOnPause: Boolean = false,
    val screenLockDelaySeconds: Int = 0,
    val pendingScreenLockRemainingSec: Int = 0,
    val isDeviceAdminGranted: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isVideoCurrentlyPlaying: Boolean = false,
    val pauseTriggersCount: Int = 0,
    val lastTriggeredEpochMs: Long = 0L
) {
    val activeDurationTotalMs: Long
        get() = activeDurationHours.coerceIn(1, 72) * 60L * 60L * 1000L

    val intervalDurationTotalMs: Long
        get() = intervalMinutes.coerceIn(1, 360) * 60L * 1000L

    val activeProgress: Float
        get() {
            val total = activeDurationTotalMs.coerceAtLeast(1L)
            return (activeRemainingMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }

    val intervalProgress: Float
        get() {
            val total = intervalDurationTotalMs.coerceAtLeast(1L)
            return (intervalRemainingMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

object SleepGuardTimeFormatter {
    fun formatHms(ms: Long): String {
        val safeSec = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val h = safeSec / 3600L
        val m = (safeSec % 3600L) / 60L
        val s = safeSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun formatDurationHours(hours: Int): String = "${hours}h"
    fun formatIntervalMinutes(minutes: Int): String = "${minutes}m"

    fun formatLockDelay(seconds: Int): String = when {
        seconds <= 0 -> "Immediate"
        seconds < 60 -> "${seconds}s"
        seconds % 60 == 0 -> "${seconds / 60}m"
        else -> "${seconds / 60}m ${seconds % 60}s"
    }
}
