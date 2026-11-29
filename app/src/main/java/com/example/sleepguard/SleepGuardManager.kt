package com.example.sleepguard

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.player.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Real, production Smart Auto Pause & Sleep Guard state machine.
 *
 * Guarantees:
 * - Active Duration counts down continuously while enabled (unless manually paused).
 * - Auto Pause Interval counts down ONLY while a video is actively playing.
 * - When Auto Pause Interval hits 0: immediately pauses ExoPlayer, engages Sleep Guard Lock,
 *   optionally dims screen / releases keepScreenOn, and optionally locks device via Device Admin.
 * - NEVER auto-resumes video playback after pausing.
 * - When user manually unlocks and presses Play again while Active Duration > 0, starts a fresh interval.
 * - When Active Duration reaches 0, cleanly disables Sleep Guard, cancels alarms, and stops service.
 * - Persists state in private SharedPreferences for safe device reboot recovery.
 */
object SleepGuardManager {

    private const val PREFS_NAME = "ms_sleep_guard_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_TIMER_PAUSED = "timer_paused"
    private const val KEY_ACTIVE_HOURS = "active_hours"
    private const val KEY_INTERVAL_MIN = "interval_min"
    private const val KEY_ACTIVE_ENDS_EPOCH = "active_ends_epoch"
    private const val KEY_PAUSED_ACTIVE_REMAINING = "paused_active_remaining"
    private const val KEY_INTERVAL_REMAINING = "interval_remaining"
    private const val KEY_AUTO_LOCK_PLAYER = "auto_lock_player"
    private const val KEY_DIM_SCREEN = "dim_screen"
    private const val KEY_LOCK_DEVICE = "lock_device"
    private const val KEY_SCREEN_LOCK_DELAY_SEC = "screen_lock_delay_sec"

    private const val ALARM_REQ_INTERVAL = 4401
    private const val ALARM_REQ_ACTIVE_END = 4402

    private val scope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
    private var tickJob: Job? = null
    private var pendingScreenLockJob: Job? = null
    private var appContext: Context? = null
    private var initialized = false

    private val _state = MutableStateFlow(SleepGuardState())
    val state: StateFlow<SleepGuardState> = _state.asStateFlow()

    @Synchronized
    fun initialize(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (initialized) {
            refreshSystemCapabilities(ctx)
            return
        }
        initialized = true
        restorePersistedState(ctx)
        refreshSystemCapabilities(ctx)
    }

    fun refreshSystemCapabilities(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = ComponentName(ctx, SleepGuardDeviceAdminReceiver::class.java)
        val isAdmin = runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)

        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = runCatching {
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        }.getOrDefault(false)

        _state.update {
            it.copy(
                isDeviceAdminGranted = isAdmin,
                lockDeviceScreenOnPause = if (isAdmin) it.lockDeviceScreenOnPause else false,
                isIgnoringBatteryOptimizations = ignoringBattery
            )
        }
    }

    /**
     * Refreshes capabilities and immediately enables Lock Phone Screen when Device Admin is active.
     */
    fun autoEnableDeviceLockIfGranted(context: Context): Boolean {
        val ctx = context.applicationContext
        initialize(ctx)
        refreshSystemCapabilities(ctx)
        val granted = _state.value.isDeviceAdminGranted
        if (granted) {
            _state.update { it.copy(lockDeviceScreenOnPause = true) }
            persistState(ctx)
        }
        return granted
    }

    /**
     * Immediately locks the phone screen via DevicePolicyManager if Device Admin is active.
     */
    fun lockScreenNow(context: Context): Boolean {
        val ctx = context.applicationContext
        return runCatching {
            val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            val admin = ComponentName(ctx, SleepGuardDeviceAdminReceiver::class.java)
            if (dpm != null && dpm.isAdminActive(admin)) {
                dpm.lockNow()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun updateSettings(
        context: Context,
        activeDurationHours: Int? = null,
        intervalMinutes: Int? = null,
        autoLockPlayerOnPause: Boolean? = null,
        dimScreenOnPause: Boolean? = null,
        lockDeviceScreenOnPause: Boolean? = null,
        screenLockDelaySeconds: Int? = null
    ) {
        initialize(context)
        val ctx = context.applicationContext
        _state.update { cur ->
            val newHours = (activeDurationHours ?: cur.activeDurationHours).coerceIn(1, 72)
            val newInterval = (intervalMinutes ?: cur.intervalMinutes).coerceIn(1, 360)
            val newDelaySec = (screenLockDelaySeconds ?: cur.screenLockDelaySeconds).coerceIn(0, 3600)
            val newActiveMs = newHours * 60L * 60L * 1000L
            val newIntervalMs = newInterval * 60L * 1000L
            cur.copy(
                activeDurationHours = newHours,
                intervalMinutes = newInterval,
                activeRemainingMs = if (cur.isEnabled && activeDurationHours == null) {
                    cur.activeRemainingMs.coerceAtMost(newActiveMs)
                } else {
                    newActiveMs
                },
                intervalRemainingMs = if (cur.isEnabled && intervalMinutes == null) {
                    cur.intervalRemainingMs.coerceAtMost(newIntervalMs)
                } else {
                    newIntervalMs
                },
                autoLockPlayerOnPause = autoLockPlayerOnPause ?: cur.autoLockPlayerOnPause,
                dimScreenOnPause = dimScreenOnPause ?: cur.dimScreenOnPause,
                lockDeviceScreenOnPause = (lockDeviceScreenOnPause ?: cur.lockDeviceScreenOnPause) && cur.isDeviceAdminGranted,
                screenLockDelaySeconds = newDelaySec
            )
        }
        persistState(ctx)
        if (_state.value.isEnabled) {
            scheduleAlarms(ctx)
            updateForegroundService(ctx)
        }
    }

    fun startSleepGuard(context: Context) {
        initialize(context)
        val ctx = context.applicationContext
        val cur = _state.value
        val activeMs = cur.activeDurationTotalMs
        val intervalMs = cur.intervalDurationTotalMs
        val playingNow = PlayerManager.state.value.isPlaying ||
            com.example.music.MusicPlayerManager.state.value.isPlaying

        _state.update {
            it.copy(
                isEnabled = true,
                isTimerPaused = false,
                isSleepGuardLocked = false,
                activeRemainingMs = activeMs,
                intervalRemainingMs = intervalMs,
                isVideoCurrentlyPlaying = playingNow
            )
        }
        persistState(ctx)
        ensureTickerRunning()
        scheduleAlarms(ctx)
        startForegroundServiceSafely(ctx)
    }

    fun stopSleepGuard(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        tickJob?.cancel()
        tickJob = null
        cancelPendingScreenLock()
        cancelAlarms(ctx)

        _state.update {
            it.copy(
                isEnabled = false,
                isTimerPaused = false,
                isSleepGuardLocked = false,
                pendingScreenLockRemainingSec = 0,
                activeRemainingMs = it.activeDurationTotalMs,
                intervalRemainingMs = it.intervalDurationTotalMs
            )
        }
        persistState(ctx)
        stopForegroundService(ctx)
    }

    private fun cancelPendingScreenLock() {
        pendingScreenLockJob?.cancel()
        pendingScreenLockJob = null
        if (_state.value.pendingScreenLockRemainingSec > 0) {
            _state.update { it.copy(pendingScreenLockRemainingSec = 0) }
        }
    }

    fun pauseTimer(context: Context) {
        val ctx = context.applicationContext
        if (!_state.value.isEnabled) return
        _state.update { it.copy(isTimerPaused = true) }
        cancelAlarms(ctx)
        persistState(ctx)
        updateForegroundService(ctx)
    }

    fun resumeTimer(context: Context) {
        val ctx = context.applicationContext
        if (!_state.value.isEnabled) return
        _state.update { it.copy(isTimerPaused = false) }
        persistState(ctx)
        ensureTickerRunning()
        scheduleAlarms(ctx)
        updateForegroundService(ctx)
    }

    /**
     * Called when user explicitly unlocks Sleep Guard Lock Mode in the player.
     * Note: Does NOT auto-play the video! User must still manually press Play.
     */
    fun unlockSleepGuardPlayerLock() {
        cancelPendingScreenLock()
        _state.update {
            it.copy(
                isSleepGuardLocked = false,
                pendingScreenLockRemainingSec = 0,
                intervalRemainingMs = if (it.intervalRemainingMs <= 0L) it.intervalDurationTotalMs else it.intervalRemainingMs
            )
        }
        appContext?.let { ctx ->
            persistState(ctx)
            updateForegroundService(ctx)
        }
    }

    /**
     * Hook invoked by PlayerManager whenever ExoPlayer playback state changes (play / pause / stop).
     * Never auto-plays a video; only tracks when a user manually starts playing again to arm the
     * next Auto Pause Interval cycle.
     */
    fun onPlaybackPlayingChanged(isPlaying: Boolean) {
        val cur = _state.value
        if (!cur.isEnabled) {
            _state.update { it.copy(isVideoCurrentlyPlaying = isPlaying) }
            return
        }

        // If Sleep Guard Lock is still active, reject any stray play attempt immediately!
        if (isPlaying && cur.isSleepGuardLocked) {
            PlayerManager.pause()
            return
        }
        if (isPlaying) {
            cancelPendingScreenLock()
        }

        val freshInterval = if (isPlaying && (!cur.isVideoCurrentlyPlaying || cur.intervalRemainingMs <= 0L)) {
            if (cur.intervalRemainingMs <= 0L || cur.lastTriggeredEpochMs > 0L && !cur.isVideoCurrentlyPlaying && cur.intervalRemainingMs == cur.intervalDurationTotalMs) {
                cur.intervalDurationTotalMs
            } else {
                cur.intervalRemainingMs
            }
        } else {
            cur.intervalRemainingMs
        }

        _state.update {
            it.copy(
                isVideoCurrentlyPlaying = isPlaying,
                intervalRemainingMs = freshInterval
            )
        }

        appContext?.let { ctx ->
            persistState(ctx)
            scheduleAlarms(ctx)
            updateForegroundService(ctx)
        }
    }

    /**
     * Triggered when the Auto Pause Interval reaches zero (from in-process ticker OR AlarmManager).
     */
    fun triggerAutoPauseNow(context: Context? = null) {
        val ctx = context?.applicationContext ?: appContext
        val cur = _state.value
        if (!cur.isEnabled || cur.isTimerPaused) return

        // 1. Immediately pause video & music playback (NEVER auto-restart!)
        PlayerManager.pause()
        com.example.music.MusicPlayerManager.pause()

        // 2. Engage Sleep Guard Lock + reset interval for the NEXT time user manually hits Play
        _state.update {
            it.copy(
                isVideoCurrentlyPlaying = false,
                isSleepGuardLocked = it.autoLockPlayerOnPause,
                intervalRemainingMs = it.intervalDurationTotalMs,
                pauseTriggersCount = it.pauseTriggersCount + 1,
                lastTriggeredEpochMs = System.currentTimeMillis()
            )
        }

        // 3. Optionally lock phone screen via DevicePolicyManager (immediately OR after user's chosen delay)
        if (ctx != null && cur.lockDeviceScreenOnPause) {
            val delaySec = cur.screenLockDelaySeconds.coerceIn(0, 3600)
            cancelPendingScreenLock()
            if (delaySec <= 0) {
                lockScreenNow(ctx)
            } else {
                _state.update { it.copy(pendingScreenLockRemainingSec = delaySec) }
                pendingScreenLockJob = scope.launch {
                    var rem = delaySec
                    while (isActive && rem > 0) {
                        delay(1_000L)
                        rem--
                        val latest = _state.value
                        if (!latest.isEnabled || latest.isVideoCurrentlyPlaying) {
                            _state.update { it.copy(pendingScreenLockRemainingSec = 0) }
                            return@launch
                        }
                        _state.update { it.copy(pendingScreenLockRemainingSec = rem) }
                    }
                    val latest = _state.value
                    if (isActive && latest.isEnabled && !latest.isVideoCurrentlyPlaying && latest.lockDeviceScreenOnPause) {
                        lockScreenNow(ctx)
                    }
                    _state.update { it.copy(pendingScreenLockRemainingSec = 0) }
                }
            }
        }

        if (ctx != null) {
            persistState(ctx)
            scheduleAlarms(ctx)
            updateForegroundService(ctx)
        }
    }

    fun onActiveDurationAlarmExpired(context: Context) {
        val ctx = context.applicationContext
        stopSleepGuard(ctx)
    }

    /**
     * Safely handles device reboot:
     * - If Active Duration already expired while phone was off -> cleanly disable Sleep Guard.
     * - If Active Duration still remains -> restore remaining active time & reset interval safely
     *   without auto-playing any video.
     */
    fun onBootCompleted(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        restorePersistedState(ctx)
        val cur = _state.value
        if (cur.isEnabled && cur.activeRemainingMs > 0L) {
            if (!cur.isTimerPaused) {
                scheduleAlarms(ctx)
                startForegroundServiceSafely(ctx)
            }
        }
    }

    /**
     * Pure deterministic tick advancement (1-second resolution) — also unit-testable!
     */
    internal fun advanceTick(deltaMs: Long, isPlayingNow: Boolean): TickOutcome {
        val cur = _state.value
        if (!cur.isEnabled || cur.isTimerPaused) {
            return TickOutcome.IDLE
        }

        val nextActive = (cur.activeRemainingMs - deltaMs).coerceAtLeast(0L)
        if (nextActive <= 0L) {
            _state.update {
                it.copy(
                    isEnabled = false,
                    isTimerPaused = false,
                    isSleepGuardLocked = false,
                    activeRemainingMs = it.activeDurationTotalMs,
                    intervalRemainingMs = it.intervalDurationTotalMs
                )
            }
            return TickOutcome.ACTIVE_EXPIRED
        }

        val shouldTickInterval = isPlayingNow && !cur.isSleepGuardLocked
        val nextInterval = if (shouldTickInterval) {
            (cur.intervalRemainingMs - deltaMs).coerceAtLeast(0L)
        } else {
            cur.intervalRemainingMs
        }

        if (shouldTickInterval && nextInterval <= 0L) {
            _state.update {
                it.copy(
                    activeRemainingMs = nextActive,
                    intervalRemainingMs = 0L,
                    isVideoCurrentlyPlaying = false
                )
            }
            return TickOutcome.INTERVAL_TRIGGERED
        }

        _state.update {
            it.copy(
                activeRemainingMs = nextActive,
                intervalRemainingMs = nextInterval,
                isVideoCurrentlyPlaying = isPlayingNow
            )
        }
        return TickOutcome.TICKED
    }

    internal enum class TickOutcome { IDLE, TICKED, INTERVAL_TRIGGERED, ACTIVE_EXPIRED }

    internal fun resetForTest(state: SleepGuardState) {
        tickJob?.cancel()
        tickJob = null
        _state.value = state
    }

    private fun ensureTickerRunning() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            var persistCounter = 0
            while (isActive && _state.value.isEnabled) {
                delay(1_000L)
                val playing = PlayerManager.state.value.isPlaying ||
                    com.example.music.MusicPlayerManager.state.value.isPlaying
                when (advanceTick(1_000L, playing)) {
                    TickOutcome.ACTIVE_EXPIRED -> {
                        appContext?.let { stopSleepGuard(it) }
                        break
                    }
                    TickOutcome.INTERVAL_TRIGGERED -> {
                        triggerAutoPauseNow(appContext)
                    }
                    TickOutcome.TICKED -> {
                        persistCounter++
                        if (persistCounter % 5 == 0) {
                            appContext?.let { ctx ->
                                persistState(ctx)
                                updateForegroundService(ctx)
                            }
                        }
                    }
                    TickOutcome.IDLE -> Unit
                }
            }
        }
    }

    private fun restorePersistedState(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hours = prefs.getInt(KEY_ACTIVE_HOURS, 10).coerceIn(1, 72)
        val intervalMin = prefs.getInt(KEY_INTERVAL_MIN, 30).coerceIn(1, 360)
        val autoLock = prefs.getBoolean(KEY_AUTO_LOCK_PLAYER, true)
        val dimScreen = prefs.getBoolean(KEY_DIM_SCREEN, true)
        val lockDevice = prefs.getBoolean(KEY_LOCK_DEVICE, false)
        val lockDelaySec = prefs.getInt(KEY_SCREEN_LOCK_DELAY_SEC, 0).coerceIn(0, 3600)
        val wasEnabled = prefs.getBoolean(KEY_ENABLED, false)
        val wasPaused = prefs.getBoolean(KEY_TIMER_PAUSED, false)

        val defaultActiveMs = hours * 60L * 60L * 1000L
        val defaultIntervalMs = intervalMin * 60L * 1000L

        if (!wasEnabled) {
            _state.update {
                it.copy(
                    isEnabled = false,
                    isTimerPaused = false,
                    isSleepGuardLocked = false,
                    activeDurationHours = hours,
                    intervalMinutes = intervalMin,
                    activeRemainingMs = defaultActiveMs,
                    intervalRemainingMs = defaultIntervalMs,
                    autoLockPlayerOnPause = autoLock,
                    dimScreenOnPause = dimScreen,
                    lockDeviceScreenOnPause = lockDevice,
                    screenLockDelaySeconds = lockDelaySec,
                    pendingScreenLockRemainingSec = 0
                )
            }
            return
        }

        val nowEpoch = System.currentTimeMillis()
        val remainingActive = if (wasPaused) {
            prefs.getLong(KEY_PAUSED_ACTIVE_REMAINING, defaultActiveMs).coerceIn(0L, defaultActiveMs)
        } else {
            val endsEpoch = prefs.getLong(KEY_ACTIVE_ENDS_EPOCH, 0L)
            (endsEpoch - nowEpoch).coerceAtLeast(0L)
        }

        if (remainingActive <= 0L) {
            // Active duration expired while app was closed or device rebooted -> turn off cleanly
            prefs.edit().putBoolean(KEY_ENABLED, false).apply()
            _state.update {
                it.copy(
                    isEnabled = false,
                    isTimerPaused = false,
                    isSleepGuardLocked = false,
                    activeDurationHours = hours,
                    intervalMinutes = intervalMin,
                    activeRemainingMs = defaultActiveMs,
                    intervalRemainingMs = defaultIntervalMs,
                    autoLockPlayerOnPause = autoLock,
                    dimScreenOnPause = dimScreen,
                    lockDeviceScreenOnPause = lockDevice,
                    screenLockDelaySeconds = lockDelaySec,
                    pendingScreenLockRemainingSec = 0
                )
            }
            return
        }

        val savedInterval = prefs.getLong(KEY_INTERVAL_REMAINING, defaultIntervalMs)
            .coerceIn(1_000L, defaultIntervalMs)

        _state.update {
            it.copy(
                isEnabled = true,
                isTimerPaused = wasPaused,
                isSleepGuardLocked = false,
                activeDurationHours = hours,
                intervalMinutes = intervalMin,
                activeRemainingMs = remainingActive,
                intervalRemainingMs = savedInterval,
                autoLockPlayerOnPause = autoLock,
                dimScreenOnPause = dimScreen,
                lockDeviceScreenOnPause = lockDevice,
                screenLockDelaySeconds = lockDelaySec,
                pendingScreenLockRemainingSec = 0
            )
        }
        ensureTickerRunning()
    }

    private fun persistState(context: Context) {
        val s = _state.value
        val nowEpoch = System.currentTimeMillis()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, s.isEnabled)
            .putBoolean(KEY_TIMER_PAUSED, s.isTimerPaused)
            .putInt(KEY_ACTIVE_HOURS, s.activeDurationHours)
            .putInt(KEY_INTERVAL_MIN, s.intervalMinutes)
            .putLong(KEY_ACTIVE_ENDS_EPOCH, nowEpoch + s.activeRemainingMs)
            .putLong(KEY_PAUSED_ACTIVE_REMAINING, s.activeRemainingMs)
            .putLong(KEY_INTERVAL_REMAINING, s.intervalRemainingMs)
            .putBoolean(KEY_AUTO_LOCK_PLAYER, s.autoLockPlayerOnPause)
            .putBoolean(KEY_DIM_SCREEN, s.dimScreenOnPause)
            .putBoolean(KEY_LOCK_DEVICE, s.lockDeviceScreenOnPause)
            .putInt(KEY_SCREEN_LOCK_DELAY_SEC, s.screenLockDelaySeconds)
            .apply()
    }

    private fun scheduleAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val s = _state.value
        cancelAlarms(context)
        if (!s.isEnabled || s.isTimerPaused) return

        val now = System.currentTimeMillis()

        // Active Duration expiration alarm
        if (s.activeRemainingMs > 0L) {
            val activeEndIntent = Intent(context, SleepGuardAlarmReceiver::class.java).apply {
                action = SleepGuardAlarmReceiver.ACTION_ACTIVE_EXPIRED
            }
            val pi = PendingIntent.getBroadcast(
                context,
                ALARM_REQ_ACTIVE_END,
                activeEndIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + s.activeRemainingMs, pi)
            }
        }

        // Interval Auto-Pause alarm (only while video is actively playing!)
        if (s.isVideoCurrentlyPlaying && !s.isSleepGuardLocked && s.intervalRemainingMs > 0L) {
            val intervalIntent = Intent(context, SleepGuardAlarmReceiver::class.java).apply {
                action = SleepGuardAlarmReceiver.ACTION_INTERVAL_PAUSE
            }
            val pi = PendingIntent.getBroadcast(
                context,
                ALARM_REQ_INTERVAL,
                intervalIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + s.intervalRemainingMs, pi)
            }
        }
    }

    private fun cancelAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        listOf(
            ALARM_REQ_INTERVAL to SleepGuardAlarmReceiver.ACTION_INTERVAL_PAUSE,
            ALARM_REQ_ACTIVE_END to SleepGuardAlarmReceiver.ACTION_ACTIVE_EXPIRED
        ).forEach { (reqCode, action) ->
            val intent = Intent(context, SleepGuardAlarmReceiver::class.java).apply { this.action = action }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    private fun startForegroundServiceSafely(context: Context) {
        val intent = Intent(context, SleepGuardService::class.java).apply {
            action = SleepGuardService.ACTION_START_OR_UPDATE
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private fun updateForegroundService(context: Context) {
        if (!_state.value.isEnabled) return
        val intent = Intent(context, SleepGuardService::class.java).apply {
            action = SleepGuardService.ACTION_START_OR_UPDATE
        }
        runCatching { context.startService(intent) }
    }

    private fun stopForegroundService(context: Context) {
        runCatching {
            context.stopService(Intent(context, SleepGuardService::class.java))
        }
    }

    fun buildDeviceAdminRequestIntent(context: Context): Intent {
        val adminComponent = ComponentName(context, SleepGuardDeviceAdminReceiver::class.java)
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Allows MS Player Sleep Guard to turn off and lock your phone screen automatically when Auto Pause triggers."
            )
        }
    }

    fun buildSecuritySettingsFallbackIntent(): Intent {
        return Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildBatteryOptimizationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
