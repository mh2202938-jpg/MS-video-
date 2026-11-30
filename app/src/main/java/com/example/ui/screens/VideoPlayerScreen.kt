package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.ai.AiSubtitleLanguage
import com.example.ai.AiSubtitleMode
import com.example.ai.AiSubtitleState
import com.example.ai.AiSubtitleStatus
import com.example.data.UserPreferences
import com.example.data.VideoTitleFormatter
import com.example.downloader.DownloadQualityOption
import com.example.downloader.DownloadQualityProbeResult
import com.example.downloader.SocialVideoLinkResolver
import com.example.downloader.VideoDownloadManager
import com.example.i18n.LocalAppStrings
import com.example.player.AspectRatioMode
import com.example.player.BrightnessState
import com.example.player.CinemaEqPreset
import com.example.player.DoubleTapZone
import com.example.player.MediaTrackOption
import com.example.player.PlaybackState
import com.example.player.PlayerGestureEngine
import com.example.player.PlayerManager
import com.example.player.SingleFingerAxisMode
import com.example.player.StreamingQualityCap
import com.example.player.TwoFingerGestureMode
import com.example.player.VideoDecoderMode
import com.example.player.VideoZoomState
import com.example.sleepguard.SleepGuardState
import com.example.ui.components.BreakAdviceBank
import com.example.ui.components.BreakReminderDialog
import com.example.sleepguard.SleepGuardTimeFormatter
import com.example.subtitle.CalibrationResult
import com.example.subtitle.SubtitleSyncEngine
import com.example.subtitle.UniversalSubtitleParser
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.SubtitleSyncOverlay
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.BengaliFontFamily
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

private enum class PlayerSheetType {
    NONE, SUBTITLES, AUDIO, QUALITY, ONLINE_DOWNLOAD, SPEED, MORE_MENU, VIDEO_LIST, EQ_SOUND, INFO
}

private enum class GestureHudKind { BRIGHTNESS, VOLUME, SEEK, ZOOM, SPEED }

private data class GestureHudState(
    val kind: GestureHudKind,
    val title: String,
    val subtitle: String? = null,
    val progress: Float? = null
)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoPlayerScreen(
    playbackState: PlaybackState,
    sleepGuardState: SleepGuardState,
    prefs: UserPreferences,
    isInPipMode: Boolean,
    onBack: () -> Unit,
    onOpenSleepGuard: () -> Unit,
    onUnlockSleepGuard: () -> Unit,
    onPersistProgress: () -> Unit,
    onRetryPlayback: () -> Unit,
    onPickSubtitleFile: () -> Unit,
    onDownloadOnlineVideo: ((url: String, title: String) -> Unit)? = null,
    onEnterPip: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextVideo: () -> Unit,
    onPreviousVideo: () -> Unit,
    onToggleAudioOnlyMode: (Boolean) -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onCycleAspectRatio: () -> Unit,
    onSelectAudioTrack: (MediaTrackOption) -> Unit,
    onSelectEmbeddedSubtitle: (MediaTrackOption) -> Unit,
    onSelectExternalSubtitle: () -> Unit,
    onDisableSubtitles: () -> Unit,
    onTapSyncSubtitle: (Long, String) -> CalibrationResult,
    onSetSubtitleOffset: (Long, Boolean) -> Unit,
    onRevertSubtitleOffset: (Long) -> Unit,
    onAdjustSubtitleOffset: (Long, Boolean) -> Unit,
    onUndoSubtitleOffset: () -> Unit,
    onSaveSubtitleSync: () -> Unit,
    onResetSubtitleOffset: (Boolean) -> Unit,
    aiSubtitleState: AiSubtitleState = AiSubtitleState(),
    onToggleAiSubtitles: (Boolean) -> Unit = {},
    onSelectAiSubtitleLanguage: (AiSubtitleLanguage) -> Unit = {},
    onSelectAiSubtitleMode: (AiSubtitleMode) -> Unit = {},
    onToggleSoftwareDecoder: () -> Unit = {},
    onVolumeBoostChange: (Int) -> Unit = {},
    onToggleMute: (Boolean) -> Unit = {},
    onDismissPlayerTutorial: () -> Unit = {},
    isCastingToTv: Boolean = false,
    onOpenCastToTv: () -> Unit = {},
    isExternalOverlayOpen: Boolean = false,
    onOpenShareApp: () -> Unit = {},
    onSelectCinemaEqPreset: (CinemaEqPreset) -> Unit = {},
    onSelectVideoQuality: (MediaTrackOption?) -> Unit = {},
    onProbeDownloadQualities: (suspend (url: String, referer: String?) -> DownloadQualityProbeResult)? = null,
    onDownloadOnlineOption: ((url: String, title: String?, referer: String?, qualityLabel: String?, targetTranscodeHeight: Int?, isAudioOnly: Boolean) -> Unit)? = null,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onShareVideo: () -> Unit = {},
    onPlayQueueItem: (Int) -> Unit = {},
    onSetRepeatMode: (Int) -> Unit = {},
    onToggleShuffleMode: () -> Unit = {},
    onQuickSetSleepTimer: (Int) -> Unit = {},
    onStreamingQualityCapChange: (StreamingQualityCap) -> Unit = {},
    onPipSourceRectChanged: (android.graphics.Rect) -> Unit = {}
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val activity = context as? Activity
    val strings = LocalAppStrings.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val exoPlayer = remember(playbackState.playerGeneration) { PlayerManager.getOrCreatePlayer(context) }
    val scope = rememberCoroutineScope()

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isRotationLocked by rememberSaveable { mutableStateOf(false) }
    var lockedLandscape by rememberSaveable { mutableStateOf(false) }
    var wasLandscapeBeforeBackground by rememberSaveable { mutableStateOf(false) }
    var lastRotateTapMs by remember { mutableLongStateOf(0L) }
    var pendingRotateFlipJob by remember { mutableStateOf<Job?>(null) }
    var rotationLockBanner by remember { mutableStateOf<String?>(null) }
    var activeSheet by remember { mutableStateOf(PlayerSheetType.NONE) }
    var returnToMoreMenuFromSheet by remember { mutableStateOf(false) }
    var reopenMoreMenuAfterOverlay by remember { mutableStateOf(false) }
    var reopenMoreMenuAfterTutorial by remember { mutableStateOf(false) }
    var hadExternalOverlayOpen by remember { mutableStateOf(false) }
    var sheetFullScreen by remember { mutableStateOf(false) }
    var showSubtitleSyncOverlay by remember { mutableStateOf(false) }
    var syncInitialOffsetMs by remember { mutableLongStateOf(0L) }
    val isCurrentlyLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Zero-flicker tutorial gating: ONLY show once DataStore preferences are actually loaded AND unseen.
    var showTutorialOverlay by remember { mutableStateOf(false) }
    LaunchedEffect(prefs.hasLoadedPrefs, prefs.hasSeenPlayerTutorial) {
        if (prefs.hasLoadedPrefs && !prefs.hasSeenPlayerTutorial) {
            showTutorialOverlay = true
        } else if (prefs.hasSeenPlayerTutorial) {
            showTutorialOverlay = false
        }
    }

    // 3-Pause Break Reminder state (shows line-art stick figure drinking water + 1,080+ advice)
    var sessionPauseCount by rememberSaveable(playbackState.currentUri) { mutableIntStateOf(0) }
    var showBreakReminderDialog by remember { mutableStateOf(false) }
    var breakReminderAdviceIndex by remember { mutableIntStateOf(0) }

    var showVoiceTranslateComingSoon by remember { mutableStateOf(false) }
    var ambientGlowEnabled by remember { mutableStateOf(false) }
    var downloadSheetTitle by remember(playbackState.currentUri) { mutableStateOf(playbackState.title) }
    var isProbingDownloadQualities by remember { mutableStateOf(false) }
    var downloadProbeResult by remember { mutableStateOf<DownloadQualityProbeResult?>(null) }
    var selectedDownloadQuality by remember { mutableStateOf<DownloadQualityOption?>(null) }

    LaunchedEffect(activeSheet, playbackState.currentUri, playbackState.customReferer) {
        val url = playbackState.currentUri
        if (activeSheet == PlayerSheetType.ONLINE_DOWNLOAD && url != null && playbackState.isOnline) {
            if (downloadSheetTitle.isBlank()) {
                downloadSheetTitle = playbackState.title
            }
            if (onProbeDownloadQualities != null) {
                isProbingDownloadQualities = true
                downloadProbeResult = null
                selectedDownloadQuality = null
                val res = runCatching {
                    onProbeDownloadQualities(url, playbackState.customReferer)
                }.getOrNull()
                downloadProbeResult = res
                selectedDownloadQuality = res?.options?.firstOrNull()
                if (downloadSheetTitle.isBlank() && !res?.title.isNullOrBlank()) {
                    downloadSheetTitle = res!!.title!!
                }
                isProbingDownloadQualities = false
            } else {
                val orig = DownloadQualityOption(
                    id = "original",
                    label = "Original Quality",
                    resolutionHeight = 0,
                    mediaUrl = url,
                    referer = playbackState.customReferer,
                    badge = "ORIGINAL",
                    isDirectServerVariant = true
                )
                val audio = DownloadQualityOption(
                    id = "opt_audio_m4a",
                    label = "Audio Only (M4A)",
                    resolutionHeight = 0,
                    mediaUrl = url,
                    referer = playbackState.customReferer,
                    mimeType = "audio/mp4",
                    badge = "AUDIO",
                    isDirectServerVariant = false,
                    isAudioOnly = true
                )
                val synth = listOf(
                    orig,
                    orig.copy(id = "opt_720p", label = "720p HD", resolutionHeight = 720, badge = "HD", isDirectServerVariant = false, targetTranscodeHeight = 720),
                    orig.copy(id = "opt_480p", label = "480p SD", resolutionHeight = 480, badge = "SD", isDirectServerVariant = false, targetTranscodeHeight = 480),
                    orig.copy(id = "opt_360p", label = "360p Standard", resolutionHeight = 360, badge = "DATA SAVER", isDirectServerVariant = false, targetTranscodeHeight = 360),
                    audio
                )
                downloadProbeResult = DownloadQualityProbeResult(
                    title = playbackState.title,
                    platform = SocialVideoLinkResolver.detectPlatform(url),
                    referer = playbackState.customReferer,
                    options = synth
                )
                selectedDownloadQuality = synth.firstOrNull()
                isProbingDownloadQualities = false
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestIsCurrentlyLandscape by rememberUpdatedState(isCurrentlyLandscape)
    val latestIsRotationLocked by rememberUpdatedState(isRotationLocked)
    val latestLockedLandscape by rememberUpdatedState(lockedLandscape)

    LaunchedEffect(isExternalOverlayOpen) {
        if (isExternalOverlayOpen) {
            hadExternalOverlayOpen = true
        } else if (hadExternalOverlayOpen) {
            hadExternalOverlayOpen = false
            if (reopenMoreMenuAfterOverlay) {
                reopenMoreMenuAfterOverlay = false
                activeSheet = PlayerSheetType.MORE_MENU
                showControls = true
            }
        }
    }

    LaunchedEffect(rotationLockBanner) {
        if (rotationLockBanner != null) {
            delay(1800L)
            rotationLockBanner = null
        }
    }

    // Preserve landscape/locked orientation cleanly when user leaves app (Home/Recents) and comes back!
    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    wasLandscapeBeforeBackground = latestIsCurrentlyLandscape
                }
                Lifecycle.Event.ON_RESUME -> {
                    val act = activity ?: return@LifecycleEventObserver
                    when {
                        latestIsRotationLocked && latestLockedLandscape -> {
                            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        }
                        latestIsRotationLocked && !latestLockedLandscape -> {
                            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        }
                        wasLandscapeBeforeBackground -> {
                            // Keep landscape when returning from portrait Home/Recents instead of snapping upright!
                            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            scope.launch {
                                delay(900L)
                                if (!latestIsRotationLocked) {
                                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                                }
                            }
                        }
                        else -> {
                            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Enable automatic sensor-based rotation when inside the Video Player (respecting active lock)
    LaunchedEffect(activity) {
        if (!isRotationLocked) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        } else {
            activity?.requestedOrientation = if (lockedLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }
    }

    // True Immersive Full-Screen Cinema Mode: hides battery, clock, status bar & phone navigation/exit buttons.
    // Swiping down from top or edge reveals transient system bars temporarily and auto-hides them again.
    fun hideSystemBarsImmersive() {
        val win = activity?.window ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = win.attributes
            if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                win.attributes = lp
            }
        }
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            win.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
            )
        }
    }

    DisposableEffect(activity, isInPipMode) {
        if (!isInPipMode) {
            hideSystemBarsImmersive()
        }
        onDispose {
            activity?.window?.let { win ->
                WindowCompat.getInsetsController(win, win.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(activeSheet, showSubtitleSyncOverlay, isInPipMode, showControls) {
        if (!isInPipMode && activeSheet == PlayerSheetType.NONE) {
            hideSystemBarsImmersive()
        }
    }

    // Player-only Brightness State (Auto = system adaptive brightness, Manual = 0%..100%)
    val initialWindowBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    var brightnessState by remember { mutableStateOf(BrightnessState(isAuto = true, manualPercent = 50)) }

    // Zoom & Pan State (1.0x..4.0x)
    var videoZoomScale by remember { mutableFloatStateOf(1f) }
    var videoPanX by remember { mutableFloatStateOf(0f) }
    var videoPanY by remember { mutableFloatStateOf(0f) }

    // Instant On-Screen Direct Word-Tap Sync Confirmation Pill
    var quickTapSyncBanner by remember { mutableStateOf<String?>(null) }

    // Transient 1-second auto-hide indicators for Long-Press Speed (2x..4x) & Pinch Zoom (0.4x..4.0x)
    var transientSpeedLabel by remember { mutableStateOf<String?>(null) }
    var transientSpeedTick by remember { mutableIntStateOf(0) }
    var transientZoomLabel by remember { mutableStateOf<String?>(null) }
    var transientZoomTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(transientSpeedTick) {
        if (transientSpeedTick > 0) {
            delay(1000L)
            transientSpeedLabel = null
        }
    }

    LaunchedEffect(transientZoomTick) {
        if (transientZoomTick > 0) {
            delay(1000L)
            transientZoomLabel = null
        }
    }

    // Unified Gesture HUD & Double-Tap Feedback
    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }
    var doubleTapFeedback by remember { mutableStateOf<String?>(null) }
    var doubleTapIsPlayPause by remember { mutableStateOf(false) }
    var doubleTapPlayingAfterToggle by remember { mutableStateOf(false) }

    // Scrubbing state
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Latest lambdas/values for pointerInput without restarting active gestures
    val latestPlaybackState by rememberUpdatedState(playbackState)
    val latestPrefs by rememberUpdatedState(prefs)
    val latestIsLocked by rememberUpdatedState(isLocked)
    val latestBrightnessState by rememberUpdatedState(brightnessState)
    val latestShowControls by rememberUpdatedState(showControls)

    fun handleUserPlayPauseToggle() {
        val wasPlaying = latestPlaybackState.isPlaying
        onTogglePlayPause()
        if (wasPlaying && !isInPipMode && !sleepGuardState.isSleepGuardLocked) {
            sessionPauseCount++
            if (sessionPauseCount > 0 && sessionPauseCount % 3 == 0) {
                breakReminderAdviceIndex = BreakAdviceBank.nextFreshAdviceIndex()
                showBreakReminderDialog = true
            }
        }
    }

    fun applyWindowBrightness(state: BrightnessState) {
        val win = activity?.window ?: return
        val lp = win.attributes
        lp.screenBrightness = state.toWindowBrightness()
        win.attributes = lp
    }

    fun setBrightnessAuto() {
        val next = BrightnessState(isAuto = true, manualPercent = brightnessState.manualPercent)
        brightnessState = next
        applyWindowBrightness(next)
        gestureHud = GestureHudState(
            kind = GestureHudKind.BRIGHTNESS,
            title = "${strings.brightness}: Auto",
            subtitle = "System adaptive",
            progress = null
        )
        scope.launch {
            delay(1100L)
            if (gestureHud?.kind == GestureHudKind.BRIGHTNESS) gestureHud = null
        }
    }

    fun resetZoomToFit() {
        videoZoomScale = 1f
        videoPanX = 0f
        videoPanY = 0f
    }

    fun openSyncOverlay() {
        syncInitialOffsetMs = playbackState.subtitleOffsetMs
        activeSheet = PlayerSheetType.NONE
        showControls = false
        quickTapSyncBanner = null
        showSubtitleSyncOverlay = true
    }

    // Apply initial Auto brightness (system default) on entry
    LaunchedEffect(Unit) {
        applyWindowBrightness(brightnessState)
        var tickCount = 0
        while (true) {
            PlayerManager.syncPositionTick()
            tickCount++
            if (tickCount % 50 == 0) {
                onPersistProgress()
            }
            delay(100L)
        }
    }

    LaunchedEffect(showControls, playbackState.isPlaying, activeSheet, isLocked, showSubtitleSyncOverlay, playbackState.isAudioOnlyMode) {
        if (showControls && playbackState.isPlaying && activeSheet == PlayerSheetType.NONE &&
            !isLocked && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode
        ) {
            delay(4000L)
            showControls = false
        }
    }

    LaunchedEffect(doubleTapFeedback) {
        if (doubleTapFeedback != null) {
            delay(800L)
            doubleTapFeedback = null
            doubleTapIsPlayPause = false
        }
    }

    LaunchedEffect(quickTapSyncBanner) {
        if (quickTapSyncBanner != null) {
            delay(4500L)
            quickTapSyncBanner = null
        }
    }

    // Sleep Guard screen dimming state (preserves & restores player brightness cleanly)
    var didDimForSleepGuard by remember { mutableStateOf(false) }

    LaunchedEffect(sleepGuardState.isSleepGuardLocked, sleepGuardState.dimScreenOnPause) {
        if (sleepGuardState.isSleepGuardLocked) {
            showControls = false
            activeSheet = PlayerSheetType.NONE
            if (sleepGuardState.dimScreenOnPause && activity != null && !didDimForSleepGuard) {
                val lp = activity.window.attributes
                lp.screenBrightness = 0.01f
                activity.window.attributes = lp
                didDimForSleepGuard = true
            }
        } else if (didDimForSleepGuard && activity != null) {
            applyWindowBrightness(brightnessState)
            didDimForSleepGuard = false
        }
    }

    // ALWAYS restore window brightness & stop video when exiting the player (unless Audio-Only mode is active)
    DisposableEffect(Unit) {
        onDispose {
            onPersistProgress()
            activity?.window?.let { win ->
                val lp = win.attributes
                lp.screenBrightness = initialWindowBrightness
                win.attributes = lp
            }
            val currentPlayerState = PlayerManager.state.value
            if (currentPlayerState.isAudioOnlyMode && !currentPlayerState.isVaultVideo) {
                PlayerManager.startBackgroundServiceSafely(context)
            } else {
                PlayerManager.stopVideoPlayback(context)
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler {
        when {
            showTutorialOverlay -> {
                showTutorialOverlay = false
                onDismissPlayerTutorial()
                if (reopenMoreMenuAfterTutorial) {
                    reopenMoreMenuAfterTutorial = false
                    activeSheet = PlayerSheetType.MORE_MENU
                    showControls = true
                }
            }
            sleepGuardState.isSleepGuardLocked -> {
                // Keep Sleep Guard Lock active — requires deliberate Hold-to-Unlock
            }
            activeSheet != PlayerSheetType.NONE -> {
                if (returnToMoreMenuFromSheet && activeSheet != PlayerSheetType.MORE_MENU) {
                    returnToMoreMenuFromSheet = false
                    activeSheet = PlayerSheetType.MORE_MENU
                } else {
                    returnToMoreMenuFromSheet = false
                    activeSheet = PlayerSheetType.NONE
                    sheetFullScreen = false
                }
            }
            showSubtitleSyncOverlay -> {
                onRevertSubtitleOffset(syncInitialOffsetMs)
                showSubtitleSyncOverlay = false
            }
            isLocked -> {
                isLocked = false
            }
            playbackState.isAudioOnlyMode -> {
                onToggleAudioOnlyMode(false)
            }
            else -> {
                onPersistProgress()
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                onBack()
            }
        }
    }

    val activeCues = remember(
        aiSubtitleState.enabled,
        aiSubtitleState.cues,
        playbackState.subtitlesEnabled,
        playbackState.useExternalSubtitle,
        playbackState.externalSubtitleTrack,
        playbackState.extractedEmbeddedSubtitleTrack,
        playbackState.liveEmbeddedCues,
        playbackState.capturedEmbeddedCues,
        playbackState.positionMs,
        playbackState.subtitleOffsetMs
    ) {
        if (aiSubtitleState.enabled && aiSubtitleState.cues.isNotEmpty()) {
            SubtitleSyncEngine.findActiveCues(
                cues = aiSubtitleState.cues,
                playbackPositionMs = playbackState.positionMs,
                offsetMs = playbackState.subtitleOffsetMs
            )
        } else if (!playbackState.subtitlesEnabled) {
            emptyList()
        } else if (playbackState.useExternalSubtitle && playbackState.externalSubtitleTrack != null) {
            SubtitleSyncEngine.findActiveCues(
                cues = playbackState.externalSubtitleTrack.cues,
                playbackPositionMs = playbackState.positionMs,
                offsetMs = playbackState.subtitleOffsetMs
            )
        } else if (playbackState.extractedEmbeddedSubtitleTrack != null) {
            SubtitleSyncEngine.findActiveCues(
                cues = playbackState.extractedEmbeddedSubtitleTrack.cues,
                playbackPositionMs = playbackState.positionMs,
                offsetMs = playbackState.subtitleOffsetMs
            )
        } else if (playbackState.subtitleOffsetMs != 0L && playbackState.capturedEmbeddedCues.isNotEmpty()) {
            SubtitleSyncEngine.findActiveCues(
                cues = playbackState.capturedEmbeddedCues,
                playbackPositionMs = playbackState.positionMs,
                offsetMs = playbackState.subtitleOffsetMs
            )
        } else {
            playbackState.liveEmbeddedCues
        }
    }

    val resizeMode = when (playbackState.aspectRatioMode) {
        AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        AspectRatioMode.RATIO_16_9 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        AspectRatioMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }
    val forcedAspectRatio: Float? = when (playbackState.aspectRatioMode) {
        AspectRatioMode.RATIO_16_9 -> 16f / 9f
        AspectRatioMode.RATIO_4_3 -> 4f / 3f
        else -> null
    }

    // Track single-tap vs double-tap cleanly without breaking 2-finger or drag gestures
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapX by remember { mutableFloatStateOf(0f) }
    var lastTapY by remember { mutableFloatStateOf(0f) }
    var pendingSingleTapJob by remember { mutableStateOf<Job?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewportSize = it }
            .pointerInput(isInPipMode, showSubtitleSyncOverlay, showTutorialOverlay, sleepGuardState.isSleepGuardLocked, playbackState.isAudioOnlyMode) {
                if (isInPipMode || showSubtitleSyncOverlay || showTutorialOverlay || sleepGuardState.isSleepGuardLocked || playbackState.isAudioOnlyMode) {
                    return@pointerInput
                }
                val touchSlop = viewConfiguration.touchSlop
                val doubleTapTimeout = 360L
                val doubleTapSlopPx = with(density) { 90.dp.toPx() }

                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    val downTime = System.currentTimeMillis()
                    val startPos = firstDown.position

                    // Reserve top & bottom system-bar pull zones so pulling down the status/notification
                    // bar or swiping up the navigation bar NEVER triggers brightness, volume, seek, or speed.
                    val topEdgeExclusionPx = maxOf(
                        with(density) { 64.dp.toPx() },
                        size.height * 0.14f
                    ).coerceAtMost(with(density) { 96.dp.toPx() })
                    val bottomEdgeExclusionPx = with(density) { 36.dp.toPx() }
                    if (PlayerGestureEngine.isInSystemEdgeExclusionZone(
                            startY = startPos.y,
                            viewportHeightPx = size.height.toFloat(),
                            topExclusionPx = topEdgeExclusionPx,
                            bottomExclusionPx = bottomEdgeExclusionPx
                        )
                    ) {
                        return@awaitEachGesture
                    }

                    var hadTwoFingers = false
                    var hadDrag = false
                    var singleAxisMode = SingleFingerAxisMode.UNDECIDED
                    var twoFingerMode = TwoFingerGestureMode.UNDECIDED

                    // Long-Press 2.0x + Horizontal Slide Speed Ramp state
                    var isLongPressSpeedActive = false
                    var speedBeforeLongPress = latestPlaybackState.playbackSpeed
                    var longPressAnchorX = startPos.x
                    var longPressLastSpeed = PlayerGestureEngine.LONG_PRESS_DEFAULT_SPEED

                    // Two-finger tracking baselines
                    var initialPinchDistance = 0f
                    var initialTwoFingerMidX = 0f
                    var initialTwoFingerMidY = 0f
                    var prevTwoFingerMidX = 0f
                    var prevTwoFingerMidY = 0f
                    var zoomAtPinchStart = videoZoomScale

                    // Single-finger drag baselines (Volume extends seamlessly from 0%..100% into 100%..200% Sound Boost)
                    var brightnessAccumPercent = latestBrightnessState.manualPercent.toFloat()
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val sysVolRatio = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
                    val boostExtra = ((latestPlaybackState.volumeBoostPercent - 100).coerceIn(0, 100)) / 100f
                    var volumeAccum = (if (sysVolRatio >= 0.99f) 1f + boostExtra else sysVolRatio).coerceIn(0f, 2f)
                    var seekStartPositionMs = latestPlaybackState.positionMs
                    var pendingSeekTargetMs = seekStartPositionMs
                    var totalHorizDragPx = 0f
                    var lastSingleX = startPos.x
                    var lastSingleY = startPos.y

                    val holdCancelSlopPx = with(density) { 18.dp.toPx() }.coerceAtLeast(touchSlop * 1.6f)
                    val longPressJob: Job? = if (!latestIsLocked) {
                        scope.launch {
                            delay(1000L)
                            if (!hadDrag && !hadTwoFingers && !latestIsLocked) {
                                isLongPressSpeedActive = true
                                hadDrag = true
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                                speedBeforeLongPress = latestPlaybackState.playbackSpeed
                                longPressAnchorX = lastSingleX
                                longPressLastSpeed = PlayerGestureEngine.LONG_PRESS_DEFAULT_SPEED
                                onSpeedChange(PlayerGestureEngine.LONG_PRESS_DEFAULT_SPEED)
                                transientSpeedLabel = "${String.format(Locale.US, "%.1fx", PlayerGestureEngine.LONG_PRESS_DEFAULT_SPEED)} >>"
                                transientSpeedTick++
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    } else null

                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val activePointers = event.changes.filter { it.pressed }
                        if (activePointers.isEmpty()) break

                        if (latestIsLocked) {
                            if (activePointers.size >= 2) hadTwoFingers = true
                            continue
                        }

                        if (activePointers.size >= 2) {
                            longPressJob?.cancel()
                            if (isLongPressSpeedActive) {
                                isLongPressSpeedActive = false
                                onSpeedChange(speedBeforeLongPress)
                                transientSpeedLabel = null
                            }
                            val p0 = activePointers[0].position
                            val p1 = activePointers[1].position
                            val curDist = hypot(p0.x - p1.x, p0.y - p1.y).coerceAtLeast(1f)
                            val curMidX = (p0.x + p1.x) / 2f
                            val curMidY = (p0.y + p1.y) / 2f

                            if (!hadTwoFingers) {
                                hadTwoFingers = true
                                hadDrag = true
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                                twoFingerMode = TwoFingerGestureMode.UNDECIDED
                                initialPinchDistance = curDist
                                initialTwoFingerMidX = curMidX
                                initialTwoFingerMidY = curMidY
                                prevTwoFingerMidX = curMidX
                                prevTwoFingerMidY = curMidY
                                zoomAtPinchStart = videoZoomScale
                            } else {
                                if (twoFingerMode == TwoFingerGestureMode.UNDECIDED) {
                                    val decided = PlayerGestureEngine.resolveTwoFingerMode(
                                        initialDistancePx = initialPinchDistance,
                                        currentDistancePx = curDist,
                                        centroidDxPx = curMidX - initialTwoFingerMidX,
                                        centroidDyPx = curMidY - initialTwoFingerMidY,
                                        pinchZoomEnabled = latestPrefs.gesturePinchZoomEnabled,
                                        twoFingerSpeedEnabled = false
                                    )
                                    if (decided != TwoFingerGestureMode.UNDECIDED) {
                                        twoFingerMode = decided
                                        initialPinchDistance = curDist
                                        initialTwoFingerMidX = curMidX
                                        zoomAtPinchStart = videoZoomScale
                                    }
                                }

                                when (twoFingerMode) {
                                    TwoFingerGestureMode.PINCH_ZOOM -> {
                                        activePointers.forEach { it.consume() }
                                        val ratio = curDist / initialPinchDistance.coerceAtLeast(1f)
                                        val targetScale = (zoomAtPinchStart * ratio).coerceIn(
                                            PlayerGestureEngine.MIN_ZOOM,
                                            PlayerGestureEngine.MAX_ZOOM
                                        )
                                        val stepRatio = targetScale / videoZoomScale.coerceAtLeast(0.01f)
                                        val panDx = curMidX - prevTwoFingerMidX
                                        val panDy = curMidY - prevTwoFingerMidY
                                        val nextZoom = PlayerGestureEngine.applyZoomAndPan(
                                            current = VideoZoomState(videoZoomScale, videoPanX, videoPanY),
                                            zoomRatio = stepRatio,
                                            panDeltaX = panDx,
                                            panDeltaY = panDy,
                                            viewportWidthPx = size.width.toFloat(),
                                            viewportHeightPx = size.height.toFloat()
                                        )
                                        videoZoomScale = nextZoom.scale
                                        videoPanX = nextZoom.panX
                                        videoPanY = nextZoom.panY
                                        val zoomPct = (nextZoom.scale * 100f).toInt()
                                        transientZoomLabel = "$zoomPct% (${String.format(Locale.US, "%.2gx", nextZoom.scale)})"
                                        transientZoomTick++
                                    }
                                    TwoFingerGestureMode.TWO_FINGER_SPEED -> {
                                        activePointers.forEach { it.consume() }
                                        val dragDx = curMidX - initialTwoFingerMidX
                                        val newSpeed = PlayerGestureEngine.computeTwoFingerDragSpeed(
                                            baseSpeedBeforeGesture = latestPlaybackState.playbackSpeed,
                                            cumulativeDxPx = dragDx,
                                            viewportWidthPx = size.width.toFloat()
                                        )
                                        if (abs(latestPlaybackState.playbackSpeed - newSpeed) > 0.01f) {
                                            onSpeedChange(newSpeed)
                                        }
                                        gestureHud = GestureHudState(
                                            kind = GestureHudKind.SPEED,
                                            title = String.format(Locale.US, "%.1fx Speed", newSpeed),
                                            subtitle = "Drag 2 fingers left/right (kept on release)",
                                            progress = ((newSpeed - 2.0f) / 2.0f).coerceIn(0f, 1f)
                                        )
                                    }
                                    TwoFingerGestureMode.UNDECIDED -> Unit
                                }
                                prevTwoFingerMidX = curMidX
                                prevTwoFingerMidY = curMidY
                            }
                            continue
                        }

                        // Single finger movement (ignored if 2 fingers were already used in this gesture)
                        if (hadTwoFingers) continue

                        val change = activePointers[0]
                        val curX = change.position.x
                        val curY = change.position.y
                        val totalDx = curX - startPos.x
                        val totalDy = curY - startPos.y
                        val stepDx = curX - lastSingleX
                        val stepDy = curY - lastSingleY
                        lastSingleX = curX
                        lastSingleY = curY

                        // Active Long-Press Speed Ramp: slide right up to 4.0x, slide left down smoothly to 0.5x
                        if (isLongPressSpeedActive) {
                            change.consume()
                            val slideDx = curX - longPressAnchorX
                            val targetSpeed = PlayerGestureEngine.computeLongPressSlideSpeed(
                                cumulativeDxPx = slideDx,
                                viewportWidthPx = size.width.toFloat()
                            )
                            if (abs(targetSpeed - longPressLastSpeed) > 0.01f) {
                                longPressLastSpeed = targetSpeed
                                onSpeedChange(targetSpeed)
                                transientSpeedLabel = "${String.format(Locale.US, "%.1fx", targetSpeed)} >>"
                                transientSpeedTick++
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            continue
                        }

                        if (singleAxisMode == SingleFingerAxisMode.UNDECIDED) {
                            if (hypot(totalDx, totalDy) > holdCancelSlopPx) {
                                longPressJob?.cancel()
                            }
                            val decided = PlayerGestureEngine.resolveSingleFingerAxis(
                                totalDx = totalDx,
                                totalDy = totalDy,
                                startX = startPos.x,
                                viewportWidth = size.width.toFloat(),
                                touchSlopPx = touchSlop.coerceAtLeast(18f),
                                swipeSeekEnabled = latestPrefs.gestureSwipeSeekEnabled,
                                brightnessEnabled = latestPrefs.gestureBrightnessEnabled,
                                volumeEnabled = latestPrefs.gestureVolumeEnabled
                            )
                            if (decided != SingleFingerAxisMode.UNDECIDED) {
                                longPressJob?.cancel()
                                singleAxisMode = decided
                                hadDrag = true
                                pendingSingleTapJob?.cancel()
                                pendingSingleTapJob = null
                                seekStartPositionMs = latestPlaybackState.positionMs
                                pendingSeekTargetMs = seekStartPositionMs
                                totalHorizDragPx = 0f
                                if (decided == SingleFingerAxisMode.VERTICAL_BRIGHTNESS) {
                                    // Start smoothly from current manual percent (or 50% if Auto)
                                    brightnessAccumPercent = if (latestBrightnessState.isAuto) {
                                        50f
                                    } else {
                                        latestBrightnessState.manualPercent.toFloat()
                                    }
                                }
                            }
                        }

                        when (singleAxisMode) {
                            SingleFingerAxisMode.HORIZONTAL_SEEK -> {
                                change.consume()
                                totalHorizDragPx += stepDx
                                val dur = latestPlaybackState.durationMs.coerceAtLeast(1L)
                                val deltaMs = PlayerGestureEngine.computeHorizontalSwipeSeekDeltaMs(
                                    cumulativeDxPx = totalHorizDragPx,
                                    viewportWidthPx = size.width.toFloat(),
                                    videoDurationMs = dur
                                )
                                pendingSeekTargetMs = (seekStartPositionMs + deltaMs).coerceIn(0L, dur)
                                val sign = if (deltaMs >= 0L) "+" else "-"
                                val absSec = abs(deltaMs) / 1000L
                                val targetStr = SubtitleSyncEngine.formatTimestamp(pendingSeekTargetMs)
                                val totalStr = SubtitleSyncEngine.formatTimestamp(dur)
                                gestureHud = GestureHudState(
                                    kind = GestureHudKind.SEEK,
                                    title = "$sign${absSec}s",
                                    subtitle = "$targetStr / $totalStr",
                                    progress = (pendingSeekTargetMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                                )
                            }
                            SingleFingerAxisMode.VERTICAL_BRIGHTNESS -> {
                                change.consume()
                                val deltaPct = (-stepDy / size.height.coerceAtLeast(1).toFloat()) * 135f
                                brightnessAccumPercent = (brightnessAccumPercent + deltaPct).coerceIn(0f, 100f)
                                val intPct = brightnessAccumPercent.toInt().coerceIn(0, 100)
                                val nextState = BrightnessState(isAuto = false, manualPercent = intPct)
                                brightnessState = nextState
                                applyWindowBrightness(nextState)
                                gestureHud = GestureHudState(
                                    kind = GestureHudKind.BRIGHTNESS,
                                    title = "${strings.brightness} $intPct%",
                                    subtitle = "Manual (0%–100%)",
                                    progress = intPct / 100f
                                )
                            }
                            SingleFingerAxisMode.VERTICAL_VOLUME -> {
                                change.consume()
                                val deltaRatio = (-stepDy / size.height.coerceAtLeast(1).toFloat()) * 1.9f
                                volumeAccum = (volumeAccum + deltaRatio).coerceIn(0f, 2f)
                                val totalPct = (volumeAccum * 100f).toInt().coerceIn(0, 200)
                                if (latestPlaybackState.isMuted && totalPct > 0) {
                                    onToggleMute(false)
                                }
                                if (totalPct <= 100) {
                                    val targetVol = ((totalPct / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                    if (latestPlaybackState.volumeBoostPercent != 100) {
                                        onVolumeBoostChange(100)
                                    }
                                    gestureHud = GestureHudState(
                                        kind = GestureHudKind.VOLUME,
                                        title = "${strings.volume} $totalPct%",
                                        subtitle = if (totalPct == 100) "Swipe up for 200% Sound Boost" else null,
                                        progress = totalPct / 100f
                                    )
                                } else {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
                                    onVolumeBoostChange(totalPct)
                                    gestureHud = GestureHudState(
                                        kind = GestureHudKind.VOLUME,
                                        title = "Sound Boost $totalPct%",
                                        subtitle = "Extra Loud (+${totalPct - 100}%)",
                                        progress = (totalPct / 200f).coerceIn(0f, 1f)
                                    )
                                }
                            }
                            SingleFingerAxisMode.UNDECIDED -> Unit
                        }
                    }
                    } finally {
                        longPressJob?.cancel()
                        if (isLongPressSpeedActive) {
                            onSpeedChange(speedBeforeLongPress)
                            transientSpeedLabel = null
                        }
                    }

                    // Gesture released: commit seek if horizontal drag was active, clear HUD
                    if (singleAxisMode == SingleFingerAxisMode.HORIZONTAL_SEEK) {
                        onSeekTo(pendingSeekTargetMs)
                    }
                    if (hadDrag || hadTwoFingers || isLongPressSpeedActive) {
                        gestureHud = null
                        return@awaitEachGesture
                    }

                    // Pure Tap or Double-Tap (zero drag, single finger)
                    val upTime = System.currentTimeMillis()
                    if (upTime - downTime > 380L) return@awaitEachGesture

                    val dtFromLastTap = downTime - lastTapTimeMs
                    val distFromLastTap = hypot(startPos.x - lastTapX, startPos.y - lastTapY)
                    val isDoubleTap = !latestIsLocked &&
                        dtFromLastTap in 1L..doubleTapTimeout &&
                        distFromLastTap <= doubleTapSlopPx

                    if (isDoubleTap) {
                        pendingSingleTapJob?.cancel()
                        pendingSingleTapJob = null
                        lastTapTimeMs = 0L

                        val zone = PlayerGestureEngine.classifyDoubleTapZone(startPos.x, size.width.toFloat())
                        val seekSec = latestPrefs.doubleTapSeekSeconds
                        when (zone) {
                            DoubleTapZone.LEFT_REWIND -> {
                                onSeekRelative(-seekSec * 1000L)
                                doubleTapIsPlayPause = false
                                doubleTapFeedback = "-${seekSec}s"
                            }
                            DoubleTapZone.RIGHT_FORWARD -> {
                                onSeekRelative(seekSec * 1000L)
                                doubleTapIsPlayPause = false
                                doubleTapFeedback = "+${seekSec}s"
                            }
                            DoubleTapZone.CENTER_PLAY_PAUSE -> {
                                if (latestPrefs.gestureDoubleTapPlayPauseEnabled) {
                                    handleUserPlayPauseToggle()
                                } else {
                                    showControls = !latestShowControls
                                }
                            }
                        }
                    } else {
                        lastTapTimeMs = downTime
                        lastTapX = startPos.x
                        lastTapY = startPos.y
                        pendingSingleTapJob?.cancel()
                        pendingSingleTapJob = scope.launch {
                            delay(if (latestIsLocked) 0L else doubleTapTimeout)
                            showControls = !latestShowControls
                        }
                    }
                }
            }
    ) {
        // Video Surface: Native FFmpeg/LibVLC SW Engine (10-bit HEVC / 4K / universal) OR Media3 ExoPlayer (HW / HW+)
        if (!playbackState.isAudioOnlyMode) {
            if (playbackState.useVlcSoftwareEngine) {
                var mountedVlcLayout by remember { mutableStateOf<org.videolan.libvlc.util.VLCVideoLayout?>(null) }
                DisposableEffect(playbackState.playerGeneration) {
                    onDispose {
                        mountedVlcLayout?.let { PlayerManager.detachVlcVideoLayout(it) }
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        org.videolan.libvlc.util.VLCVideoLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            alpha = 1f
                            keepScreenOn = true
                            isClickable = false
                            isLongClickable = false
                            isFocusable = false
                            isFocusableInTouchMode = false
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            mountedVlcLayout = this
                            PlayerManager.attachVlcVideoLayout(this)
                        }
                    },
                    update = { view ->
                        view.alpha = 1f
                        mountedVlcLayout = view
                        PlayerManager.attachVlcVideoLayout(view)
                        view.keepScreenOn = !(sleepGuardState.isSleepGuardLocked && sleepGuardState.dimScreenOnPause)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coords ->
                            if (!isInPipMode) {
                                val b = coords.boundsInWindow()
                                val rect = android.graphics.Rect(
                                    b.left.toInt(),
                                    b.top.toInt(),
                                    b.right.toInt(),
                                    b.bottom.toInt()
                                )
                                if (!rect.isEmpty) onPipSourceRectChanged(rect)
                            }
                        }
                        .then(
                            if (isInPipMode) {
                                Modifier
                            } else {
                                Modifier.graphicsLayer {
                                    scaleX = videoZoomScale
                                    scaleY = videoZoomScale
                                    translationX = videoPanX
                                    translationY = videoPanY
                                }
                            }
                        )
                )
            } else {
                // Fullscreen keeps SurfaceView for direct 4K/HDR hardware overlay; PiP switches to opaque
                // TextureView so background launcher icons/apps can never bleed through a SurfaceView hole.
                key(isInPipMode) {
                    AndroidView(
                        factory = { ctx ->
                            val createdView = if (isInPipMode) {
                                (LayoutInflater.from(ctx).inflate(
                                    com.example.R.layout.ms_pip_texture_player_view,
                                    null,
                                    false
                                ) as PlayerView)
                            } else {
                                PlayerView(ctx)
                            }
                            createdView.apply {
                                player = exoPlayer
                                useController = false
                                keepScreenOn = true
                                isClickable = false
                                isLongClickable = false
                                isFocusable = false
                                isFocusableInTouchMode = false
                                alpha = 1f
                                setBackgroundColor(android.graphics.Color.BLACK)
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                                subtitleView?.visibility = android.view.View.GONE
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { view ->
                            view.alpha = 1f
                            if (view.player !== exoPlayer) view.player = exoPlayer
                            view.resizeMode = resizeMode
                            view.keepScreenOn = !(sleepGuardState.isSleepGuardLocked && sleepGuardState.dimScreenOnPause)
                            val showNativeBitmapSubtitles = !aiSubtitleState.enabled &&
                                playbackState.subtitlesEnabled &&
                                !playbackState.useExternalSubtitle &&
                                playbackState.extractedEmbeddedSubtitleTrack == null &&
                                playbackState.liveEmbeddedCues.isEmpty() &&
                                playbackState.embeddedSubtitleTracks.any { it.isSelected }
                            view.subtitleView?.visibility = if (showNativeBitmapSubtitles) {
                                android.view.View.VISIBLE
                            } else {
                                android.view.View.GONE
                            }
                        },
                        onRelease = { view ->
                            view.player = null
                        },
                        modifier = Modifier
                            .align(Alignment.Center)
                            .then(
                                if (!isInPipMode && forcedAspectRatio != null) {
                                    Modifier.aspectRatio(forcedAspectRatio)
                                } else {
                                    Modifier.fillMaxSize()
                                }
                            )
                            .onGloballyPositioned { coords ->
                                if (!isInPipMode) {
                                    val b = coords.boundsInWindow()
                                    val rect = android.graphics.Rect(
                                        b.left.toInt(),
                                        b.top.toInt(),
                                        b.right.toInt(),
                                        b.bottom.toInt()
                                    )
                                    if (!rect.isEmpty) onPipSourceRectChanged(rect)
                                }
                            }
                            .then(
                                if (isInPipMode) {
                                    Modifier
                                } else {
                                    Modifier.graphicsLayer {
                                        scaleX = videoZoomScale
                                        scaleY = videoZoomScale
                                        translationX = videoPanX
                                        translationY = videoPanY
                                    }
                                }
                            )
                    )
                }
            }
        } else {
            // Sleek Dark Video-to-Audio Listening View (video track disabled via Media3 TrackSelector)
            val isPureAudioTrack = remember(playbackState.currentUri, playbackState.mimeType) {
                playbackState.mimeType.startsWith("audio/", ignoreCase = true) ||
                    (playbackState.currentUri?.substringBefore('?')?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
                        in setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma"))
            }
            AudioOnlyListeningView(
                playbackState = playbackState,
                isPureAudioTrack = isPureAudioTrack,
                onBack = {
                    onPersistProgress()
                    onBack()
                },
                onSwitchBackToVideo = { onToggleAudioOnlyMode(false) },
                onMoveToBackground = {
                    PlayerManager.startBackgroundServiceSafely(context)
                    activity?.moveTaskToBack(true)
                },
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onSeekRelative = onSeekRelative,
                onPreviousVideo = onPreviousVideo,
                onNextVideo = onNextVideo,
                onOpenSleepGuard = onOpenSleepGuard,
                onOpenSpeed = { activeSheet = PlayerSheetType.SPEED }
            )
        }

        // Special Gift: Ambient Cinema Glow (Ambilight Edge Frame Overlay)
        if (ambientGlowEnabled && !isInPipMode && !playbackState.isAudioOnlyMode) {
            val glowTransition = rememberInfiniteTransition(label = "ambient_cinema_glow")
            val glowPhase by glowTransition.animateFloat(
                initialValue = 0.22f,
                targetValue = 0.52f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 3200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ambient_glow_phase"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to NeonViolet.copy(alpha = glowPhase * 0.55f),
                            0.14f to Color.Transparent,
                            0.86f to Color.Transparent,
                            1.0f to CyberCyan.copy(alpha = glowPhase * 0.55f)
                        )
                    )
                    .background(
                        Brush.horizontalGradient(
                            0.0f to ElectricPurple.copy(alpha = glowPhase * 0.42f),
                            0.10f to Color.Transparent,
                            0.90f to Color.Transparent,
                            1.0f to CyberCyan.copy(alpha = glowPhase * 0.42f)
                        )
                    )
            )
        }

        // 1-Second Auto-Hide Transient Speed Indicator (shows for 1s on hold / speed change, then disappears cleanly)
        AnimatedVisibility(
            visible = transientSpeedLabel != null && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
        ) {
            val label = transientSpeedLabel ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xCC0D0D1C),
                modifier = Modifier
                    .border(1.dp, CyberCyan.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                    .testTag("transient_speed_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.FastForward, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                    Text(
                        text = label,
                        color = Color.White,
                        fontFamily = MonoFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Transient Rotate Lock / Unlock Banner Pill
        AnimatedVisibility(
            visible = rotationLockBanner != null && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 58.dp)
        ) {
            val msg = rotationLockBanner ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xD90D0D1C),
                modifier = Modifier
                    .border(1.dp, CyberCyan.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
                    .testTag("rotation_lock_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isRotationLocked) Icons.Filled.ScreenLockRotation else Icons.Filled.ScreenRotation,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Muted Indicator Pill (when launched via Mute Play or muted) — tap to unmute instantly
        AnimatedVisibility(
            visible = playbackState.isMuted && rotationLockBanner == null && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (showControls) 58.dp else 14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xD91A1026),
                modifier = Modifier
                    .border(1.dp, AlertCrimson.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onToggleMute(false) }
                    .testTag("player_muted_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "Muted",
                        tint = AlertCrimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Muted • Tap to Unmute",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 1-Second Auto-Hide Transient Zoom Indicator (shows for 1s during/after pinch zoom in/out, then disappears cleanly)
        AnimatedVisibility(
            visible = transientZoomLabel != null && transientSpeedLabel == null && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp)
        ) {
            val label = transientZoomLabel ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xCC0D0D1C),
                modifier = Modifier
                    .border(1.dp, NeonViolet.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
                    .testTag("transient_zoom_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.ZoomOutMap, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(16.dp))
                    Text(
                        text = label,
                        color = Color.White,
                        fontFamily = MonoFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Error Card with Retry & Back
        if (playbackState.errorMessage != null && !isInPipMode) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xEE180D16),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .border(1.dp, AlertCrimson, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = AlertCrimson, modifier = Modifier.size(34.dp))
                    Text(
                        text = playbackState.errorMessage,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val nextDecoderLabel = when (playbackState.decoderMode) {
                            VideoDecoderMode.HW -> "Try HW+ Decoder"
                            VideoDecoderMode.HW_PLUS -> "Try SW Decoder"
                            VideoDecoderMode.SW -> "Try HW Decoder"
                        }
                        Button(
                            onClick = onToggleSoftwareDecoder,
                            colors = ButtonDefaults.buttonColors(containerColor = CyberCyan),
                            modifier = Modifier.testTag("player_error_sw_decoder_button")
                        ) {
                            Text(
                                text = nextDecoderLabel,
                                color = Color.Black,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Button(
                            onClick = onRetryPlayback,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                            modifier = Modifier.testTag("player_retry_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.retryPlayback)
                        }
                        OutlinedButton(onClick = onBack) {
                            Text("Back", color = Color.White)
                        }
                    }
                }
            }
        }

        // Direct On-Screen Word-Level Tap-to-Sync Subtitle Overlay (also shows Live AI Subtitles even if track subtitles are off)
        if (!playbackState.isAudioOnlyMode && (playbackState.subtitlesEnabled || aiSubtitleState.enabled) &&
            (activeCues.isNotEmpty() || quickTapSyncBanner != null) && !showSubtitleSyncOverlay
        ) {
            val bottomOffset = if (isInPipMode) 8.dp else {
                if (showControls && !isLocked) (prefs.subtitleBottomPaddingDp + 76f).dp
                else prefs.subtitleBottomPaddingDp.dp
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 18.dp)
                    .padding(bottom = bottomOffset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AnimatedVisibility(visible = quickTapSyncBanner != null && !isInPipMode) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xE60E1424),
                        modifier = Modifier
                            .border(1.dp, SyncEmerald.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                            .testTag("quick_tap_sync_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(16.dp))
                            Text(
                                text = quickTapSyncBanner.orEmpty(),
                                color = Color.White,
                                fontFamily = MonoFontFamily,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (playbackState.canUndoSubtitleOffset) {
                                TextButton(
                                    onClick = {
                                        onUndoSubtitleOffset()
                                        quickTapSyncBanner = "${strings.undo}: ${SubtitleSyncEngine.formatOffsetMs(PlayerManager.state.value.subtitleOffsetMs)}"
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = strings.undo, tint = CyberCyan, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(strings.undo, color = CyberCyan, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                if (activeCues.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black.copy(alpha = prefs.subtitleBgOpacity),
                        modifier = Modifier.testTag("player_subtitle_overlay")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            activeCues.forEach { cue ->
                                val cueIsRtl = UniversalSubtitleParser.isRtlSubtitleText(cue.cleanText)
                                val cueFontFamily = if (UniversalSubtitleParser.containsBengaliScript(cue.cleanText)) {
                                    BengaliFontFamily
                                } else {
                                    FontFamily.SansSerif
                                }
                                CompositionLocalProvider(
                                    LocalLayoutDirection provides if (cueIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                ) {
                                    if (isInPipMode || isLocked || cue.words.isEmpty()) {
                                        Text(
                                            text = cue.cleanText,
                                            fontFamily = cueFontFamily,
                                            fontSize = if (isInPipMode) 11.sp else prefs.subtitleFontSizeSp.sp,
                                            color = Color(prefs.subtitleTextColorArgb),
                                            fontWeight = FontWeight.Medium,
                                            textAlign = TextAlign.Center
                                        )
                                    } else {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            cue.words.forEach { word ->
                                                Text(
                                                    text = word.text,
                                                    fontFamily = cueFontFamily,
                                                    fontSize = prefs.subtitleFontSizeSp.sp,
                                                    color = Color(prefs.subtitleTextColorArgb),
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .clickable {
                                                            val cal = onTapSyncSubtitle(word.estimatedTimeMs, word.text)
                                                            val msStr = SubtitleSyncEngine.formatOffsetMs(cal.appliedOffsetMs)
                                                            val secStr = SubtitleSyncEngine.formatOffsetSeconds(cal.appliedOffsetMs)
                                                            quickTapSyncBanner = if (cal.refinedFromHistory) {
                                                                "${word.text} → $msStr ($secStr) • ${cal.sampleCount}x"
                                                            } else {
                                                                "${word.text} → $msStr ($secStr)"
                                                            }
                                                        }
                                                        .padding(horizontal = 2.dp, vertical = 1.dp)
                                                        .testTag("live_sub_word_${cue.index}_${word.wordIndex}")
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Unified Gesture HUD (Brightness / Volume / Swipe-Seek / Pinch-Zoom / 2-Finger Speed)
        AnimatedVisibility(
            visible = gestureHud != null && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val hud = gestureHud
            if (hud != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xD90D0D1C),
                    modifier = Modifier
                        .border(1.dp, NeonViolet.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                        .testTag("player_gesture_hud")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        val icon = when (hud.kind) {
                            GestureHudKind.BRIGHTNESS -> if (brightnessState.isAuto) Icons.Filled.BrightnessAuto else Icons.Filled.BrightnessHigh
                            GestureHudKind.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp
                            GestureHudKind.SEEK -> if (hud.title.startsWith("-")) Icons.Filled.FastRewind else Icons.Filled.FastForward
                            GestureHudKind.ZOOM -> Icons.Filled.ZoomOutMap
                            GestureHudKind.SPEED -> Icons.Filled.Speed
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = hud.title,
                            color = Color.White,
                            fontFamily = MonoFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!hud.subtitle.isNullOrBlank()) {
                            Text(
                                text = hud.subtitle,
                                color = Color.White.copy(alpha = 0.78f),
                                fontFamily = MonoFontFamily,
                                fontSize = 11.5.sp
                            )
                        }
                        if (hud.progress != null) {
                            LinearProgressIndicator(
                                progress = { hud.progress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .width(136.dp)
                                    .height(5.dp)
                                    .clip(CircleShape),
                                color = CyberCyan,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )
                        }
                    }
                }
            }
        }

        // Double-Tap Feedback Badge (Left Rewind / Middle Play-Pause / Right Forward)
        AnimatedVisibility(
            visible = doubleTapFeedback != null && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = CircleShape,
                color = NeonViolet.copy(alpha = 0.9f),
                modifier = Modifier.testTag("player_double_tap_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (doubleTapIsPlayPause) {
                        Icon(
                            imageVector = if (doubleTapPlayingAfterToggle) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = doubleTapFeedback.orEmpty(),
                        color = Color.White,
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                }
            }
        }

        // Clean Video Controls Overlay
        AnimatedVisibility(
            visible = !playbackState.isAudioOnlyMode && showControls && !isInPipMode && !showSubtitleSyncOverlay && !sleepGuardState.isSleepGuardLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isLocked) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xCC111122),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 24.dp)
                            .border(1.dp, NeonViolet, RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { isLocked = false }
                            .testTag("player_unlock_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.LockOpen, contentDescription = strings.tapToUnlock, tint = CyberCyan)
                            Text(strings.tapToUnlock, color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.78f),
                                0.25f to Color.Transparent,
                                0.72f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.86f)
                            )
                        )
                ) {
                    // TOP BAR (clean & uncluttered — NO standalone Subtitle Sync button!)
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                onPersistProgress()
                                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                onBack()
                            },
                            modifier = Modifier.testTag("player_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }

                        if (playbackState.isVaultVideo) {
                            Icon(
                                imageVector = Icons.Filled.EnhancedEncryption,
                                contentDescription = strings.vaultTitle,
                                tint = NeonViolet,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(18.dp)
                            )
                        }

                        val playerTitleMeta = remember(playbackState.title, playbackState.isVaultVideo) {
                            if (playbackState.isVaultVideo) null else VideoTitleFormatter.parse(playbackState.title)
                        }
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val epBadge = playerTitleMeta?.episodeBadge
                            if (epBadge != null) {
                                Surface(
                                    shape = RoundedCornerShape(7.dp),
                                    color = CyberCyan.copy(alpha = 0.22f),
                                    modifier = Modifier
                                        .border(1.dp, CyberCyan.copy(alpha = 0.78f), RoundedCornerShape(7.dp))
                                        .testTag("player_episode_badge")
                                ) {
                                    Text(
                                        text = epBadge,
                                        color = CyberCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (epBadge != null) {
                                    playerTitleMeta.seriesName
                                } else {
                                    playerTitleMeta?.displayTitle ?: playbackState.title
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Clean Top Bar: Direct Download (Online) + Cast to TV + AI Sub + Subtitle (CC) + Corner Three-Dot (⋮) menu!
                        val topBarDownloadUrl = playbackState.currentUri
                        val canDownloadTopBar = remember(topBarDownloadUrl, playbackState.isOnline, playbackState.isVaultVideo) {
                            playbackState.isOnline &&
                                !playbackState.isVaultVideo &&
                                VideoDownloadManager.checkDownloadEligibility(topBarDownloadUrl).canDownload
                        }
                        if (canDownloadTopBar && topBarDownloadUrl != null && (onDownloadOnlineOption != null || onDownloadOnlineVideo != null)) {
                            IconButton(
                                onClick = {
                                    downloadSheetTitle = playbackState.title
                                    returnToMoreMenuFromSheet = false
                                    sheetFullScreen = false
                                    activeSheet = PlayerSheetType.ONLINE_DOWNLOAD
                                },
                                modifier = Modifier.testTag("player_online_download_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download video or audio",
                                    tint = SyncEmerald
                                )
                            }
                        }

                        if (!playbackState.isVaultVideo) {
                            IconButton(
                                onClick = onOpenCastToTv,
                                modifier = Modifier.testTag("player_cast_tv_button")
                            ) {
                                Icon(
                                    imageVector = if (isCastingToTv) Icons.Filled.CastConnected else Icons.Filled.Cast,
                                    contentDescription = "Cast to TV",
                                    tint = if (isCastingToTv) SyncEmerald else Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                if (!aiSubtitleState.enabled) {
                                    onToggleAiSubtitles(true)
                                } else {
                                    sheetFullScreen = false
                                    activeSheet = PlayerSheetType.SUBTITLES
                                }
                            },
                            modifier = Modifier.testTag("player_ai_subtitle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = strings.aiSubtitleTitle,
                                tint = if (aiSubtitleState.enabled) CyberCyan else Color.White.copy(alpha = 0.8f)
                            )
                        }

                        IconButton(
                            onClick = {
                                sheetFullScreen = false
                                activeSheet = PlayerSheetType.SUBTITLES
                            },
                            modifier = Modifier.testTag("player_cc_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ClosedCaption,
                                contentDescription = strings.subtitleTrack,
                                tint = if (playbackState.subtitlesEnabled || aiSubtitleState.enabled) CyberCyan else Color.White.copy(alpha = 0.75f)
                            )
                        }

                        // Video Queue / All Videos Switcher right next to Corner Three-Dot (⋮) menu
                        val queueItems = remember(playbackState.currentUri, playbackState.queueSize, playbackState.queueIndex) {
                            PlayerManager.getVideoQueue()
                        }
                        if (queueItems.size > 1 && !playbackState.isVaultVideo) {
                            IconButton(
                                onClick = {
                                    returnToMoreMenuFromSheet = false
                                    sheetFullScreen = false
                                    activeSheet = PlayerSheetType.VIDEO_LIST
                                },
                                modifier = Modifier.testTag("player_video_list_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                    contentDescription = "Switch video in list",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        // Corner Three-Dot (⋮) Menu holding Sleep Timer, Repeat/Shuffle, Sound Boost, Cinema EQ, Info, Decoder, PiP & Controls
                        val hasActiveMoreBadge = playbackState.volumeBoostPercent > 100 ||
                            sleepGuardState.isEnabled ||
                            playbackState.cinemaEqPreset != CinemaEqPreset.NORMAL ||
                            ambientGlowEnabled ||
                            isCastingToTv
                        Box {
                            IconButton(
                                onClick = {
                                    sheetFullScreen = false
                                    activeSheet = PlayerSheetType.MORE_MENU
                                },
                                modifier = Modifier.testTag("player_more_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "More player options",
                                    tint = if (hasActiveMoreBadge) CyberCyan else Color.White
                                )
                            }
                            if (hasActiveMoreBadge) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(CyberCyan)
                                )
                            }
                        }
                    }

                    // CENTER PLAYBACK CONTROLS (Previous, Rewind 10s, Play/Pause, Forward 10s, Next)
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (playbackState.hasPreviousInQueue) {
                            IconButton(
                                onClick = onPreviousVideo,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .testTag("player_previous_video")
                            ) {
                                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous video", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }

                        IconButton(
                            onClick = { onSeekRelative(-10_000L) },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .testTag("player_rewind_10")
                        ) {
                            Icon(Icons.Filled.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }

                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(NeonViolet, ElectricPurple)))
                                .border(2.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                .clickable(onClick = ::handleUserPlayPauseToggle)
                                .testTag("player_play_pause"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        IconButton(
                            onClick = { onSeekRelative(10_000L) },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                                .testTag("player_forward_10")
                        ) {
                            Icon(Icons.Filled.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }

                        if (playbackState.hasNextInQueue) {
                            IconButton(
                                onClick = onNextVideo,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .testTag("player_next_video")
                            ) {
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next video", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    }

                    // BOTTOM TIMELINE + CONTROLS
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        val dur = playbackState.durationMs.coerceAtLeast(1L)
                        val displayPos = if (isScrubbing) scrubPositionMs else playbackState.positionMs

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = SubtitleSyncEngine.formatTimestamp(displayPos),
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                color = Color.White
                            )
                            Slider(
                                value = (displayPos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { fraction ->
                                    isScrubbing = true
                                    scrubPositionMs = (fraction * dur).toLong()
                                },
                                onValueChangeFinished = {
                                    onSeekTo(scrubPositionMs)
                                    isScrubbing = false
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = CyberCyan,
                                    activeTrackColor = NeonViolet,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("player_seek_slider")
                            )
                            Text(
                                text = SubtitleSyncEngine.formatTimestamp(playbackState.durationMs),
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { isLocked = true },
                                modifier = Modifier.testTag("player_lock_button")
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = strings.screenLocked, tint = Color.White)
                            }

                            TextButton(
                                onClick = { activeSheet = PlayerSheetType.SPEED },
                                modifier = Modifier.testTag("player_speed_button")
                            ) {
                                Icon(Icons.Filled.Speed, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = String.format(Locale.US, "%.2gx", playbackState.playbackSpeed),
                                    fontFamily = MonoFontFamily,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            TextButton(
                                onClick = {
                                    if (abs(videoZoomScale - 1.0f) > 0.02f) {
                                        resetZoomToFit()
                                    } else {
                                        onCycleAspectRatio()
                                    }
                                },
                                modifier = Modifier.testTag("player_aspect_button")
                            ) {
                                Icon(Icons.Filled.AspectRatio, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(playbackState.aspectRatioMode.label, color = Color.White, fontSize = 12.sp)
                            }

                            // Live Stream Quality Selector (only shown during online streaming)
                            if (playbackState.isOnline) {
                                val selectedTrack = playbackState.videoQualityTracks.firstOrNull { it.isSelected }
                                val qualityPillText = when {
                                    playbackState.isAutoVideoQuality -> "Auto"
                                    selectedTrack != null && selectedTrack.resolutionHeight > 0 -> "${selectedTrack.resolutionHeight}p"
                                    else -> "Quality"
                                }
                                TextButton(
                                    onClick = {
                                        returnToMoreMenuFromSheet = false
                                        sheetFullScreen = false
                                        activeSheet = PlayerSheetType.QUALITY
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("player_quality_button")
                                ) {
                                    Icon(Icons.Outlined.HighQuality, contentDescription = "Stream Quality", tint = CyberCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(qualityPillText, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            // Video-to-Audio Mode Button (plays audio only without converting or duplicating)
                            if (!playbackState.isVaultVideo) {
                                TextButton(
                                    onClick = { onToggleAudioOnlyMode(true) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("player_audio_only_button")
                                ) {
                                    Icon(Icons.Filled.Headphones, contentDescription = "Audio Mode", tint = CyberCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("Audio", color = Color.White, fontSize = 12.sp)
                                }
                            }

                            // Rotate Lock button:
                            // Single click -> Lock current rotation
                            // Double click -> Unlock Auto-Rotate
                            // Single click while already locked -> Flip orientation & keep locked
                            IconButton(
                                onClick = {
                                    val now = android.os.SystemClock.elapsedRealtime()
                                    if (!isRotationLocked) {
                                        pendingRotateFlipJob?.cancel()
                                        isRotationLocked = true
                                        lockedLandscape = isCurrentlyLandscape
                                        lastRotateTapMs = now
                                        activity?.requestedOrientation = if (lockedLandscape) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                        }
                                        rotationLockBanner = if (lockedLandscape) {
                                            "Locked Landscape • Double-tap to unlock"
                                        } else {
                                            "Locked Portrait • Double-tap to unlock"
                                        }
                                    } else if (now - lastRotateTapMs <= 420L) {
                                        // Double click -> Unlock Auto-Rotate!
                                        pendingRotateFlipJob?.cancel()
                                        pendingRotateFlipJob = null
                                        isRotationLocked = false
                                        lastRotateTapMs = 0L
                                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                                        rotationLockBanner = "Auto-Rotate Unlocked"
                                    } else {
                                        // First click while already locked -> wait 420ms to see if double-click unlock comes;
                                        // if not, flip Portrait <-> Landscape while staying locked.
                                        lastRotateTapMs = now
                                        val nextLandscape = !isCurrentlyLandscape
                                        pendingRotateFlipJob?.cancel()
                                        pendingRotateFlipJob = scope.launch {
                                            delay(420L)
                                            if (isRotationLocked) {
                                                lockedLandscape = nextLandscape
                                                activity?.requestedOrientation = if (nextLandscape) {
                                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                } else {
                                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                                }
                                                rotationLockBanner = if (nextLandscape) {
                                                    "Locked Landscape • Double-tap to unlock"
                                                } else {
                                                    "Locked Portrait • Double-tap to unlock"
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("player_rotate_button")
                            ) {
                                Icon(
                                    imageVector = if (isRotationLocked) Icons.Filled.ScreenLockRotation else Icons.Filled.ScreenRotation,
                                    contentDescription = if (isRotationLocked) "Rotation locked (double-tap to unlock)" else "Lock rotation",
                                    tint = if (isRotationLocked) CyberCyan else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // Subtle Live AI Subtitles Status Pill when generating or reporting an error
        if (aiSubtitleState.enabled && !isInPipMode && !showSubtitleSyncOverlay && !playbackState.isAudioOnlyMode) {
            val aiStatus = aiSubtitleState.status
            if (aiStatus is AiSubtitleStatus.Generating || aiStatus is AiSubtitleStatus.Error) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xCC0D0E1E),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (showControls) 58.dp else 14.dp)
                        .border(
                            1.dp,
                            if (aiStatus is AiSubtitleStatus.Error) AlertCrimson.copy(alpha = 0.7f) else CyberCyan.copy(alpha = 0.7f),
                            RoundedCornerShape(14.dp)
                        )
                        .testTag("player_ai_subtitle_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (aiStatus is AiSubtitleStatus.Generating) {
                            CircularProgressIndicator(
                                color = CyberCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "AI (${aiSubtitleState.language.nativeName}): ${aiStatus.detail}",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (aiStatus is AiSubtitleStatus.Error) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = AlertCrimson,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = aiStatus.message,
                                color = Color.White,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Stop AI Subtitles",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onToggleAiSubtitles(false) }
                        )
                    }
                }
            }
        }

        // Prominent Spinning Video Buffering Indicator (always visible above controls while buffering)
        if (!playbackState.isAudioOnlyMode && playbackState.isBuffering && playbackState.errorMessage == null && !showSubtitleSyncOverlay && !sleepGuardState.isSleepGuardLocked) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xD90A0A18),
                modifier = Modifier
                    .align(Alignment.Center)
                    .border(1.2.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .testTag("player_buffering_indicator")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 26.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = CyberCyan,
                        trackColor = Color.White.copy(alpha = 0.18f),
                        strokeWidth = 4.dp,
                        modifier = Modifier.size(46.dp)
                    )
                    Text(
                        text = "Buffering...",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Universal Subtitle Sync Overlay (opened strictly from inside the Subtitle settings/menu)
        if (showSubtitleSyncOverlay && !isInPipMode) {
            SubtitleSyncOverlay(
                subtitleTitle = playbackState.activeSubtitleName ?: playbackState.title,
                cues = playbackState.syncableCues,
                playbackPositionMs = playbackState.positionMs,
                isPlaying = playbackState.isPlaying,
                currentOffsetMs = playbackState.subtitleOffsetMs,
                initialOffsetMs = syncInitialOffsetMs,
                canUndo = playbackState.canUndoSubtitleOffset,
                calibrationSampleCount = playbackState.calibrationSampleCount,
                language = prefs.language,
                onTogglePlayPause = onTogglePlayPause,
                onTapSyncTargetMs = onTapSyncSubtitle,
                onSetOffsetMs = { ms -> onSetSubtitleOffset(ms, false) },
                onAdjustOffsetMs = { delta -> onAdjustSubtitleOffset(delta, false) },
                onUndoOffset = onUndoSubtitleOffset,
                onPickSubtitleFile = onPickSubtitleFile,
                onApplyAndClose = {
                    onSaveSubtitleSync()
                    showSubtitleSyncOverlay = false
                },
                onResetOffset = { onResetSubtitleOffset(false) },
                onCancelAndClose = { initial ->
                    onRevertSubtitleOffset(initial)
                    showSubtitleSyncOverlay = false
                }
            )
        }

        // Full-Screen Sleep Guard Lock Overlay
        if (sleepGuardState.isSleepGuardLocked && !isInPipMode) {
            SleepGuardPlayerLockOverlay(
                state = sleepGuardState,
                onUnlock = {
                    onUnlockSleepGuard()
                    showControls = true
                },
                onOpenSleepGuard = onOpenSleepGuard
            )
        }

        // First-Time Interactive Video Player Tutorial Overlay (With Skip Button)
        if (showTutorialOverlay && !isInPipMode && !sleepGuardState.isSleepGuardLocked) {
            PlayerFirstTimeTutorialOverlay(
                onSkipOrDone = {
                    showTutorialOverlay = false
                    onDismissPlayerTutorial()
                    if (reopenMoreMenuAfterTutorial) {
                        reopenMoreMenuAfterTutorial = false
                        activeSheet = PlayerSheetType.MORE_MENU
                        showControls = true
                    }
                }
            )
        }
    }

    // Compact Expandable Player Sheets (Subtitles + Live AI Subtitles, Audio Track, Speed) with Tap-to-Fullscreen & X Close
    if (activeSheet != PlayerSheetType.NONE) {
        val closeOrReturnSheet: () -> Unit = {
            if (returnToMoreMenuFromSheet && activeSheet != PlayerSheetType.MORE_MENU) {
                returnToMoreMenuFromSheet = false
                activeSheet = PlayerSheetType.MORE_MENU
            } else {
                returnToMoreMenuFromSheet = false
                activeSheet = PlayerSheetType.NONE
                sheetFullScreen = false
            }
        }
        Dialog(
            onDismissRequest = closeOrReturnSheet,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val isMoreMenu = activeSheet == PlayerSheetType.MORE_MENU
            val isCornerMiniMenu = isMoreMenu && !sheetFullScreen
            val dialogView = LocalView.current
            LaunchedEffect(isCornerMiniMenu, sheetFullScreen) {
                runCatching {
                    val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
                    dialogWindow?.setDimAmount(if (isCornerMiniMenu) 0f else if (sheetFullScreen) 0.72f else 0.45f)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        when {
                            sheetFullScreen -> Color.Black.copy(alpha = 0.92f)
                            isCornerMiniMenu -> Color.Black.copy(alpha = 0.04f)
                            else -> Color.Black.copy(alpha = 0.56f)
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!sheetFullScreen) {
                            closeOrReturnSheet()
                        }
                    },
                contentAlignment = when {
                    sheetFullScreen -> Alignment.Center
                    isCornerMiniMenu -> Alignment.BottomEnd
                    else -> Alignment.BottomCenter
                }
            ) {
                Surface(
                    shape = when {
                        sheetFullScreen -> RoundedCornerShape(0.dp)
                        isCornerMiniMenu -> RoundedCornerShape(16.dp)
                        else -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                    },
                    color = if (isMoreMenu) Color(0xEB0B0B10) else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .then(
                            when {
                                sheetFullScreen -> Modifier.fillMaxSize()
                                isCornerMiniMenu -> Modifier
                                    .padding(end = 10.dp, bottom = 10.dp)
                                    .widthIn(min = 212.dp, max = 248.dp)
                                    .wrapContentHeight()
                                    .heightIn(max = 264.dp)
                                else -> Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp)
                                    .height(390.dp)
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = if (isMoreMenu) Color.White.copy(alpha = 0.14f) else NeonViolet.copy(alpha = 0.45f),
                            shape = when {
                                sheetFullScreen -> RoundedCornerShape(0.dp)
                                isCornerMiniMenu -> RoundedCornerShape(16.dp)
                                else -> RoundedCornerShape(22.dp)
                            }
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("player_compact_sheet_dialog")
                ) {
                    Column(
                        modifier = Modifier
                            .then(if (isCornerMiniMenu) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                            .padding(
                                horizontal = if (isCornerMiniMenu) 10.dp else 16.dp,
                                vertical = if (isCornerMiniMenu) 8.dp else 12.dp
                            )
                    ) {
                        // Compact Header with Title, Expand/Collapse Full-Screen toggle, and explicit Close (X)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { sheetFullScreen = !sheetFullScreen },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val sheetTitle = when (activeSheet) {
                                PlayerSheetType.SUBTITLES -> strings.subtitleTrack
                                PlayerSheetType.AUDIO -> strings.audioTrack
                                PlayerSheetType.QUALITY -> "Stream Quality"
                                PlayerSheetType.ONLINE_DOWNLOAD -> if (selectedDownloadQuality?.isAudioOnly == true) "Download Audio (M4A)" else "Download Video / Audio"
                                PlayerSheetType.SPEED -> "${strings.speed}: ${String.format(Locale.US, "%.2fx", playbackState.playbackSpeed)}"
                                PlayerSheetType.MORE_MENU -> "Options"
                                PlayerSheetType.VIDEO_LIST -> "All Videos (${PlayerManager.getVideoQueue().size})"
                                PlayerSheetType.EQ_SOUND -> "Equalizer & 200% Sound"
                                PlayerSheetType.INFO -> "Media Info"
                                PlayerSheetType.NONE -> ""
                            }
                            if (returnToMoreMenuFromSheet && activeSheet != PlayerSheetType.MORE_MENU) {
                                IconButton(
                                    onClick = closeOrReturnSheet,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("player_sheet_back_to_more")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to options",
                                        tint = CyberCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Text(
                                text = sheetTitle,
                                style = if (isCornerMiniMenu) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isMoreMenu) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { sheetFullScreen = !sheetFullScreen },
                                modifier = Modifier
                                    .size(if (isCornerMiniMenu) 26.dp else 36.dp)
                                    .testTag("player_sheet_fullscreen_toggle")
                            ) {
                                Icon(
                                    imageVector = if (sheetFullScreen) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                                    contentDescription = if (sheetFullScreen) "Compact view" else "Full screen",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(if (isCornerMiniMenu) 14.dp else 18.dp)
                                )
                            }
                            IconButton(
                                onClick = closeOrReturnSheet,
                                modifier = Modifier
                                    .size(if (isCornerMiniMenu) 26.dp else 36.dp)
                                    .testTag("player_sheet_close_x")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close",
                                    tint = if (isMoreMenu) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(if (isCornerMiniMenu) 15.dp else 20.dp)
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = if (isCornerMiniMenu) 4.dp else 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        if (activeSheet == PlayerSheetType.VIDEO_LIST) {
                            val qItems = remember(playbackState.currentUri, playbackState.queueSize, playbackState.queueIndex) {
                                PlayerManager.getVideoQueue()
                            }
                            val activeIdx = remember(qItems, playbackState.queueIndex, playbackState.currentUri) {
                                val byUri = playbackState.currentUri?.let { cur ->
                                    qItems.indexOfFirst { it.uri == cur }
                                } ?: -1
                                when {
                                    byUri >= 0 -> byUri
                                    playbackState.queueIndex in qItems.indices -> playbackState.queueIndex
                                    else -> 0
                                }
                            }
                            val targetScrollIdx = (activeIdx - 1).coerceAtLeast(0)
                            val videoListState = rememberLazyListState(
                                initialFirstVisibleItemIndex = targetScrollIdx
                            )
                            LaunchedEffect(activeSheet, activeIdx, qItems.size, sheetFullScreen) {
                                if (activeSheet == PlayerSheetType.VIDEO_LIST && qItems.isNotEmpty()) {
                                    snapshotFlow {
                                        videoListState.layoutInfo.totalItemsCount > 0 &&
                                            videoListState.layoutInfo.viewportSize.height > 0
                                    }.first { it }
                                    withFrameNanos { }
                                    videoListState.scrollToItem(targetScrollIdx, 0)
                                }
                            }
                            if (qItems.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                ) {
                                    Text(
                                        text = "No queued videos available.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = videoListState,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    itemsIndexed(
                                        items = qItems,
                                        key = { idx, item -> "${idx}_${item.uri}" }
                                    ) { idx, item ->
                                        val isCurrent = idx == activeIdx
                                        val displayTitle = remember(item.title) {
                                            VideoTitleFormatter.parse(item.title).displayTitle
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isCurrent) NeonViolet.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(
                                                    width = if (isCurrent) 1.5.dp else 0.8.dp,
                                                    color = if (isCurrent) CyberCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    activeSheet = PlayerSheetType.NONE
                                                    sheetFullScreen = false
                                                    if (!isCurrent) {
                                                        onPlayQueueItem(idx)
                                                    }
                                                }
                                                .testTag("player_queue_item_$idx")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isCurrent) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 13.sp
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = displayTitle,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isCurrent) CyberCyan else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val metaParts = buildList {
                                                        if (isCurrent) add("Now Playing")
                                                        if (item.durationMs > 0L) add(SubtitleSyncEngine.formatTimestamp(item.durationMs))
                                                        val sz = formatFileSize(item.sizeBytes)
                                                        if (sz.isNotBlank()) add(sz)
                                                    }.joinToString(" • ")
                                                    if (metaParts.isNotBlank()) {
                                                        Text(
                                                            text = metaParts,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (isCurrent) CyberCyan.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                if (isCurrent) {
                                                    Icon(
                                                        imageVector = Icons.Filled.PlayArrow,
                                                        contentDescription = "Playing",
                                                        tint = CyberCyan,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when (activeSheet) {
                                PlayerSheetType.SUBTITLES -> {
                                    // LIVE AI SUBTITLES (10 Most Widely Spoken Languages)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (aiSubtitleState.enabled) NeonViolet.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                1.dp,
                                                if (aiSubtitleState.enabled) CyberCyan.copy(alpha = 0.75f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .testTag("sheet_ai_subtitles_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = CyberCyan,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                    Column {
                                                        Text(
                                                            text = strings.aiSubtitleTitle,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                        val subtitleHint = when (val st = aiSubtitleState.status) {
                                                            is AiSubtitleStatus.Generating -> st.detail
                                                            is AiSubtitleStatus.Active -> "${st.modeLabel} • ${st.cueCount} lines"
                                                            is AiSubtitleStatus.Error -> st.message
                                                            AiSubtitleStatus.Idle -> "Live AI subtitles in 59+ world languages"
                                                        }
                                                        Text(
                                                            text = subtitleHint,
                                                            fontSize = 11.sp,
                                                            color = if (aiSubtitleState.status is AiSubtitleStatus.Error) AlertCrimson else CyberCyan
                                                        )
                                                    }
                                                }
                                                Switch(
                                                    checked = aiSubtitleState.enabled,
                                                    onCheckedChange = onToggleAiSubtitles,
                                                    colors = SwitchDefaults.colors(
                                                        checkedThumbColor = Color.White,
                                                        checkedTrackColor = NeonViolet
                                                    ),
                                                    modifier = Modifier.testTag("sheet_ai_subtitles_switch")
                                                )
                                            }

                                            // Exact 2 AI Subtitle Options: AI Sub (Active) & AI Translate (Coming Soon)
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                AiSubtitleMode.entries.forEach { mode ->
                                                    val isComingSoon = mode == AiSubtitleMode.AI_TRANSLATE
                                                    val modeSelected = aiSubtitleState.mode == mode && !isComingSoon
                                                    FilterChip(
                                                        selected = modeSelected,
                                                        onClick = {
                                                            if (isComingSoon) {
                                                                showVoiceTranslateComingSoon = true
                                                            } else {
                                                                showVoiceTranslateComingSoon = false
                                                            }
                                                            onSelectAiSubtitleMode(mode)
                                                        },
                                                        label = {
                                                            Text(
                                                                text = if (isComingSoon) "${mode.label} • Soon" else mode.label,
                                                                fontSize = 11.5.sp,
                                                                fontWeight = if (modeSelected) FontWeight.Bold else FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = CyberCyan.copy(alpha = 0.28f),
                                                            selectedLabelColor = CyberCyan
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("ai_sub_mode_${mode.name.lowercase()}")
                                                    )
                                                }
                                            }
                                            if (showVoiceTranslateComingSoon) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = NeonViolet.copy(alpha = 0.22f),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .border(1.dp, CyberCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                                        .testTag("ai_translate_coming_soon_banner")
                                                ) {
                                                    Text(
                                                        text = "Coming Soon — Free Voice-to-Subtitle will arrive in a future update. Use AI Sub right now to translate any video subtitle into 59+ languages!",
                                                        fontSize = 11.5.sp,
                                                        color = CyberCyan,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = aiSubtitleState.mode.description,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            // Universal 59-Language Searchable Selector (Any Language -> Any Language)
                                            var aiLangQuery by remember { mutableStateOf("") }
                                            var showAllAiLanguages by remember { mutableStateOf(false) }
                                            OutlinedTextField(
                                                value = aiLangQuery,
                                                onValueChange = { aiLangQuery = it },
                                                singleLine = true,
                                                placeholder = {
                                                    Text(
                                                        text = "Search any language (e.g. Bangla, Japanese, Korean, Arabic...)",
                                                        fontSize = 11.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Filled.Search,
                                                        contentDescription = "Search language",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                },
                                                trailingIcon = {
                                                    if (aiLangQuery.isNotEmpty()) {
                                                        IconButton(onClick = { aiLangQuery = "" }) {
                                                            Icon(
                                                                imageVector = Icons.Filled.Close,
                                                                contentDescription = "Clear search",
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("ai_sub_lang_search")
                                            )

                                            val visibleLanguages = remember(aiLangQuery, showAllAiLanguages, aiSubtitleState.language) {
                                                val q = aiLangQuery.trim()
                                                when {
                                                    q.isNotEmpty() -> AiSubtitleLanguage.entries.filter { it.matchesQuery(q) }
                                                    showAllAiLanguages -> AiSubtitleLanguage.entries
                                                    else -> buildList {
                                                        if (!aiSubtitleState.language.isPopular) {
                                                            add(aiSubtitleState.language)
                                                        }
                                                        addAll(AiSubtitleLanguage.popularEntries)
                                                    }
                                                }
                                            }

                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                visibleLanguages.forEach { lang ->
                                                    val selected = aiSubtitleState.language == lang
                                                    FilterChip(
                                                        selected = selected,
                                                        onClick = { onSelectAiSubtitleLanguage(lang) },
                                                        label = {
                                                            Text(
                                                                text = if (lang.nativeName == lang.englishName) lang.englishName else "${lang.nativeName} · ${lang.englishName}",
                                                                fontSize = 11.sp,
                                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = NeonViolet.copy(alpha = 0.35f),
                                                            selectedLabelColor = CyberCyan
                                                        ),
                                                        modifier = Modifier.testTag("ai_sub_lang_${lang.code}")
                                                    )
                                                }
                                                if (aiLangQuery.isBlank()) {
                                                    FilterChip(
                                                        selected = showAllAiLanguages,
                                                        onClick = { showAllAiLanguages = !showAllAiLanguages },
                                                        label = {
                                                            Text(
                                                                text = if (showAllAiLanguages) "Show Popular" else "+ All ${AiSubtitleLanguage.entries.size} Languages",
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = CyberCyan
                                                            )
                                                        },
                                                        modifier = Modifier.testTag("ai_sub_lang_toggle_all")
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Subtitle Timing Sync lives strictly inside Subtitle settings/menu
                                    Button(
                                        onClick = { openSyncOverlay() },
                                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sheet_open_subtitle_sync")
                                    ) {
                                        Icon(Icons.Filled.Sync, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "${strings.openSubtitleSync} (${SubtitleSyncEngine.formatOffsetMs(playbackState.subtitleOffsetMs)})",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    // Quick inline forward / backward delay adjustment right inside Subtitle menu
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onAdjustSubtitleOffset(-250L, true) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text("-250ms", fontFamily = MonoFontFamily, fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onResetSubtitleOffset(true) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text("Reset", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onAdjustSubtitleOffset(250L, true) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text("+250ms", fontFamily = MonoFontFamily, fontSize = 12.sp)
                                        }
                                    }

                                    // Load External Subtitle File (.srt, .ass, .ssa, .vtt)
                                    OutlinedButton(
                                        onClick = {
                                            activeSheet = PlayerSheetType.NONE
                                            sheetFullScreen = false
                                            onPickSubtitleFile()
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("sheet_pick_subtitle")
                                    ) {
                                        Icon(Icons.Outlined.FileOpen, contentDescription = null, tint = CyberCyan)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(strings.loadExternalSubtitle)
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    TrackOptionRow(
                                        label = strings.disableSubtitles,
                                        selected = !playbackState.subtitlesEnabled && !aiSubtitleState.enabled,
                                        onClick = {
                                            onToggleAiSubtitles(false)
                                            onDisableSubtitles()
                                            activeSheet = PlayerSheetType.NONE
                                            sheetFullScreen = false
                                        }
                                    )

                                    playbackState.externalSubtitleTrack?.let { ext ->
                                        Text(strings.externalSubtitle, style = MaterialTheme.typography.labelLarge, color = CyberCyan)
                                        TrackOptionRow(
                                            label = "${ext.title} (${ext.format.extension.uppercase()} • ${ext.cues.size} lines)",
                                            selected = playbackState.subtitlesEnabled && playbackState.useExternalSubtitle && !aiSubtitleState.enabled,
                                            onClick = {
                                                onToggleAiSubtitles(false)
                                                onSelectExternalSubtitle()
                                                activeSheet = PlayerSheetType.NONE
                                                sheetFullScreen = false
                                            }
                                        )
                                    }

                                    Text(strings.embeddedSubtitles, style = MaterialTheme.typography.labelLarge, color = CyberCyan)
                                    if (playbackState.embeddedSubtitleTracks.isEmpty()) {
                                        Text(
                                            text = strings.noEmbeddedSubtitles,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        playbackState.embeddedSubtitleTracks.forEach { track ->
                                            TrackOptionRow(
                                                label = track.label,
                                                selected = playbackState.subtitlesEnabled && !playbackState.useExternalSubtitle && track.isSelected && !aiSubtitleState.enabled,
                                                onClick = {
                                                    onToggleAiSubtitles(false)
                                                    onSelectEmbeddedSubtitle(track)
                                                    activeSheet = PlayerSheetType.NONE
                                                    sheetFullScreen = false
                                                }
                                            )
                                        }
                                    }
                                }

                                PlayerSheetType.AUDIO -> {
                                    if (playbackState.audioTracks.isEmpty()) {
                                        Text(
                                            text = strings.noAudioTracks,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        playbackState.audioTracks.forEach { track ->
                                            TrackOptionRow(
                                                label = track.label,
                                                selected = track.isSelected,
                                                onClick = {
                                                    onSelectAudioTrack(track)
                                                    closeOrReturnSheet()
                                                }
                                            )
                                        }
                                    }
                                }

                                PlayerSheetType.QUALITY -> {
                                    // Data-Saver Max Resolution Cap (works immediately on HLS/DASH adaptive streams)
                                    Text(
                                        text = "Data-Saver Quality Cap (${playbackState.streamingQualityCap.shortLabel})",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = CyberCyan
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        StreamingQualityCap.entries.forEach { cap ->
                                            val capSelected = playbackState.streamingQualityCap == cap
                                            FilterChip(
                                                selected = capSelected,
                                                onClick = { onStreamingQualityCapChange(cap) },
                                                label = { Text(cap.shortLabel, fontSize = 11.5.sp) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = NeonViolet.copy(alpha = 0.36f),
                                                    selectedLabelColor = CyberCyan
                                                ),
                                                modifier = Modifier.testTag("player_quality_cap_${cap.name}")
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    val tracks = playbackState.videoQualityTracks
                                    TrackOptionRow(
                                        label = "Auto (Adaptive Best)",
                                        selected = playbackState.isAutoVideoQuality,
                                        onClick = {
                                            onSelectVideoQuality(null)
                                            closeOrReturnSheet()
                                        }
                                    )
                                    if (tracks.isEmpty()) {
                                        Text(
                                            text = "Adaptive resolution tracks appear on multi-bitrate HLS/DASH streams. Data-Saver cap above applies automatically when available.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        tracks.forEach { track ->
                                            TrackOptionRow(
                                                label = track.label,
                                                selected = !playbackState.isAutoVideoQuality && track.isSelected,
                                                onClick = {
                                                    onSelectVideoQuality(track)
                                                    closeOrReturnSheet()
                                                }
                                            )
                                        }
                                        if (tracks.size == 1 && playbackState.isOnline) {
                                            Text(
                                                text = "This link streams a single original MP4 file. To download in 720p/480p/360p or Audio (M4A), use Download.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = CyberCyan.copy(alpha = 0.85f)
                                            )
                                        }
                                    }

                                    val qUrl = playbackState.currentUri
                                    val canSwitchToDownload = playbackState.isOnline &&
                                        !playbackState.isVaultVideo &&
                                        qUrl != null &&
                                        VideoDownloadManager.checkDownloadEligibility(qUrl).canDownload &&
                                        (onDownloadOnlineOption != null || onDownloadOnlineVideo != null)
                                    if (canSwitchToDownload) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        Button(
                                            onClick = {
                                                downloadSheetTitle = playbackState.title
                                                activeSheet = PlayerSheetType.ONLINE_DOWNLOAD
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = SyncEmerald, contentColor = Color.Black),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("player_quality_to_download_button")
                                        ) {
                                            Icon(Icons.Filled.Download, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Download Video / Audio (M4A)", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                PlayerSheetType.ONLINE_DOWNLOAD -> {
                                    val activeUrl = playbackState.currentUri
                                    val options = downloadProbeResult?.options.orEmpty()
                                    val probeErr = downloadProbeResult?.errorReason
                                    val canStart = !isProbingDownloadQualities && activeUrl != null && (probeErr == null || options.isNotEmpty())

                                    OutlinedTextField(
                                        value = downloadSheetTitle,
                                        onValueChange = { downloadSheetTitle = it },
                                        label = {
                                            Text(if (selectedDownloadQuality?.isAudioOnly == true) "Audio file name" else "Video file name")
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    when {
                                        isProbingDownloadQualities -> {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                CircularProgressIndicator(color = CyberCyan, strokeWidth = 2.4.dp, modifier = Modifier.size(22.dp))
                                                Text(
                                                    text = "Checking video qualities, sizes & Audio (M4A)...",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                        }
                                        probeErr != null && options.isEmpty() -> {
                                            Text(
                                                text = probeErr,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AlertCrimson
                                            )
                                        }
                                        else -> {
                                            options.forEach { option ->
                                                val isSelected = selectedDownloadQuality?.id == option.id
                                                val accent = when {
                                                    option.isAudioOnly -> SyncEmerald
                                                    option.resolutionHeight >= 720 -> CyberCyan
                                                    else -> NeonViolet
                                                }
                                                val detail = when {
                                                    option.isAudioOnly && option.isDirectServerVariant -> "Direct Audio • Saves to Music"
                                                    option.isAudioOnly -> "Extract M4A Audio • Saves to Music"
                                                    option.isDirectServerVariant -> "Direct 6x Turbo"
                                                    else -> "Auto-resize to ${option.targetTranscodeHeight ?: option.resolutionHeight}p MP4"
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = if (isSelected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .border(
                                                            width = if (isSelected) 1.3.dp else 0.8.dp,
                                                            color = if (isSelected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                                            shape = RoundedCornerShape(12.dp)
                                                        )
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { selectedDownloadQuality = option }
                                                        .testTag("player_download_option_${option.id}")
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = when {
                                                                isSelected -> Icons.Filled.CheckCircle
                                                                option.isAudioOnly -> Icons.Filled.MusicNote
                                                                else -> Icons.Outlined.RadioButtonUnchecked
                                                            },
                                                            contentDescription = null,
                                                            tint = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = option.label,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 13.5.sp
                                                            )
                                                            Text(
                                                                text = if (option.fileSizeBytes > 0L) "${formatFileSize(option.fileSizeBytes)} • $detail" else detail,
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        val tag = if (option.isAudioOnly) {
                                                            if (option.bitrateKbps > 0) "${option.bitrateKbps}k" else "M4A"
                                                        } else {
                                                            option.badge ?: ""
                                                        }
                                                        if (tag.isNotBlank()) {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = accent.copy(alpha = 0.22f)
                                                            ) {
                                                                Text(
                                                                    text = tag,
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = accent,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    val chosen = selectedDownloadQuality
                                    val destLabel = if (chosen?.isAudioOnly == true) {
                                        "Saves to Music/${VideoDownloadManager.AUDIO_DOWNLOADS_SUBFOLDER}"
                                    } else {
                                        "Saves to Movies/${VideoDownloadManager.DOWNLOADS_SUBFOLDER}"
                                    }
                                    Text(
                                        text = destLabel,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Button(
                                        onClick = {
                                            val urlToUse = chosen?.mediaUrl ?: activeUrl ?: return@Button
                                            val titleToUse = downloadSheetTitle.trim().ifBlank { playbackState.title }
                                            val refToUse = chosen?.referer ?: downloadProbeResult?.referer ?: playbackState.customReferer
                                            activeSheet = PlayerSheetType.NONE
                                            sheetFullScreen = false
                                            if (onDownloadOnlineOption != null) {
                                                onDownloadOnlineOption(
                                                    urlToUse,
                                                    titleToUse,
                                                    refToUse,
                                                    chosen?.label,
                                                    chosen?.targetTranscodeHeight,
                                                    chosen?.isAudioOnly == true
                                                )
                                            } else {
                                                onDownloadOnlineVideo?.invoke(urlToUse, titleToUse)
                                            }
                                        },
                                        enabled = canStart,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (chosen?.isAudioOnly == true) SyncEmerald else CyberCyan,
                                            contentColor = Color.Black
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("player_confirm_online_download_button")
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = when {
                                                isProbingDownloadQualities -> "Checking..."
                                                chosen != null && chosen.fileSizeBytes > 0L -> "Download ${chosen.label} (${formatFileSize(chosen.fileSizeBytes)})"
                                                chosen != null -> "Download ${chosen.label}"
                                                else -> "Download Now"
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                PlayerSheetType.SPEED -> {
                                    Slider(
                                        value = playbackState.playbackSpeed,
                                        onValueChange = onSpeedChange,
                                        valueRange = 0.25f..4.0f,
                                        steps = 14,
                                        colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f).forEach { spd ->
                                            FilterChip(
                                                selected = abs(playbackState.playbackSpeed - spd) < 0.02f,
                                                onClick = { onSpeedChange(spd) },
                                                label = { Text("${spd}x") },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = NeonViolet.copy(alpha = 0.3f),
                                                    selectedLabelColor = CyberCyan
                                                )
                                            )
                                        }
                                    }
                                }

                                PlayerSheetType.MORE_MENU -> {
                                    // 1. Compact Playback Mode Capsule [Repeat All | Play/Pause | Repeat One | Shuffle]
                                    // (Sleep timer / Auto-pause quick row removed because Sleep Guard is already present below)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0xFF1A1A22),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("more_menu_mode_capsule")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val repAllSelected = playbackState.repeatMode == 2
                                            val repOneSelected = playbackState.repeatMode == 1
                                            val shuffleSelected = playbackState.shuffleEnabled

                                            val modeSegments = listOf(
                                                Triple(
                                                    Icons.Filled.Repeat,
                                                    "Repeat All",
                                                    repAllSelected
                                                ) to { onSetRepeatMode(if (repAllSelected) 0 else 2) },
                                                Triple(
                                                    Icons.Filled.RepeatOne,
                                                    "Repeat One",
                                                    repOneSelected
                                                ) to { onSetRepeatMode(if (repOneSelected) 0 else 1) },
                                                Triple(
                                                    Icons.Filled.Shuffle,
                                                    "Shuffle",
                                                    shuffleSelected
                                                ) to { onToggleShuffleMode() }
                                            )

                                            modeSegments.forEachIndexed { idx, (meta, action) ->
                                                val (iconVec, desc, isSel) = meta
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(if (sheetFullScreen) 40.dp else 30.dp)
                                                        .clip(RoundedCornerShape(9.dp))
                                                        .background(if (isSel) Color.White else Color.Transparent)
                                                        .clickable(onClick = action)
                                                        .testTag("more_mode_seg_$idx"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = iconVec,
                                                        contentDescription = desc,
                                                        tint = if (isSel) Color.Black else Color.White.copy(alpha = 0.85f),
                                                        modifier = Modifier.size(if (sheetFullScreen) 21.dp else 16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(if (sheetFullScreen) 4.dp else 2.dp))

                                    // 2. Ultra-Compact 4-Column Corner Grid
                                    val downloadableUrl = playbackState.currentUri
                                    val canDownloadCurrent = remember(downloadableUrl, playbackState.isOnline, playbackState.isVaultVideo) {
                                        playbackState.isOnline &&
                                            !playbackState.isVaultVideo &&
                                            VideoDownloadManager.checkDownloadEligibility(downloadableUrl).canDownload
                                    }
                                    data class MoreGridAction(
                                        val icon: androidx.compose.ui.graphics.vector.ImageVector,
                                        val label: String,
                                        val tint: Color = Color.White,
                                        val testTag: String,
                                        val onClick: () -> Unit
                                    )
                                    val gridActions = buildList {
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.Mic,
                                                label = "Audio Track",
                                                testTag = "more_menu_audio_track",
                                                onClick = {
                                                    returnToMoreMenuFromSheet = true
                                                    activeSheet = PlayerSheetType.AUDIO
                                                }
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.GraphicEq,
                                                label = "Equalizer",
                                                tint = if (playbackState.cinemaEqPreset != CinemaEqPreset.NORMAL) CyberCyan else Color.White,
                                                testTag = "more_menu_equalizer",
                                                onClick = {
                                                    returnToMoreMenuFromSheet = true
                                                    activeSheet = PlayerSheetType.EQ_SOUND
                                                }
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                                label = "Favorite",
                                                tint = if (isFavorite) Color(0xFFF43F5E) else Color.White,
                                                testTag = "more_menu_favorite",
                                                onClick = onToggleFavorite
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.Info,
                                                label = "Info",
                                                testTag = "more_menu_info",
                                                onClick = {
                                                    returnToMoreMenuFromSheet = true
                                                    activeSheet = PlayerSheetType.INFO
                                                }
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.TouchApp,
                                                label = "Gesture",
                                                testTag = "more_menu_tutorial",
                                                onClick = {
                                                    reopenMoreMenuAfterTutorial = true
                                                    activeSheet = PlayerSheetType.NONE
                                                    sheetFullScreen = false
                                                    showTutorialOverlay = true
                                                }
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.ClosedCaption,
                                                label = "Subtitle",
                                                tint = if (playbackState.subtitlesEnabled || aiSubtitleState.enabled) CyberCyan else Color.White,
                                                testTag = "more_menu_subtitle",
                                                onClick = {
                                                    returnToMoreMenuFromSheet = true
                                                    activeSheet = PlayerSheetType.SUBTITLES
                                                }
                                            )
                                        )
                                        // Quality option shown ONLY during online streaming
                                        if (playbackState.isOnline) {
                                            add(
                                                MoreGridAction(
                                                    icon = Icons.Outlined.HighQuality,
                                                    label = "Quality",
                                                    tint = if (playbackState.streamingQualityCap != StreamingQualityCap.AUTO) CyberCyan else Color.White,
                                                    testTag = "more_menu_quality",
                                                    onClick = {
                                                        returnToMoreMenuFromSheet = true
                                                        activeSheet = PlayerSheetType.QUALITY
                                                    }
                                                )
                                            )
                                        }
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.Speed,
                                                label = "Speed",
                                                testTag = "more_menu_speed",
                                                onClick = {
                                                    returnToMoreMenuFromSheet = true
                                                    activeSheet = PlayerSheetType.SPEED
                                                }
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = Icons.AutoMirrored.Filled.VolumeUp,
                                                label = "Sound 200%",
                                                tint = if (playbackState.volumeBoostPercent > 100) CyberCyan else Color.White,
                                                testTag = "more_menu_sound_boost",
                                                onClick = {
                                                    returnToMoreMenuFromSheet = true
                                                    activeSheet = PlayerSheetType.EQ_SOUND
                                                }
                                            )
                                        )
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.AutoAwesome,
                                                label = "Ambient",
                                                tint = if (ambientGlowEnabled) CyberCyan else Color.White,
                                                testTag = "more_menu_ambient_glow_toggle",
                                                onClick = { ambientGlowEnabled = !ambientGlowEnabled }
                                            )
                                        )
                                        if (!playbackState.isVaultVideo) {
                                            add(
                                                MoreGridAction(
                                                    icon = Icons.Outlined.Cast,
                                                    label = "Cast TV",
                                                    tint = if (isCastingToTv) SyncEmerald else Color.White,
                                                    testTag = "more_menu_cast_tv",
                                                    onClick = {
                                                        reopenMoreMenuAfterOverlay = true
                                                        activeSheet = PlayerSheetType.NONE
                                                        sheetFullScreen = false
                                                        onOpenCastToTv()
                                                    }
                                                )
                                            )
                                        }
                                        add(
                                            MoreGridAction(
                                                icon = Icons.Outlined.Memory,
                                                label = "Decoder ${playbackState.decoderMode.badge}",
                                                testTag = "more_menu_decoder",
                                                onClick = { onToggleSoftwareDecoder() }
                                            )
                                        )
                                        if (!playbackState.isVaultVideo) {
                                            add(
                                                MoreGridAction(
                                                    icon = Icons.Outlined.PictureInPictureAlt,
                                                    label = "PiP",
                                                    testTag = "more_menu_pip",
                                                    onClick = {
                                                        activeSheet = PlayerSheetType.NONE
                                                        sheetFullScreen = false
                                                        onEnterPip()
                                                    }
                                                )
                                            )
                                        }
                                        if ((onDownloadOnlineOption != null || onDownloadOnlineVideo != null) && canDownloadCurrent && downloadableUrl != null) {
                                            add(
                                                MoreGridAction(
                                                    icon = Icons.Outlined.Download,
                                                    label = "Download",
                                                    tint = SyncEmerald,
                                                    testTag = "more_menu_download",
                                                    onClick = {
                                                        downloadSheetTitle = playbackState.title
                                                        returnToMoreMenuFromSheet = true
                                                        activeSheet = PlayerSheetType.ONLINE_DOWNLOAD
                                                    }
                                                )
                                            )
                                        }
                                        if (!brightnessState.isAuto) {
                                            add(
                                                MoreGridAction(
                                                    icon = Icons.Outlined.BrightnessAuto,
                                                    label = "Auto Bright",
                                                    tint = CyberCyan,
                                                    testTag = "more_menu_auto_brightness",
                                                    onClick = {
                                                        setBrightnessAuto()
                                                        activeSheet = PlayerSheetType.NONE
                                                        sheetFullScreen = false
                                                    }
                                                )
                                            )
                                        } else {
                                            add(
                                                MoreGridAction(
                                                    icon = Icons.Outlined.Bedtime,
                                                    label = "Sleep Setup",
                                                    tint = if (sleepGuardState.isEnabled) SyncEmerald else Color.White,
                                                    testTag = "more_menu_sleep_guard",
                                                    onClick = {
                                                        reopenMoreMenuAfterOverlay = true
                                                        activeSheet = PlayerSheetType.NONE
                                                        sheetFullScreen = false
                                                        onOpenSleepGuard()
                                                    }
                                                )
                                            )
                                        }
                                    }

                                    gridActions.chunked(4).forEach { rowItems ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = if (sheetFullScreen) 5.dp else 1.5.dp),
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            rowItems.forEach { action ->
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable(onClick = action.onClick)
                                                        .padding(
                                                            vertical = if (sheetFullScreen) 7.dp else 4.dp,
                                                            horizontal = 1.dp
                                                        )
                                                        .testTag(action.testTag),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(if (sheetFullScreen) 5.dp else 2.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = action.icon,
                                                        contentDescription = action.label,
                                                        tint = action.tint,
                                                        modifier = Modifier.size(if (sheetFullScreen) 23.dp else 18.dp)
                                                    )
                                                    Text(
                                                        text = action.label,
                                                        fontSize = if (sheetFullScreen) 11.sp else 9.sp,
                                                        color = Color.White.copy(alpha = 0.8f),
                                                        textAlign = TextAlign.Center,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            repeat(4 - rowItems.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }

                                PlayerSheetType.VIDEO_LIST -> Unit

                                PlayerSheetType.EQ_SOUND -> {
                                    // Extra Sound Booster (100% - 200%)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (playbackState.volumeBoostPercent > 100) NeonViolet.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                1.dp,
                                                if (playbackState.volumeBoostPercent > 100) CyberCyan.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .testTag("more_menu_sound_boost_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Extra Sound Booster",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "${playbackState.volumeBoostPercent}%",
                                                    fontFamily = MonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    color = CyberCyan,
                                                    fontSize = 14.sp
                                                )
                                            }
                                            Slider(
                                                value = playbackState.volumeBoostPercent.toFloat(),
                                                onValueChange = { onVolumeBoostChange(it.toInt().coerceIn(100, 200)) },
                                                valueRange = 100f..200f,
                                                colors = SliderDefaults.colors(
                                                    thumbColor = CyberCyan,
                                                    activeTrackColor = NeonViolet
                                                ),
                                                modifier = Modifier.testTag("player_sound_boost_slider")
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                listOf(100, 125, 150, 175, 200).forEach { pct ->
                                                    val active = abs(playbackState.volumeBoostPercent - pct) <= 4
                                                    FilterChip(
                                                        selected = active,
                                                        onClick = { onVolumeBoostChange(pct) },
                                                        label = { Text("$pct%", fontSize = 11.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = NeonViolet.copy(alpha = 0.34f),
                                                            selectedLabelColor = CyberCyan
                                                        ),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .testTag("sound_boost_chip_$pct")
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Pro Cinema Equalizer & Bass Boost
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (playbackState.cinemaEqPreset != CinemaEqPreset.NORMAL) NeonViolet.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(
                                                1.dp,
                                                if (playbackState.cinemaEqPreset != CinemaEqPreset.NORMAL) CyberCyan.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                                RoundedCornerShape(14.dp)
                                            )
                                            .testTag("more_menu_cinema_eq_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Pro Cinema Equalizer • ${playbackState.cinemaEqPreset.label}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                CinemaEqPreset.entries.forEach { preset ->
                                                    val active = playbackState.cinemaEqPreset == preset
                                                    FilterChip(
                                                        selected = active,
                                                        onClick = { onSelectCinemaEqPreset(preset) },
                                                        label = { Text(preset.label, fontSize = 11.sp) },
                                                        colors = FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = NeonViolet.copy(alpha = 0.36f),
                                                            selectedLabelColor = CyberCyan
                                                        ),
                                                        modifier = Modifier.testTag("cinema_eq_chip_${preset.name.lowercase()}")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                PlayerSheetType.INFO -> {
                                    val infoRows = buildList {
                                        add("Title" to playbackState.title.ifBlank { "Untitled" })
                                        if (playbackState.folderName.isNotBlank()) add("Folder" to playbackState.folderName)
                                        add("Source" to if (playbackState.isOnline) "Online Stream" else "Device Storage")
                                        val sizeStr = formatFileSize(playbackState.sizeBytes)
                                        if (sizeStr.isNotBlank()) add("File Size" to sizeStr)
                                        add("Duration" to SubtitleSyncEngine.formatTimestamp(playbackState.durationMs))
                                        add("Decoder" to "${playbackState.decoderMode.badge} (${playbackState.decoderMode.label})")
                                        add("Speed" to String.format(Locale.US, "%.2fx", playbackState.playbackSpeed))
                                        add("Quality Cap" to playbackState.streamingQualityCap.shortLabel)
                                        val audioName = playbackState.audioTracks.firstOrNull { it.isSelected }?.label ?: "Default"
                                        add("Audio Track" to audioName)
                                    }
                                    infoRows.forEach { (k, v) ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = k,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = CyberCyan,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(
                                                    text = v,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.End
                                                )
                                            }
                                        }
                                    }
                                }

                                PlayerSheetType.NONE -> Unit
                            }
                        }
                        }
                    }
                }
            }
        }
    }

    // 3-Pause Break Reminder Dialog (animated line-art stick figure drinking water + 1,080+ advice)
    if (showBreakReminderDialog && !isInPipMode) {
        BreakReminderDialog(
            language = prefs.language,
            initialAdviceIndex = breakReminderAdviceIndex,
            onDismiss = { showBreakReminderDialog = false }
        )
    }
}

@Composable
private fun MoreOptionActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayerFirstTimeTutorialOverlay(
    onSkipOrDone: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.86f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {}
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("player_tutorial_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF5111022),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(NeonViolet, CyberCyan)),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header with Skip Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.TouchApp, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(22.dp))
                        Column {
                            Text(
                                text = "Quick Player Guide",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "How to use MS Player like a pro",
                                fontSize = 11.5.sp,
                                color = CyberCyan
                            )
                        }
                    }
                    TextButton(
                        onClick = onSkipOrDone,
                        modifier = Modifier.testTag("player_tutorial_skip")
                    ) {
                        Text(
                            text = "Skip",
                            color = CyberCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TutorialGuideItem(
                        icon = Icons.Filled.BrightnessHigh,
                        tint = Color(0xFFF59E0B),
                        title = "Left Swipe ↑↓ — Brightness",
                        desc = "Slide up or down on the left side to adjust screen brightness smoothly."
                    )
                    TutorialGuideItem(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        tint = CyberCyan,
                        title = "Right Swipe ↑↓ — Volume + 200% Sound Boost",
                        desc = "Slide up on the right side for volume, and keep swiping past 100% for Extra Sound Boost up to 200%!"
                    )
                    TutorialGuideItem(
                        icon = Icons.Filled.FastForward,
                        tint = NeonViolet,
                        title = "Swipe ← → & Double-Tap — Seek / Play-Pause",
                        desc = "Swipe left/right to scrub smoothly. Double-tap left/right for ±10s, or center to Play/Pause."
                    )
                    TutorialGuideItem(
                        icon = Icons.Filled.Speed,
                        tint = SyncEmerald,
                        title = "Press & Hold — 2.0x to 4.0x Speed",
                        desc = "Hold anywhere on the video for instant 2.0x speed, and slide right up to 4.0x. Release to return to normal."
                    )
                    TutorialGuideItem(
                        icon = Icons.Filled.ZoomOutMap,
                        tint = ElectricPurple,
                        title = "Pinch Zoom & Auto-Rotate",
                        desc = "Pinch with two fingers to zoom in/out up to 4.0x. Tilt your phone anytime to auto-rotate full screen."
                    )
                    TutorialGuideItem(
                        icon = Icons.Filled.AutoAwesome,
                        tint = CyberCyan,
                        title = "Top Bar: AI Sub, CC & Corner Menu (⋮)",
                        desc = "Tap AI ✨ for smart AI subtitles, CC for subtitle sync, and ⋮ for 200% Sound Booster, HW/SW Decoder, Sleep Guard & PiP."
                    )
                }

                Button(
                    onClick = onSkipOrDone,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_tutorial_done")
                ) {
                    Text(
                        text = "Got It — Start Watching",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorialGuideItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    desc: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(text = desc, color = Color.White.copy(alpha = 0.78f), fontSize = 11.5.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun AudioOnlyListeningView(
    playbackState: PlaybackState,
    isPureAudioTrack: Boolean = false,
    onBack: () -> Unit,
    onSwitchBackToVideo: () -> Unit,
    onMoveToBackground: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onPreviousVideo: () -> Unit,
    onNextVideo: () -> Unit,
    onOpenSleepGuard: () -> Unit,
    onOpenSpeed: () -> Unit
) {
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    val dur = playbackState.durationMs.coerceAtLeast(1L)
    val displayPos = if (scrubbing) scrubMs else playbackState.positionMs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0A0716), Color(0xFF140D28), Color(0xFF070710))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("video_audio_only_view"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = "Audio Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = CyberCyan
            )
            IconButton(onClick = onOpenSleepGuard) {
                Icon(Icons.Filled.Bedtime, contentDescription = "Sleep Timer", tint = Color.White)
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Glowing Audio Emblem
        Box(
            modifier = Modifier
                .size(164.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(
                    Brush.linearGradient(
                        listOf(NeonViolet.copy(alpha = 0.34f), ElectricPurple.copy(alpha = 0.22f), CyberCyan.copy(alpha = 0.24f))
                    )
                )
                .border(1.5.dp, MsPrimaryGradient, RoundedCornerShape(36.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (playbackState.isPlaying) Icons.Filled.GraphicEq else Icons.Filled.Headphones,
                contentDescription = null,
                tint = CyberCyan,
                modifier = Modifier.size(74.dp)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = playbackState.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Playing audio track • Screen-off & background ready",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.68f),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Switch Back to Video CTA (only shown when playing a video in Audio Mode, hidden for downloaded/audio-only files)
        if (!isPureAudioTrack) {
            Button(
                onClick = onSwitchBackToVideo,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("switch_back_to_video_button")
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Switch Back to Video", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Timeline Scrubber
        Slider(
            value = (displayPos.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
            onValueChange = { frac ->
                scrubbing = true
                scrubMs = (frac * dur).toLong()
            },
            onValueChangeFinished = {
                onSeekTo(scrubMs)
                scrubbing = false
            },
            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(SubtitleSyncEngine.formatTimestamp(displayPos), fontFamily = MonoFontFamily, fontSize = 12.sp, color = Color.White)
            Text(SubtitleSyncEngine.formatTimestamp(playbackState.durationMs), fontFamily = MonoFontFamily, fontSize = 12.sp, color = Color.White.copy(alpha = 0.75f))
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPreviousVideo, enabled = playbackState.hasPreviousInQueue || playbackState.positionMs > 4_000L) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = { onSeekRelative(-10_000L) }) {
                Icon(Icons.Filled.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(NeonViolet, ElectricPurple)))
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = { onSeekRelative(10_000L) }) {
                Icon(Icons.Filled.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            IconButton(onClick = onNextVideo, enabled = playbackState.hasNextInQueue) {
                Icon(
                    Icons.Filled.SkipNext,
                    contentDescription = "Next",
                    tint = if (playbackState.hasNextInQueue) Color.White else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Speed & Minimize to Background row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onOpenSpeed) {
                Icon(Icons.Filled.Speed, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(String.format(Locale.US, "%.2gx", playbackState.playbackSpeed), color = Color.White, fontFamily = MonoFontFamily)
            }
            OutlinedButton(onClick = onMoveToBackground, shape = RoundedCornerShape(12.dp)) {
                Text("Play in Background", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TrackOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) NeonViolet.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (selected) NeonViolet else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                RoundedCornerShape(12.dp)
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (selected) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SleepGuardPlayerLockOverlay(
    state: SleepGuardState,
    onUnlock: () -> Unit,
    onOpenSleepGuard: () -> Unit
) {
    val strings = LocalAppStrings.current
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var isHolding by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (state.dimScreenOnPause) 0.92f else 0.80f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {}
            )
            .testTag("sleep_guard_lock_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xF2100C20),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .border(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(listOf(NeonViolet, CyberCyan)),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(NeonViolet.copy(alpha = 0.35f), ElectricPurple.copy(alpha = 0.25f))))
                        .border(1.5.dp, CyberCyan.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = strings.sleepGuardTitle, tint = CyberCyan, modifier = Modifier.size(34.dp))
                }

                Text(
                    text = strings.sleepGuardPausedBanner,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = strings.sleepGuardTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = CyberCyan,
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1A1432),
                    modifier = Modifier.border(1.dp, NeonViolet.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Bedtime, contentDescription = null, tint = NeonViolet, modifier = Modifier.size(18.dp))
                        Text(
                            text = "${strings.remainingActiveLabel}: ${SleepGuardTimeFormatter.formatHms(state.activeRemainingMs)}",
                            fontFamily = MonoFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }

                if (state.pendingScreenLockRemainingSec > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CyberCyan.copy(alpha = 0.14f),
                        modifier = Modifier
                            .border(1.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .testTag("sleep_guard_lock_countdown_pill")
                    ) {
                        Text(
                            text = "Locking phone screen in ${SleepGuardTimeFormatter.formatLockDelay(state.pendingScreenLockRemainingSec)}...",
                            fontFamily = MonoFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isHolding) NeonViolet.copy(alpha = 0.45f) else Color(0xFF1E173A))
                        .border(1.5.dp, if (isHolding) CyberCyan else NeonViolet, RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isHolding = true
                                    holdProgress = 0f
                                    var unlocked = false
                                    coroutineScope {
                                        val progressJob = launch {
                                            val totalMs = 1500L
                                            val stepMs = 30L
                                            var elapsed = 0L
                                            while (elapsed < totalMs) {
                                                delay(stepMs)
                                                elapsed += stepMs
                                                holdProgress = (elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
                                            }
                                            unlocked = true
                                            onUnlock()
                                        }
                                        tryAwaitRelease()
                                        if (!unlocked) {
                                            progressJob.cancel()
                                            holdProgress = 0f
                                        }
                                        isHolding = false
                                    }
                                }
                            )
                        }
                        .testTag("sleep_guard_hold_unlock_button"),
                    contentAlignment = Alignment.Center
                ) {
                    if (holdProgress > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp)
                                .clip(RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(holdProgress)
                                    .height(52.dp)
                                    .background(Brush.horizontalGradient(listOf(NeonViolet, CyberCyan)))
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.LockOpen, contentDescription = strings.sleepGuardHoldToUnlock, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text(strings.sleepGuardHoldToUnlock, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    }
                }

                TextButton(
                    onClick = onOpenSleepGuard,
                    modifier = Modifier.testTag("sleep_guard_overlay_settings_button")
                ) {
                    Text(strings.sleepGuardTitle, color = Color.White.copy(alpha = 0.72f), fontSize = 12.sp)
                }
            }
        }
    }
}
