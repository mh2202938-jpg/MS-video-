package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneLocked
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.i18n.LocalAppStrings
import com.example.sleepguard.SleepGuardPresets
import com.example.sleepguard.SleepGuardState
import com.example.sleepguard.SleepGuardTimeFormatter
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.ui.theme.WarmAmber

/**
 * Premium Dark-Purple Control Sheet for "Smart Auto Pause & Sleep Guard".
 * Lets users customize Active Duration (1h–24h + Custom Hours), Auto Pause Interval
 * (5m–60m + Custom Minutes), live timers (Pause / Resume / Turn Off), Player Lock,
 * Screen Dim/Off, Device Admin Lock, and Battery Optimization Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepGuardSheet(
    state: SleepGuardState,
    onDismiss: () -> Unit,
    onSelectActiveHours: (Int) -> Unit,
    onSelectIntervalMinutes: (Int) -> Unit,
    onToggleAutoLockPlayer: (Boolean) -> Unit,
    onToggleDimScreen: (Boolean) -> Unit,
    onToggleDeviceScreenLock: (Boolean) -> Unit,
    onSelectScreenLockDelaySeconds: (Int) -> Unit = {},
    onRequestDeviceAdmin: () -> Unit,
    onTestLockScreen: () -> Unit = {},
    onOpenBatteryOptimization: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPauseTimer: () -> Unit,
    onResumeTimer: () -> Unit
) {
    val strings = LocalAppStrings.current
    var isFullScreen by remember { mutableStateOf(false) }
    var showCustomHoursDialog by remember { mutableStateOf(false) }
    var showCustomMinutesDialog by remember { mutableStateOf(false) }
    var showCustomLockDelayDialog by remember { mutableStateOf(false) }
    var showDeviceLockExplainDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(onClick = onDismiss),
            contentAlignment = if (isFullScreen) Alignment.Center else Alignment.BottomCenter
        ) {
            Surface(
                shape = if (isFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = Color(0xFF0D0B1A),
                contentColor = Color.White,
                modifier = if (isFullScreen) {
                    Modifier
                        .fillMaxSize()
                        .clickable(enabled = false) {}
                } else {
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp)
                        .border(1.dp, NeonViolet.copy(alpha = 0.45f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .clickable(enabled = false) {}
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isFullScreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier.navigationBarsPadding())
                ) {
                    // Compact Header Bar — Tap to toggle Fullscreen, plus dedicated Expand & Close (X) buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isFullScreen = !isFullScreen }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Brush.linearGradient(listOf(NeonViolet, ElectricPurple))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bedtime,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.sleepGuardTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = if (isFullScreen) "Full Screen • Tap X to close" else "Compact • Tap to expand full screen",
                                fontSize = 11.sp,
                                color = CyberCyan.copy(alpha = 0.85f)
                            )
                        }
                        IconButton(
                            onClick = { isFullScreen = !isFullScreen },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("sleep_guard_fullscreen_toggle")
                        ) {
                            Icon(
                                imageVector = if (isFullScreen) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                                contentDescription = if (isFullScreen) "Compact view" else "Full screen",
                                tint = CyberCyan,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("sleep_guard_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

            // Live Status & Countdown Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF16122B),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.2.dp,
                        color = if (state.isEnabled) NeonViolet else Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .testTag("sleep_guard_status_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = strings.remainingActiveLabel,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                            Text(
                                text = SleepGuardTimeFormatter.formatHms(state.activeRemainingMs),
                                fontFamily = MonoFontFamily,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (state.isEnabled) CyberCyan else Color.White.copy(alpha = 0.55f)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = strings.nextAutoPauseLabel,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                            Text(
                                text = SleepGuardTimeFormatter.formatHms(state.intervalRemainingMs),
                                fontFamily = MonoFontFamily,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (state.isEnabled && state.isVideoCurrentlyPlaying) ElectricPurple else Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }

                    if (state.isEnabled) {
                        LinearProgressIndicator(
                            progress = { state.intervalProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = ElectricPurple,
                            trackColor = Color.White.copy(alpha = 0.12f)
                        )

                        val statusDetail = when {
                            state.isSleepGuardLocked -> "Paused & Player Locked — unlock and press Play to start next ${state.intervalMinutes}m cycle"
                            state.isTimerPaused -> "Timer paused by user"
                            state.isVideoCurrentlyPlaying -> "Active & counting down while video plays"
                            else -> "Armed — countdown starts automatically when you press Play"
                        }
                        Text(
                            text = statusDetail,
                            fontSize = 11.5.sp,
                            color = if (state.isSleepGuardLocked) SyncEmerald else CyberCyan
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { if (state.isTimerPaused) onResumeTimer() else onPauseTimer() },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sleep_guard_pause_resume_btn")
                            ) {
                                Icon(
                                    imageVector = if (state.isTimerPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null,
                                    tint = CyberCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (state.isTimerPaused) strings.resumeTimer else strings.pauseTimer,
                                    color = Color.White
                                )
                            }
                            Button(
                                onClick = onStop,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sleep_guard_stop_btn")
                            ) {
                                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.turnOffSleepGuard, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        Button(
                            onClick = onStart,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sleep_guard_start_btn")
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${strings.startSleepGuard} (${state.activeDurationHours}h • ${state.intervalMinutes}m)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 1. Active Duration Presets + Custom Hours
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${strings.activeDurationLabel}: ${state.activeDurationHours}h",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepGuardPresets.ACTIVE_HOURS_PRESETS.forEach { hrs ->
                        FilterChip(
                            selected = state.activeDurationHours == hrs,
                            onClick = { onSelectActiveHours(hrs) },
                            label = { Text("${hrs}h", fontFamily = MonoFontFamily) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonViolet,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("sg_active_${hrs}h")
                        )
                    }
                    val isCustomHour = state.activeDurationHours !in SleepGuardPresets.ACTIVE_HOURS_PRESETS
                    FilterChip(
                        selected = isCustomHour,
                        onClick = { showCustomHoursDialog = true },
                        label = {
                            Text(
                                if (isCustomHour) "${state.activeDurationHours}h (Custom)" else strings.customHours
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricPurple,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("sg_active_custom")
                    )
                }
            }

            // 2. Auto Pause Interval Presets + Custom Minutes
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Timer, contentDescription = null, tint = ElectricPurple, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${strings.autoPauseIntervalLabel}: ${state.intervalMinutes}m",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SleepGuardPresets.INTERVAL_MINUTES_PRESETS.forEach { mins ->
                        FilterChip(
                            selected = state.intervalMinutes == mins,
                            onClick = { onSelectIntervalMinutes(mins) },
                            label = { Text("${mins}m", fontFamily = MonoFontFamily) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricPurple,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("sg_interval_${mins}m")
                        )
                    }
                    val isCustomMin = state.intervalMinutes !in SleepGuardPresets.INTERVAL_MINUTES_PRESETS
                    FilterChip(
                        selected = isCustomMin,
                        onClick = { showCustomMinutesDialog = true },
                        label = {
                            Text(
                                if (isCustomMin) "${state.intervalMinutes}m (Custom)" else strings.customMinutes
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("sg_interval_custom")
                    )
                }
            }

            if (!isFullScreen) {
                OutlinedButton(
                    onClick = { isFullScreen = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sleep_guard_expand_advanced_btn")
                ) {
                    Icon(Icons.Filled.OpenInFull, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("More Options & Full Screen (Screen Lock, Dim, Battery)", fontSize = 12.sp, color = CyberCyan)
                }
            } else {
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

            // 3. Sleep Guard Protections
            SleepGuardToggleRow(
                icon = Icons.Filled.Lock,
                title = strings.sleepGuardAutoLockLabel,
                subtitle = "Prevents accidental touches from resuming playback until you hold to unlock.",
                checked = state.autoLockPlayerOnPause,
                onCheckedChange = onToggleAutoLockPlayer,
                testTag = "sg_toggle_auto_lock"
            )

            SleepGuardToggleRow(
                icon = Icons.Outlined.BrightnessLow,
                title = strings.sleepGuardDimScreenLabel,
                subtitle = "Dims player brightness and releases keep-screen-on so your display sleeps.",
                checked = state.dimScreenOnPause,
                onCheckedChange = onToggleDimScreen,
                testTag = "sg_toggle_dim_screen"
            )

            // Real Optional Device Admin Phone Screen Lock (Clean full-width layout — never squished!)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF151229),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (state.isDeviceAdminGranted && state.lockDeviceScreenOnPause) {
                            SyncEmerald.copy(alpha = 0.7f)
                        } else {
                            Color.White.copy(alpha = 0.16f)
                        },
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (state.isDeviceAdminGranted && state.lockDeviceScreenOnPause) {
                                        SyncEmerald.copy(alpha = 0.2f)
                                    } else {
                                        CyberCyan.copy(alpha = 0.16f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhoneLocked,
                                contentDescription = null,
                                tint = if (state.isDeviceAdminGranted && state.lockDeviceScreenOnPause) SyncEmerald else CyberCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.sleepGuardDeviceLockLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (state.isDeviceAdminGranted) {
                                    if (state.lockDeviceScreenOnPause) "Active — locks phone screen on Auto Pause"
                                    else "Permission active (toggle ON to lock screen)"
                                } else {
                                    "Permission required to lock phone screen"
                                },
                                fontSize = 11.5.sp,
                                color = if (state.isDeviceAdminGranted && state.lockDeviceScreenOnPause) SyncEmerald else CyberCyan
                            )
                        }
                        if (state.isDeviceAdminGranted) {
                            Switch(
                                checked = state.lockDeviceScreenOnPause,
                                onCheckedChange = onToggleDeviceScreenLock,
                                colors = SwitchDefaults.colors(checkedTrackColor = NeonViolet, checkedThumbColor = Color.White),
                                modifier = Modifier.testTag("sg_toggle_device_lock")
                            )
                        }
                    }

                    Text(
                        text = if (state.isDeviceAdminGranted) {
                            val delayDesc = SleepGuardTimeFormatter.formatLockDelay(state.screenLockDelaySeconds)
                            if (state.screenLockDelaySeconds <= 0) {
                                "When Auto Pause triggers, MS Player pauses playback and immediately locks your phone screen."
                            } else {
                                "When Auto Pause triggers, MS Player pauses playback and locks your phone screen after $delayDesc."
                            }
                        } else {
                            "Enable Android Screen Lock (Device Admin) permission so MS Player can turn off and lock your phone screen automatically when you fall asleep. Without it, in-app Sleep Guard Lock & Screen Dim are used safely."
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Color.White.copy(alpha = 0.76f)
                    )

                    // Configurable Delay After Video Pauses Before Locking Screen (Seconds or Minutes)
                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Lock Screen After Video Pauses",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = SleepGuardTimeFormatter.formatLockDelay(state.screenLockDelaySeconds),
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CyberCyan
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            SleepGuardPresets.SCREEN_LOCK_DELAY_SECONDS_PRESETS.forEach { sec ->
                                FilterChip(
                                    selected = state.screenLockDelaySeconds == sec,
                                    onClick = { onSelectScreenLockDelaySeconds(sec) },
                                    label = {
                                        Text(
                                            text = SleepGuardTimeFormatter.formatLockDelay(sec),
                                            fontFamily = MonoFontFamily,
                                            fontSize = 12.sp
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonViolet,
                                        selectedLabelColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("sg_lock_delay_${sec}s")
                                )
                            }
                            val isCustomDelay = state.screenLockDelaySeconds !in SleepGuardPresets.SCREEN_LOCK_DELAY_SECONDS_PRESETS
                            FilterChip(
                                selected = isCustomDelay,
                                onClick = { showCustomLockDelayDialog = true },
                                label = {
                                    Text(
                                        text = if (isCustomDelay) {
                                            "${SleepGuardTimeFormatter.formatLockDelay(state.screenLockDelaySeconds)} (Custom)"
                                        } else {
                                            "Custom"
                                        },
                                        fontSize = 12.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricPurple,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("sg_lock_delay_custom")
                            )
                        }
                    }

                    if (!state.isDeviceAdminGranted) {
                        Button(
                            onClick = { showDeviceLockExplainDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonViolet,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("sg_grant_device_admin")
                        ) {
                            Icon(Icons.Filled.PhoneLocked, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Enable Screen Lock Permission", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onTestLockScreen,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("sg_test_lock_screen_btn")
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Test Lock Screen Now", color = CyberCyan, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                    }
                }
            }

            // Battery Optimization Check
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF151229),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.8.dp,
                        if (state.isIgnoringBatteryOptimizations) SyncEmerald.copy(alpha = 0.5f) else WarmAmber.copy(alpha = 0.5f),
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (state.isIgnoringBatteryOptimizations) Icons.Filled.CheckCircle else Icons.Filled.BatteryAlert,
                        contentDescription = null,
                        tint = if (state.isIgnoringBatteryOptimizations) SyncEmerald else WarmAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.sleepGuardBatteryOptLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = if (state.isIgnoringBatteryOptimizations) {
                                "Unrestricted — background timers run reliably."
                            } else {
                                "Recommended: allow unrestricted background activity so timers never pause in Doze mode."
                            },
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenBatteryOptimization,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("sg_battery_opt_btn")
                    ) {
                        Text("Settings", fontSize = 11.sp, color = Color.White)
                    }
                }
            }
            } // end if (isFullScreen)
                    }
                }
            }
        }
    }

    if (showCustomHoursDialog) {
        CustomNumberDialog(
            title = strings.customHours,
            hint = "Enter hours (1 – 72)",
            initialValue = state.activeDurationHours.toString(),
            minVal = 1,
            maxVal = 72,
            onDismiss = { showCustomHoursDialog = false },
            onConfirm = {
                onSelectActiveHours(it)
                showCustomHoursDialog = false
            }
        )
    }

    if (showCustomMinutesDialog) {
        CustomNumberDialog(
            title = strings.customMinutes,
            hint = "Enter minutes (1 – 360)",
            initialValue = state.intervalMinutes.toString(),
            minVal = 1,
            maxVal = 360,
            onDismiss = { showCustomMinutesDialog = false },
            onConfirm = {
                onSelectIntervalMinutes(it)
                showCustomMinutesDialog = false
            }
        )
    }

    if (showCustomLockDelayDialog) {
        CustomLockDelayDialog(
            initialSeconds = state.screenLockDelaySeconds,
            onDismiss = { showCustomLockDelayDialog = false },
            onConfirmSeconds = { totalSec ->
                onSelectScreenLockDelaySeconds(totalSec)
                showCustomLockDelayDialog = false
            }
        )
    }

    if (showDeviceLockExplainDialog) {
        AlertDialog(
            onDismissRequest = { showDeviceLockExplainDialog = false },
            containerColor = Color(0xFF151229),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.PhoneLocked, contentDescription = null, tint = CyberCyan)
                    Text("Phone Screen Lock Permission", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Android requires the Screen Lock (Device Admin) permission to turn off and lock your phone screen automatically when the Sleep Timer finishes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Text(
                        text = "• Used strictly to lock the screen at timer end (force-lock only).\n• No wipe, password, or other admin permissions are requested.\n• You can disable or revoke this anytime, and Sleep Timer still works normally with in-app Player Lock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyberCyan
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeviceLockExplainDialog = false
                        onRequestDeviceAdmin()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                ) {
                    Text("Open Activation Screen", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeviceLockExplainDialog = false }) {
                    Text("Not Now", color = Color.White.copy(alpha = 0.8f))
                }
            }
        )
    }
}

@Composable
private fun SleepGuardToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(text = subtitle, fontSize = 11.sp, color = Color.White.copy(alpha = 0.66f))
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = NeonViolet, checkedThumbColor = Color.White),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun CustomNumberDialog(
    title: String,
    hint: String,
    initialValue: String,
    minVal: Int,
    maxVal: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var input by remember { mutableStateOf(initialValue) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in minVal..maxVal

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151229),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, fontSize = 12.sp, color = Color.White.copy(alpha = 0.75f))
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) input = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotEmpty() && !valid,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (parsed != null && valid) onConfirm(parsed) },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White.copy(alpha = 0.8f)) }
        }
    )
}

@Composable
private fun CustomLockDelayDialog(
    initialSeconds: Int,
    onDismiss: () -> Unit,
    onConfirmSeconds: (Int) -> Unit
) {
    val defaultUseMinutes = initialSeconds >= 60 && initialSeconds % 60 == 0
    var useMinutes by remember { mutableStateOf(defaultUseMinutes) }
    var input by remember {
        mutableStateOf(
            if (defaultUseMinutes) (initialSeconds / 60).toString()
            else initialSeconds.coerceAtLeast(10).toString()
        )
    }
    val parsed = input.trim().toIntOrNull()
    val maxUnitVal = if (useMinutes) 60 else 3600
    val valid = parsed != null && parsed in 0..maxUnitVal

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF151229),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Custom Screen Lock Delay", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "How long after video auto-pauses should the phone screen lock?",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.78f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useMinutes,
                        onClick = { useMinutes = false },
                        label = { Text("Seconds") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = useMinutes,
                        onClick = { useMinutes = true },
                        label = { Text("Minutes") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonViolet,
                            selectedLabelColor = Color.White
                        )
                    )
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) input = it },
                    singleLine = true,
                    label = { Text(if (useMinutes) "Minutes (0 – 60)" else "Seconds (0 – 3600)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = input.isNotEmpty() && !valid,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (parsed != null && valid) {
                        val totalSec = if (useMinutes) parsed * 60 else parsed
                        onConfirmSeconds(totalSec.coerceIn(0, 3600))
                    }
                },
                enabled = valid,
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White.copy(alpha = 0.8f)) }
        }
    )
}
