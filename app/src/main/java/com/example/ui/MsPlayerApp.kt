package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.LocalVideoScanner
import com.example.data.VideoRecordEntity
import com.example.downloader.DownloadStatus
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsFor
import com.example.notice.RemoteAppNotice
import com.example.player.StreamingQualityCap
import com.example.sleepguard.SleepGuardManager
import com.example.ui.components.AppNoticeDialog
import com.example.ui.components.CastToTvDialog
import com.example.ui.components.ShareMsPlayerDialog
import com.example.ui.components.SleepGuardSheet
import com.example.ui.components.TrashBinDialog
import com.example.ui.components.UtilityTaskProgressOverlay
import com.example.ui.components.WelcomeWaveSplash
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AdminDashboardTab
import com.example.ui.screens.AdminLoginDialog
import com.example.ui.screens.FileTransferScreen
import com.example.ui.screens.GlobalSearchScreen
import com.example.ui.screens.LocalVideosScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.MusicScreen
import com.example.ui.screens.OnlinePlayerScreen
import com.example.ui.screens.PermissionIntroScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SupportScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.VideoEditorScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MsPlayerTheme
import com.example.ui.theme.NeonViolet
import com.example.viewmodel.MsPlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object Routes {
    // 4 Primary Bottom Navigation Tabs
    const val VIDEOS = "videos"
    const val MUSIC = "music"
    const val TRANSFER = "transfer"
    const val MORE = "more"

    // Dedicated Secondary Routes
    const val SEARCH = "global_search"
    const val VAULT = "vault"
    const val ONLINE = "online"
    const val DOWNLOADER = "downloader"
    const val VIDEO_EDITOR = "video_editor"
    const val SETTINGS = "settings"
    const val SUPPORT = "support"
    const val VIDEO_PLAYER = "video_player"
    const val ADMIN_DASHBOARD = "admin_dashboard_hidden"
}

private val PRIMARY_TAB_ROUTES = setOf(Routes.VIDEOS, Routes.MUSIC, Routes.ONLINE, Routes.MORE)

private data class NavTabItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun MsPlayerApp(
    viewModel: MsPlayerViewModel,
    isInPipMode: Boolean,
    pendingExternalUri: Uri?,
    onExternalUriConsumed: () -> Unit,
    onRequestMediaPermissions: () -> Unit,
    onRequestMoreSelectedVideos: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestPip: () -> Unit,
    onActivePlayerRouteChanged: (Boolean) -> Unit,
    onSecureScreenChanged: (Boolean) -> Unit,
    onPipSourceRectChanged: (android.graphics.Rect) -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val currentVideoUri by remember(viewModel) {
        viewModel.playbackState.map { it.currentUri }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.playbackState.value.currentUri)
    val currentVideoTitle by remember(viewModel) {
        viewModel.playbackState.map { it.title }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.playbackState.value.title)
    val isVideoPlaying by remember(viewModel) {
        viewModel.playbackState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.playbackState.value.isPlaying)
    val isVaultVideoPlaying by remember(viewModel) {
        viewModel.playbackState.map { it.isVaultVideo }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.playbackState.value.isVaultVideo)
    val isMusicPlaying by remember(viewModel) {
        viewModel.musicPlaybackState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.musicPlaybackState.value.isPlaying)
    val vaultState by viewModel.vaultState.collectAsStateWithLifecycle()
    val mediaPermission by viewModel.mediaPermissionSnapshot.collectAsStateWithLifecycle()
    val hasStoragePermission by viewModel.hasStoragePermission.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val introDismissedThisSession by viewModel.introDismissedThisSession.collectAsStateWithLifecycle()
    val runtimeVideoPermDenied by viewModel.videoPermissionPermanentlyDenied.collectAsStateWithLifecycle()
    val localVideos by viewModel.sortedLocalVideos.collectAsStateWithLifecycle()
    val videoHomeTab by viewModel.videoHomeTab.collectAsStateWithLifecycle()
    val audioTracks by viewModel.audioTracks.collectAsStateWithLifecycle()
    val musicPlaylists by viewModel.musicPlaylists.collectAsStateWithLifecycle()
    val musicPlaylistTracks by viewModel.musicPlaylistTracks.collectAsStateWithLifecycle()
    val onlineHistory by viewModel.onlineHistory.collectAsStateWithLifecycle()
    val folders by viewModel.folderSummaries.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val isScanningAudio by viewModel.isScanningAudio.collectAsStateWithLifecycle()
    val transferState by viewModel.transferState.collectAsStateWithLifecycle()
    val transferHistory by viewModel.transferHistory.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val downloadedVideos by viewModel.downloadedVideos.collectAsStateWithLifecycle()
    val currentTrackLyrics by viewModel.currentTrackLyrics.collectAsStateWithLifecycle()
    val aiLyricsSyncState by viewModel.aiLyricsSyncState.collectAsStateWithLifecycle()
    val currentTrackVocalProfile by viewModel.currentTrackVocalProfile.collectAsStateWithLifecycle()
    val videoExportState by viewModel.videoExportState.collectAsStateWithLifecycle()
    val editorInitialVideo by viewModel.editorInitialVideo.collectAsStateWithLifecycle()
    val watchHistory by viewModel.history.collectAsStateWithLifecycle()
    val aiSubtitleState by viewModel.aiSubtitleState.collectAsStateWithLifecycle()
    val trashedVideos by viewModel.trashedVideos.collectAsStateWithLifecycle()
    val videoPlaylists by viewModel.videoPlaylists.collectAsStateWithLifecycle()
    val utilityTaskState by viewModel.utilityTaskState.collectAsStateWithLifecycle()
    val tvCastState by viewModel.tvCastState.collectAsStateWithLifecycle()
    val appShareState by viewModel.appShareState.collectAsStateWithLifecycle()
    val appNoticeState by viewModel.appNoticeState.collectAsStateWithLifecycle()
    val noticeApkDownloadState by viewModel.noticeApkDownloadState.collectAsStateWithLifecycle()
    val ownerUpdateControlState by viewModel.ownerUpdateControlState.collectAsStateWithLifecycle()
    val adminSecurityState by viewModel.adminSecurityState.collectAsStateWithLifecycle()
    val adminSharedFiles by viewModel.adminSharedFiles.collectAsStateWithLifecycle()

    var showSleepGuardSheet by remember { mutableStateOf(false) }
    var showTrashBinDialog by remember { mutableStateOf(false) }
    var showCastToTvDialog by remember { mutableStateOf(false) }
    var showShareAppDialog by remember { mutableStateOf(false) }
    var showAdminLoginDialog by remember { mutableStateOf(false) }
    var adminDashboardInitialTab by remember { mutableStateOf(AdminDashboardTab.NOTICE) }
    var pendingExportNotice by remember { mutableStateOf<RemoteAppNotice?>(null) }
    var pickedAdminFileName by remember { mutableStateOf<String?>(null) }
    var pickedAdminFileUri by remember { mutableStateOf<String?>(null) }
    val restoredSnapshotOnEntry = remember {
        if (pendingExternalUri == null) viewModel.getRestoredSessionSnapshot() else null
    }
    var showWelcomeSplash by rememberSaveable {
        mutableStateOf(pendingExternalUri == null && restoredSnapshotOnEntry?.route != Routes.VIDEO_PLAYER)
    }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    var permissionCheckTick by remember { mutableIntStateOf(0) }
    var didRestoreSession by rememberSaveable { mutableStateOf(false) }

    // Automatically check for a Remote Notice (Announcements & Verified Smart Updates) when the app opens
    LaunchedEffect(Unit) {
        viewModel.checkForAppNotice(force = true)
    }

    val hostActivity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, hostActivity) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.onNoticeHostStart()
                }
                Lifecycle.Event.ON_RESUME -> {
                    permissionCheckTick++
                    viewModel.checkForAppNotice(force = false)
                    viewModel.refreshApkInstallPermission()
                    viewModel.refreshAdminSession()
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onNoticeHostStop(hostActivity?.isChangingConfigurations == true)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val isVideoPermissionPermanentlyDenied = remember(
        hostActivity,
        prefs.mediaPermissionDenialCount,
        runtimeVideoPermDenied,
        mediaPermission,
        permissionCheckTick
    ) {
        LocalVideoScanner.isVideoPermissionPermanentlyDenied(
            activity = hostActivity,
            denialCount = prefs.mediaPermissionDenialCount,
            runtimePermanentlyDenied = runtimeVideoPermDenied
        )
    }

    // Show the in-app permission intro whenever media access is not yet granted and not skipped for
    // the current session. Never suppressed by stale DataStore flags, and never shown once granted.
    val showFirstLaunchPermissionIntro = !mediaPermission.hasAnyVideoAccess &&
        !introDismissedThisSession &&
        pendingExternalUri == null

    // Optional Device Admin request launcher for Sleep Guard Device Screen Lock
    val deviceAdminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onDeviceAdminResult()
    }

    // Synchronized .LRC Lyrics import & export launchers (SAF)
    val lrcPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadLrcFromUri(uri)
        }
    }

    val lrcExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { targetUri ->
        if (targetUri != null) {
            viewModel.exportCurrentLyricsToUri(targetUri)
        }
    }

    val noticeJsonExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { targetUri ->
        val noticeToExport = pendingExportNotice
        if (targetUri != null && noticeToExport != null) {
            viewModel.exportNoticeJsonToUri(targetUri, noticeToExport)
        }
        pendingExportNotice = null
    }

    val adminFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pickedAdminFileUri = uri.toString()
            pickedAdminFileName = viewModel.resolveAdminPickedFileName(uri)
        }
    }

    // If media permission is already granted on launch, load videos silently
    LaunchedEffect(mediaPermission.hasAnyVideoAccess) {
        if (mediaPermission.hasAnyVideoAccess) {
            viewModel.refreshDeviceVideos(silent = true)
        }
    }

    // Notification permission launcher (Android 13+)
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(true)
            if (!granted) {
                runCatching { notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    // Optional video picker
    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalVideosAndPlayFirst(uris) { video ->
                viewModel.openVideo(video)
                navController.navigate(Routes.VIDEO_PLAYER)
            }
        }
    }

    // Subtitle file picker (.srt, .ass, .ssa, .vtt)
    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.loadExternalSubtitleUri(uri)
        }
    }

    // Zero-permission Android Photo Picker for Gallery Theme Background
    val galleryThemePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importGalleryThemeBackground(uri)
        }
    }

    fun launchGalleryThemePicker() {
        runCatching {
            galleryThemePickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(pendingExternalUri) {
        if (pendingExternalUri != null) {
            viewModel.openExternalIntentUri(pendingExternalUri) {
                navController.navigate(Routes.VIDEO_PLAYER)
            }
            onExternalUriConsumed()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Routes.VIDEOS
    val isFullScreenRoute = currentRoute == Routes.VIDEO_PLAYER
    val showPrimaryBottomBar = currentRoute in PRIMARY_TAB_ROUTES

    LaunchedEffect(currentRoute) {
        viewModel.saveLastSafeRoute(currentRoute)
        onActivePlayerRouteChanged(currentRoute == Routes.VIDEO_PLAYER)
        if (currentRoute == Routes.MUSIC && hasAudioPermission && audioTracks.isEmpty()) {
            viewModel.refreshDeviceAudio(silent = true)
        }
    }

    LaunchedEffect(Unit) {
        if (!didRestoreSession) {
            didRestoreSession = true
            val snap = restoredSnapshotOnEntry
            if (snap != null && pendingExternalUri == null && currentVideoUri == null) {
                when {
                    snap.route == Routes.VIDEO_PLAYER && snap.playbackUri != null -> {
                        viewModel.restoreSessionPlayback(snap)
                        runCatching { navController.navigate(Routes.VIDEO_PLAYER) { launchSingleTop = true } }
                    }
                    snap.route in setOf(Routes.MUSIC, Routes.ONLINE, Routes.MORE, Routes.TRANSFER, Routes.SETTINGS) -> {
                        runCatching {
                            navController.navigate(snap.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    }
                }
            }
        }
    }

    // Hide Vault screens & private playback from Android Recent Apps & screen capture (FLAG_SECURE)
    LaunchedEffect(currentRoute, isVaultVideoPlaying) {
        val isPrivateSurface = currentRoute == Routes.VAULT ||
            (currentRoute == Routes.VIDEO_PLAYER && isVaultVideoPlaying)
        onSecureScreenChanged(isPrivateSurface)
    }

    val appStrings = remember(prefs.language) { stringsFor(prefs.language) }

    // EXACTLY 4 PRIMARY BOTTOM NAVIGATION TABS: Video, Music, Online, More
    val navTabs = remember(appStrings) {
        listOf(
            NavTabItem(Routes.VIDEOS, appStrings.navVideos, Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
            NavTabItem(Routes.MUSIC, appStrings.navMusic, Icons.Filled.MusicNote, Icons.Outlined.MusicNote),
            NavTabItem(Routes.ONLINE, appStrings.navOnline, Icons.Filled.Language, Icons.Outlined.Language),
            NavTabItem(Routes.MORE, appStrings.navMore, Icons.Filled.GridView, Icons.Outlined.GridView)
        )
    }

    fun safeNavigate(route: String) {
        runCatching {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    fun safePopBackStack() {
        runCatching { navController.popBackStack() }
    }

    fun navigateTab(route: String) {
        runCatching {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    fun launchPlayer(video: VideoRecordEntity) {
        ensureNotificationPermission()
        viewModel.openVideo(video)
        safeNavigate(Routes.VIDEO_PLAYER)
    }

    fun launchDownloadedItem(dl: com.example.data.DownloadedVideoEntity) {
        val isAudio = dl.mimeType.startsWith("audio/", ignoreCase = true) ||
            dl.localUri.substringBefore('?').substringAfterLast('.', "").lowercase() in
            setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma")
        ensureNotificationPermission()
        viewModel.openVideo(
            VideoRecordEntity(
                uri = dl.localUri,
                title = dl.title,
                folderName = if (isAudio) "MS Player Audio" else "MS Player Downloads",
                sizeBytes = dl.sizeBytes,
                mimeType = dl.mimeType
            ),
            startAudioOnly = isAudio
        )
        safeNavigate(Routes.VIDEO_PLAYER)
    }

    // Ask confirmation before exiting MS Player from any top-level primary tab
    BackHandler(
        enabled = !showFirstLaunchPermissionIntro &&
            !showWelcomeSplash &&
            !showSleepGuardSheet &&
            !showExitConfirmDialog &&
            currentRoute in PRIMARY_TAB_ROUTES
    ) {
        showExitConfirmDialog = true
    }

    CompositionLocalProvider(LocalAppStrings provides appStrings) {
        MsPlayerTheme(
            darkTheme = prefs.darkTheme,
            themePreset = prefs.themePreset,
            customMixedColors = prefs.customThemeColors,
            isBengali = prefs.language == AppLanguage.BENGALI
        ) {
            val galleryBgFile = remember(prefs.galleryThemeBgPath) {
                prefs.galleryThemeBgPath?.let { path -> File(path).takeIf { it.exists() } }
            }
            val galleryBgBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = galleryBgFile?.absolutePath) {
                value = if (galleryBgFile != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeFile(galleryBgFile.absolutePath, opts)?.asImageBitmap()
                        }.getOrNull()
                    }
                } else {
                    null
                }
            }
            val hasGalleryBg = galleryBgBitmap != null && !isFullScreenRoute

            Box(modifier = Modifier.fillMaxSize()) {
                if (hasGalleryBg && galleryBgBitmap != null) {
                    Image(
                        bitmap = galleryBgBitmap!!,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                (if (prefs.darkTheme) Color.Black else Color.White)
                                    .copy(alpha = prefs.galleryThemeBgDimAlpha.coerceIn(0.25f, 0.9f))
                            )
                    )
                }

                if (showFirstLaunchPermissionIntro) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        PermissionIntroScreen(
                            mediaPermission = mediaPermission,
                            denialCount = prefs.mediaPermissionDenialCount,
                            isPermanentlyDenied = isVideoPermissionPermanentlyDenied,
                            onRequestPermissions = onRequestMediaPermissions,
                            onOpenSystemSettings = onOpenAppSettings,
                            onContinueWithoutPermission = { viewModel.dismissPermissionIntroForSession() }
                        )
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp)
                        )
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useNavRail = maxWidth >= 680.dp && showPrimaryBottomBar

                        val mainScaffold: @Composable (Modifier) -> Unit = { scaffoldModifier ->
                            Scaffold(
                                modifier = scaffoldModifier,
                                containerColor = if (hasGalleryBg) Color.Transparent else MaterialTheme.colorScheme.background,
                                contentWindowInsets = if (isFullScreenRoute) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing,
                                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                                bottomBar = {
                                    if (showPrimaryBottomBar && !useNavRail) {
                                        Column {
                                            if (currentVideoUri != null && !isVaultVideoPlaying && currentRoute != Routes.MUSIC) {
                                                MiniNowPlayingBar(
                                                    title = currentVideoTitle,
                                                    isPlaying = isVideoPlaying,
                                                    onOpenPlayer = { navController.navigate(Routes.VIDEO_PLAYER) },
                                                    onTogglePlay = { viewModel.togglePlayPause() },
                                                    onClose = { viewModel.stopVideoPlayback() }
                                                )
                                            }
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        windowInsets = WindowInsets.navigationBars
                                    ) {
                                        navTabs.forEach { tab ->
                                            val selected = currentRoute == tab.route
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { navigateTab(tab.route) },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.secondary,
                                                    selectedTextColor = MaterialTheme.colorScheme.secondary,
                                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                                ),
                                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        NavHost(
                            navController = navController,
                            startDestination = Routes.VIDEOS,
                            enterTransition = { fadeIn(tween(140)) },
                            exitTransition = { fadeOut(tween(110)) },
                            popEnterTransition = { fadeIn(tween(140)) },
                            popExitTransition = { fadeOut(tween(110)) },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            // TAB 1: VIDEO
                            composable(Routes.VIDEOS) {
                                LocalVideosScreen(
                                    allLocalVideos = localVideos,
                                    historyVideos = watchHistory,
                                    currentPlayingUri = currentVideoUri,
                                    hasStoragePermission = hasStoragePermission,
                                    mediaPermission = mediaPermission,
                                    isPermissionPermanentlyDenied = isVideoPermissionPermanentlyDenied,
                                    sortOption = sortOption,
                                    isScanning = isScanning,
                                    onOpenGlobalSearch = { safeNavigate(Routes.SEARCH) },
                                    onMoveVideoToVault = { video ->
                                        if (!vaultState.isConfigured) {
                                            uiScope.launch {
                                                snackbarHostState.showSnackbar("Set up Lock Folder security first to move private videos.")
                                            }
                                            safeNavigate(Routes.VAULT)
                                        } else {
                                            viewModel.moveVideosToVault(listOf(video))
                                        }
                                    },
                                    onRequestStoragePermission = onRequestMediaPermissions,
                                    onSelectMoreVideos = onRequestMoreSelectedVideos,
                                    onOpenAppSettings = onOpenAppSettings,
                                    onSortChange = viewModel::setSortOption,
                                    onPickVideosClick = {
                                        runCatching {
                                            pickVideoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                            )
                                        }
                                    },
                                    onPlayVideo = ::launchPlayer,
                                    onBackgroundPlayVideo = { video ->
                                        ensureNotificationPermission()
                                        viewModel.openVideo(video, startAudioOnly = true)
                                        safeNavigate(Routes.VIDEO_PLAYER)
                                    },
                                    onMutePlayVideo = { video ->
                                        ensureNotificationPermission()
                                        viewModel.openVideo(video, startMuted = true)
                                        safeNavigate(Routes.VIDEO_PLAYER)
                                    },
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onEditVideo = { video ->
                                        viewModel.selectVideoForEditor(video)
                                        safeNavigate(Routes.VIDEO_EDITOR)
                                    },
                                    onDeleteOriginalVideo = viewModel::requestDeleteOriginalVideo,
                                    onDeleteMultipleVideos = viewModel::requestDeleteMultipleVideos,
                                    onMoveVideoToTrash = viewModel::moveVideoToTrash,
                                    onMoveMultipleVideosToTrash = viewModel::moveMultipleVideosToTrash,
                                    onRemoveFromRecent = viewModel::removeFromRecentHistory,
                                    onRemoveMultipleFromRecent = viewModel::removeMultipleFromRecentHistory,
                                    onClearAllRecent = viewModel::clearWatchHistory,
                                    trashedCount = trashedVideos.size,
                                    onOpenTrashBin = { showTrashBinDialog = true },
                                    videoPlaylists = videoPlaylists,
                                    onCreateVideoPlaylist = viewModel::createVideoPlaylist,
                                    onDeleteVideoPlaylist = viewModel::deleteVideoPlaylist,
                                    onAddVideoToPlaylist = viewModel::addVideoToPlaylist,
                                    onRemoveVideoFromPlaylist = viewModel::removeVideoFromPlaylist,
                                    onConvertVideoToMp3 = viewModel::convertVideoToMp3,
                                    onOpenFileTransfer = { safeNavigate(Routes.TRANSFER) },
                                    onRenameVideo = viewModel::renameVideo,
                                    onSaveMoreSpace = viewModel::compressVideoToSaveSpace,
                                    onInspectVideoInfo = viewModel::inspectVideoInfo,
                                    onShareVideo = viewModel::shareVideo,
                                    onCastVideoToTv = { video ->
                                        viewModel.startCastToTvForVideo(video)
                                        showCastToTvDialog = true
                                    },
                                    videoDisplayMode = prefs.videoDisplayMode,
                                    onVideoDisplayModeChange = viewModel::setVideoDisplayMode,
                                    onPlaySelectedVideos = { selected ->
                                        ensureNotificationPermission()
                                        viewModel.playVideoQueue(selected) {
                                            safeNavigate(Routes.VIDEO_PLAYER)
                                        }
                                    },
                                    onMoveSelectedToVault = { selected ->
                                        if (!vaultState.isConfigured) {
                                            uiScope.launch {
                                                snackbarHostState.showSnackbar("Set up Lock Folder security first to move private videos.")
                                            }
                                            safeNavigate(Routes.VAULT)
                                        } else {
                                            viewModel.moveVideosToVault(selected)
                                        }
                                    },
                                    onConvertSelectedToMp3 = viewModel::convertMultipleVideosToMp3,
                                    onAddSelectedToPlaylist = viewModel::addVideosToPlaylist,
                                    onCreatePlaylistWithVideos = viewModel::createVideoPlaylistWithVideos,
                                    onToggleFavoriteSelected = viewModel::toggleFavoriteVideos,
                                    onShareSelectedVideos = viewModel::shareMultipleVideos,
                                    selectedTab = videoHomeTab,
                                    onSelectedTabChange = viewModel::setVideoHomeTab,
                                    alreadySorted = true
                                )
                            }

                            // TAB 2: MUSIC
                            composable(Routes.MUSIC) {
                                val musicPlaybackState by viewModel.musicPlaybackState.collectAsStateWithLifecycle()
                                MusicScreen(
                                    tracks = audioTracks,
                                    playlists = musicPlaylists,
                                    playlistTracks = musicPlaylistTracks,
                                    playbackState = musicPlaybackState,
                                    currentTrackLyrics = currentTrackLyrics,
                                    aiLyricsSyncState = aiLyricsSyncState,
                                    currentTrackVocalProfile = currentTrackVocalProfile,
                                    hasAudioPermission = hasAudioPermission,
                                    isScanningAudio = isScanningAudio,
                                    onOpenGlobalSearch = { navController.navigate(Routes.SEARCH) },
                                    onRequestAudioPermission = onRequestAudioPermission,
                                    onPlayQueue = { list, idx ->
                                        ensureNotificationPermission()
                                        viewModel.playMusicTrack(list, idx)
                                    },
                                    onTogglePlayPause = viewModel::toggleMusicPlayPause,
                                    onNextTrack = viewModel::playNextMusicTrack,
                                    onPreviousTrack = viewModel::playPreviousMusicTrack,
                                    onSeekTo = viewModel::seekMusicTo,
                                    onToggleShuffle = viewModel::toggleMusicShuffle,
                                    onCycleRepeat = viewModel::cycleMusicRepeat,
                                    onStartAudioSleepTimer = viewModel::startAudioSleepTimer,
                                    onStartAudioSleepEndOfTrack = viewModel::startAudioSleepEndOfTrack,
                                    onCancelAudioSleepTimer = viewModel::cancelAudioSleepTimer,
                                    onCreatePlaylist = viewModel::createMusicPlaylist,
                                    onDeletePlaylist = viewModel::deleteMusicPlaylist,
                                    onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                                    onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                                    onDeleteAudioTrack = viewModel::requestDeleteAudioTrack,
                                    onPickLrcFile = {
                                        runCatching { lrcPickerLauncher.launch(arrayOf("*/*")) }
                                    },
                                    onPasteLyricsText = viewModel::pasteLyricsText,
                                    onAiSyncLyrics = viewModel::aiSyncCurrentTrackLyrics,
                                    onAiAnchorLyricLine = viewModel::aiAnchorLyricLineNow,
                                    onStampLyricLine = viewModel::stampLyricLineNow,
                                    onSaveLyricsLines = viewModel::saveEditedLyrics,
                                    onShiftLyricsTiming = viewModel::shiftCurrentLyricsTiming,
                                    onSetLyricsStartSecond = viewModel::setLyricsStartSecond,
                                    onExportLrcFile = {
                                        val base = (musicPlaybackState.currentTrack?.title ?: "lyrics")
                                            .substringBeforeLast('.')
                                            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                                            .ifBlank { "lyrics" }
                                        runCatching { lrcExportLauncher.launch("$base.lrc") }
                                    },
                                    audioPlayerTheme = prefs.audioPlayerTheme,
                                    onSelectAudioPlayerTheme = viewModel::setAudioPlayerTheme,
                                    onClearLyrics = viewModel::clearCurrentTrackLyrics
                                )
                            }

                            // SECONDARY: FILE TRANSFER (SHAREit-Style, opened from More)
                            composable(Routes.TRANSFER) {
                                FileTransferScreen(
                                    transferState = transferState,
                                    transferManager = viewModel.transferManager,
                                    transferHistory = transferHistory,
                                    localVideos = localVideos,
                                    audioTracks = audioTracks,
                                    downloadedVideos = downloadedVideos,
                                    onBack = { safePopBackStack() },
                                    onOpenGlobalSearch = { navController.navigate(Routes.SEARCH) },
                                    onClearHistory = viewModel::clearTransferHistory
                                )
                            }

                            // TAB 4: MORE
                            composable(Routes.MORE) {
                                MoreScreen(
                                    currentTheme = prefs.themePreset,
                                    customThemeColors = prefs.customThemeColors,
                                    hasGalleryThemeBg = !prefs.galleryThemeBgPath.isNullOrBlank(),
                                    vaultVideoCount = maxOf(vaultState.items.size, vaultState.storedItemCount),
                                    trashedVideoCount = trashedVideos.size,
                                    onOpenGlobalSearch = { navController.navigate(Routes.SEARCH) },
                                    onOpenVault = { navController.navigate(Routes.VAULT) },
                                    onOpenTrashBin = { showTrashBinDialog = true },
                                    onSelectTheme = viewModel::setThemePreset,
                                    onCustomThemeColorsChange = viewModel::setCustomThemeColors,
                                    onPickGalleryThemeBg = ::launchGalleryThemePicker,
                                    onClearGalleryThemeBg = viewModel::clearGalleryThemeBackground,
                                    onOpenFileTransfer = { safeNavigate(Routes.TRANSFER) },
                                    onOpenVideoEditor = {
                                        viewModel.selectVideoForEditor(null)
                                        safeNavigate(Routes.VIDEO_EDITOR)
                                    },
                                    onOpenSettings = { safeNavigate(Routes.SETTINGS) },
                                    onOpenSupport = { safeNavigate(Routes.SUPPORT) },
                                    isCastingToTv = tvCastState.isServerRunning || tvCastState.connectedDevice != null,
                                    onOpenCastToTv = {
                                        viewModel.startCastToTvCurrentPlayback()
                                        showCastToTvDialog = true
                                    },
                                    onOpenShareApp = { showShareAppDialog = true },
                                    onRequestExitApp = { showExitConfirmDialog = true }
                                )
                            }

                            // GLOBAL SEARCH
                            composable(Routes.SEARCH) {
                                GlobalSearchScreen(
                                    localVideos = localVideos,
                                    folders = folders,
                                    audioTracks = audioTracks,
                                    downloadedVideos = downloadedVideos,
                                    onBack = { navController.popBackStack() },
                                    onPlayVideo = ::launchPlayer,
                                    onToggleFavoriteVideo = viewModel::toggleFavorite,
                                    onPlayAudioTrack = { list, idx ->
                                        viewModel.playMusicTrack(list, idx)
                                        navigateTab(Routes.MUSIC)
                                    },
                                    onPlayDownloadedVideo = ::launchDownloadedItem,
                                    onSubmitAdminTrigger = { rawQuery ->
                                        if (viewModel.matchesAdminSearchTrigger(rawQuery)) {
                                            if (viewModel.refreshAdminSession()) {
                                                adminDashboardInitialTab = AdminDashboardTab.NOTICE
                                                safeNavigate(Routes.ADMIN_DASHBOARD)
                                            } else {
                                                showAdminLoginDialog = true
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                )
                            }

                            // PRIVATE VAULT / LOCK FOLDER
                            composable(Routes.VAULT) {
                                VaultScreen(
                                    vaultState = vaultState,
                                    vaultManager = viewModel.vaultManager,
                                    deviceLocalVideos = localVideos,
                                    onSetupVault = viewModel::setupVaultLock,
                                    onAuthenticate = viewModel::authenticateVault,
                                    onChangeVaultLock = viewModel::changeVaultLock,
                                    onToggleFingerprint = viewModel::setVaultFingerprintEnabled,
                                    onLockNow = viewModel::lockVaultSession,
                                    onResetVaultConfirmed = viewModel::resetVaultCompletely,
                                    onPlayVaultVideo = { item ->
                                        viewModel.openVaultVideo(item)
                                        navController.navigate(Routes.VIDEO_PLAYER)
                                    },
                                    onMoveLocalVideosIntoVault = viewModel::moveVideosToVault,
                                    onCancelVaultOperation = viewModel::cancelVaultMove,
                                    onRestoreVaultItems = viewModel::restoreVaultItems,
                                    onDeleteVaultItems = viewModel::deleteVaultItemsPermanently,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            // TAB 3: ONLINE STREAMING + INLINE 6X TURBO VIDEO DOWNLOADER
                            composable(Routes.ONLINE) {
                                OnlinePlayerScreen(
                                    onlineHistory = onlineHistory,
                                    activeDownloads = activeDownloads,
                                    downloadedVideos = downloadedVideos,
                                    onBack = null,
                                    onPlayUrl = { url, title, referer ->
                                        ensureNotificationPermission()
                                        viewModel.openOnlineUrl(url, title, referer) {
                                            safeNavigate(Routes.VIDEO_PLAYER)
                                        }
                                    },
                                    onDownloadUrl = { url, title, referer, qualityLabel, targetTranscodeHeight, isAudioOnly ->
                                        ensureNotificationPermission()
                                        viewModel.startVideoDownload(
                                            rawUrl = url,
                                            title = title,
                                            referer = referer,
                                            qualityLabel = qualityLabel,
                                            targetTranscodeHeight = targetTranscodeHeight,
                                            isAudioOnly = isAudioOnly
                                        )
                                    },
                                    onProbeDownloadQualities = viewModel::probeDownloadQualities,
                                    onPauseDownload = viewModel::pauseVideoDownload,
                                    onResumeDownload = viewModel::resumeVideoDownload,
                                    onCancelDownload = viewModel::cancelVideoDownload,
                                    onDismissDownload = viewModel::dismissVideoDownload,
                                    onPlayDownloadedVideo = ::launchDownloadedItem,
                                    onMoveDownloadedToVault = { dl ->
                                        if (!vaultState.isConfigured) {
                                            uiScope.launch {
                                                snackbarHostState.showSnackbar("Set up Lock Folder security first to move private videos.")
                                            }
                                            safeNavigate(Routes.VAULT)
                                        } else {
                                            viewModel.moveVideosToVault(
                                                listOf(
                                                    VideoRecordEntity(
                                                        uri = dl.localUri,
                                                        title = dl.title,
                                                        folderName = "MS Player Downloads",
                                                        sizeBytes = dl.sizeBytes,
                                                        mimeType = dl.mimeType
                                                    )
                                                )
                                            )
                                        }
                                    },
                                    onDeleteDownloadedRecord = viewModel::removeDownloadedFromList,
                                    onPlayRecord = ::launchPlayer,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onDeleteRecord = { viewModel.removeOnlineLinkOnly(it.uri) },
                                    onDeleteMultipleRecords = { list -> viewModel.removeMultipleOnlineLinks(list.map { it.uri }) },
                                    streamingQualityCap = StreamingQualityCap.fromName(prefs.streamingQualityCapName),
                                    onStreamingQualityCapChange = viewModel::setStreamingQualityCap
                                )
                            }

                            // NATIVE VIDEO EDITOR (Media3 Transformer)
                            composable(Routes.VIDEO_EDITOR) {
                                VideoEditorScreen(
                                    localVideos = localVideos,
                                    initialVideo = editorInitialVideo,
                                    exportState = videoExportState,
                                    onBack = { navController.popBackStack() },
                                    onStartExport = viewModel::startVideoExport,
                                    onCancelExport = viewModel::cancelVideoExport,
                                    onResetExportState = viewModel::resetVideoExportState,
                                    onPlayExportedVideo = { uri, title ->
                                        launchPlayer(
                                            VideoRecordEntity(
                                                uri = uri,
                                                title = title,
                                                folderName = "MS Player Edited"
                                            )
                                        )
                                    }
                                )
                            }

                            // MINIMALIST DEVELOPER SUPPORT (4 clickable logos ONLY)
                            composable(Routes.SUPPORT) {
                                SupportScreen(
                                    onBack = { navController.popBackStack() },
                                    onShowMessage = { msg -> uiScope.launch { snackbarHostState.showSnackbar(msg) } }
                                )
                            }

                            // CATEGORIZED SETTINGS
                            composable(Routes.SETTINGS) {
                                val sleepGuardState by viewModel.sleepGuardState.collectAsStateWithLifecycle()
                                SettingsScreen(
                                    prefs = prefs,
                                    sleepGuardState = sleepGuardState,
                                    onBack = { navController.popBackStack() },
                                    onOpenSleepGuard = { showSleepGuardSheet = true },
                                    onOpenVault = { navController.navigate(Routes.VAULT) },
                                    onOpenSupport = { navController.navigate(Routes.SUPPORT) },
                                    onThemePresetChange = viewModel::setThemePreset,
                                    onCustomThemeColorsChange = viewModel::setCustomThemeColors,
                                    onPickGalleryThemeBg = ::launchGalleryThemePicker,
                                    onClearGalleryThemeBg = viewModel::clearGalleryThemeBackground,
                                    onGalleryThemeBgDimChange = viewModel::setGalleryThemeBgDimAlpha,
                                    onDarkThemeChange = viewModel::setDarkTheme,
                                    onLanguageChange = viewModel::setLanguage,
                                    onAiSubtitleLanguageChange = viewModel::setAiSubtitleLanguage,
                                    onSubtitleFontSizeChange = viewModel::setSubtitleFontSize,
                                    onSubtitleTextColorChange = viewModel::setSubtitleTextColor,
                                    onSubtitleBgOpacityChange = viewModel::setSubtitleBgOpacity,
                                    onSubtitleBottomPaddingChange = viewModel::setSubtitleBottomPadding,
                                    onDefaultSpeedChange = viewModel::setDefaultSpeed,
                                    onBackgroundPlayChange = viewModel::setBackgroundPlayback,
                                    onAutoPipChange = viewModel::setAutoPip,
                                    onBrightnessGestureChange = viewModel::setBrightnessGesture,
                                    onVolumeGestureChange = viewModel::setVolumeGesture,
                                    onPinchZoomGestureChange = viewModel::setPinchZoomGesture,
                                    onTwoFingerSpeedGestureChange = viewModel::setTwoFingerSpeedGesture,
                                    onSwipeSeekGestureChange = viewModel::setSwipeSeekGesture,
                                    onDoubleTapPlayPauseChange = viewModel::setDoubleTapPlayPauseGesture,
                                    onDoubleTapSeekChange = viewModel::setDoubleTapSeekSeconds,
                                    onPrivateModeChange = viewModel::setPrivateMode,
                                    onClearHistory = viewModel::clearWatchHistory,
                                    isAdminAuthenticated = adminSecurityState.isAuthenticated,
                                    onOpenAdminFileShare = {
                                        if (viewModel.refreshAdminSession()) {
                                            adminDashboardInitialTab = AdminDashboardTab.FILE_SHARE
                                            safeNavigate(Routes.ADMIN_DASHBOARD)
                                        }
                                    },
                                    appNoticeState = appNoticeState,
                                    onCheckForUpdates = viewModel::checkForUpdateFromSettings
                                )
                            }

                            // HIDDEN ADMIN DASHBOARD (accessible ONLY via Search trigger + manual PIN verification)
                            composable(Routes.ADMIN_DASHBOARD) {
                                AdminDashboardScreen(
                                    initialTab = adminDashboardInitialTab,
                                    securityState = adminSecurityState,
                                    noticeState = appNoticeState,
                                    apkDownloadState = noticeApkDownloadState,
                                    sharedFiles = adminSharedFiles,
                                    pickedFileName = pickedAdminFileName,
                                    pickedFileUri = pickedAdminFileUri,
                                    onClearPickedFile = {
                                        pickedAdminFileName = null
                                        pickedAdminFileUri = null
                                    },
                                    onBack = {
                                        viewModel.onAdminDashboardExited()
                                        safePopBackStack()
                                    },
                                    onLogout = viewModel::logoutAdmin,
                                    onTouchSession = viewModel::touchAdminSession,
                                    onToggleNoticeTestMode = viewModel::setNoticeTestModeEnabled,
                                    onResetNoticeHistory = viewModel::resetNoticeLocalHistory,
                                    onSaveNoticeDraft = viewModel::saveAdminNoticeDraft,
                                    onToggleDraftEnabled = viewModel::toggleAdminNoticeDraftEnabled,
                                    onDeleteDraft = viewModel::deleteAdminNoticeDraft,
                                    onCopyNoticeJson = viewModel::copyAdminNoticeJson,
                                    onExportNoticeJson = { notice ->
                                        pendingExportNotice = notice
                                        runCatching { noticeJsonExportLauncher.launch("notice.json") }
                                    },
                                    onOpenGoogleDrive = viewModel::openGoogleDriveNoticeFile,
                                    onRefreshLiveNotice = { viewModel.checkForAppNotice(force = true) },
                                    onStartApkUpdateDownload = viewModel::startNoticeApkUpdateDownload,
                                    onCancelApkUpdateDownload = viewModel::cancelNoticeApkUpdateDownload,
                                    onRetryApkUpdateDownload = viewModel::retryNoticeApkUpdateDownload,
                                    onInstallApkUpdate = viewModel::installVerifiedNoticeApk,
                                    onOpenInstallPermissionSettings = viewModel::openApkInstallPermissionSettings,
                                    onPickAdminFile = {
                                        runCatching { adminFilePickerLauncher.launch(arrayOf("*/*")) }
                                    },
                                    onSaveAdminFileItem = viewModel::saveAdminSharedFile,
                                    onDeleteAdminFileItem = viewModel::deleteAdminSharedFile,
                                    onCopyAdminFileLink = viewModel::copyAdminSharedFileLink,
                                    onShareAdminFileItem = viewModel::shareAdminSharedFile,
                                    onUpdateKeyword = viewModel::updateAdminSearchKeyword,
                                    onUpdatePassword = viewModel::updateAdminPassword,
                                    onUpdateSessionTimeout = viewModel::updateAdminSessionTimeout,
                                    ownerUpdateControlState = ownerUpdateControlState,
                                    onValidateAdminUpdateRelease = viewModel::validateAdminUpdateRelease,
                                    onBuildAndSaveOwnerUpdateRelease = viewModel::buildAndSaveOwnerUpdateRelease,
                                    onSetOwnerUpdatePublishStatus = viewModel::setOwnerUpdatePublishStatus,
                                    onImportOwnerPatchHistoryJson = viewModel::importOwnerPatchHistoryJson,
                                    onDownloadFullApkFallback = viewModel::startFullApkFallbackDownload,
                                    appShareState = appShareState,
                                    onSaveAppShareLink = viewModel::saveCustomShareLink,
                                    onClearAppShareLink = viewModel::resetShareLinkToDefault
                                )
                            }

                            // FULLSCREEN VIDEO PLAYER
                            composable(Routes.VIDEO_PLAYER) {
                                val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
                                val sleepGuardState by viewModel.sleepGuardState.collectAsStateWithLifecycle()
                                val isCurrentFavorite by viewModel.currentVideoIsFavorite.collectAsStateWithLifecycle()
                                VideoPlayerScreen(
                                    playbackState = playbackState,
                                    sleepGuardState = sleepGuardState,
                                    prefs = prefs,
                                    isInPipMode = isInPipMode,
                                    onBack = { safePopBackStack() },
                                    onOpenSleepGuard = { showSleepGuardSheet = true },
                                    onUnlockSleepGuard = viewModel::unlockSleepGuardLock,
                                    onPersistProgress = viewModel::persistCurrentPlaybackProgress,
                                    onRetryPlayback = viewModel::retryPlayback,
                                    onPickSubtitleFile = {
                                        runCatching { subtitlePickerLauncher.launch(arrayOf("*/*")) }
                                    },
                                    onDownloadOnlineVideo = { url, title ->
                                        ensureNotificationPermission()
                                        viewModel.startVideoDownload(url, title)
                                    },
                                    onEnterPip = onRequestPip,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onNextVideo = { viewModel.playNextVideo() },
                                    onPreviousVideo = { viewModel.playPreviousVideo() },
                                    onToggleAudioOnlyMode = { enabled ->
                                        if (enabled) ensureNotificationPermission()
                                        viewModel.setAudioOnlyMode(enabled)
                                    },
                                    onSeekTo = viewModel::seekTo,
                                    onSeekRelative = viewModel::seekRelative,
                                    onSpeedChange = viewModel::setPlaybackSpeed,
                                    onCycleAspectRatio = { viewModel.cycleAspectRatio() },
                                    onSelectAudioTrack = viewModel::selectAudioTrack,
                                    onSelectEmbeddedSubtitle = viewModel::selectEmbeddedSubtitle,
                                    onSelectExternalSubtitle = viewModel::selectLoadedExternalSubtitle,
                                    onDisableSubtitles = viewModel::disableSubtitles,
                                    onTapSyncSubtitle = viewModel::tapSyncSubtitle,
                                    onSetSubtitleOffset = viewModel::setSubtitleOffset,
                                    onRevertSubtitleOffset = viewModel::revertSubtitleOffsetSilently,
                                    onAdjustSubtitleOffset = viewModel::adjustSubtitleOffset,
                                    onUndoSubtitleOffset = { viewModel.undoSubtitleOffset(persist = true) },
                                    onSaveSubtitleSync = viewModel::saveCurrentSubtitleSync,
                                    onResetSubtitleOffset = viewModel::resetSubtitleOffset,
                                    aiSubtitleState = aiSubtitleState,
                                    onToggleAiSubtitles = viewModel::toggleAiSubtitles,
                                    onSelectAiSubtitleLanguage = viewModel::setAiSubtitleLanguage,
                                    onSelectAiSubtitleMode = viewModel::setAiSubtitleMode,
                                    onToggleSoftwareDecoder = viewModel::toggleSoftwareDecoder,
                                    onVolumeBoostChange = viewModel::setVolumeBoostPercent,
                                    onToggleMute = viewModel::setMuted,
                                    onDismissPlayerTutorial = viewModel::markPlayerTutorialSeen,
                                    isCastingToTv = tvCastState.isServerRunning || tvCastState.connectedDevice != null,
                                    onOpenCastToTv = {
                                        viewModel.startCastToTvCurrentPlayback()
                                        showCastToTvDialog = true
                                    },
                                    isExternalOverlayOpen = showCastToTvDialog || showSleepGuardSheet,
                                    onSelectCinemaEqPreset = viewModel::setCinemaEqPreset,
                                    onSelectVideoQuality = viewModel::selectVideoQuality,
                                    onProbeDownloadQualities = viewModel::probeDownloadQualities,
                                    onDownloadOnlineOption = { url, title, referer, qualityLabel, targetTranscodeHeight, isAudioOnly ->
                                        ensureNotificationPermission()
                                        viewModel.startVideoDownload(
                                            rawUrl = url,
                                            title = title,
                                            referer = referer,
                                            qualityLabel = qualityLabel,
                                            targetTranscodeHeight = targetTranscodeHeight,
                                            isAudioOnly = isAudioOnly
                                        )
                                    },
                                    isFavorite = isCurrentFavorite,
                                    onToggleFavorite = viewModel::toggleCurrentVideoFavorite,
                                    onShareVideo = viewModel::shareCurrentVideo,
                                    onPlayQueueItem = viewModel::playQueueItemAt,
                                    onSetRepeatMode = viewModel::setRepeatMode,
                                    onToggleShuffleMode = viewModel::toggleShuffleMode,
                                    onQuickSetSleepTimer = viewModel::quickSetSleepGuardTimer,
                                    onStreamingQualityCapChange = viewModel::setStreamingQualityCap,
                                    onPipSourceRectChanged = onPipSourceRectChanged
                                )
                            }
                        }
                    }
                }

                if (useNavRail) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            navTabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                        mainScaffold(Modifier.weight(1f))
                    }
                } else {
                    mainScaffold(Modifier.fillMaxSize())
                }

                // Smart Auto Pause & Sleep Guard Control Sheet
                if (showSleepGuardSheet) {
                    val sleepGuardState by viewModel.sleepGuardState.collectAsStateWithLifecycle()
                    SleepGuardSheet(
                        state = sleepGuardState,
                        onDismiss = { showSleepGuardSheet = false },
                        onSelectActiveHours = { hours ->
                            viewModel.updateSleepGuardConfig(activeDurationHours = hours)
                        },
                        onSelectIntervalMinutes = { mins ->
                            viewModel.updateSleepGuardConfig(intervalMinutes = mins)
                        },
                        onToggleAutoLockPlayer = { enabled ->
                            viewModel.updateSleepGuardConfig(autoLockPlayerOnPause = enabled)
                        },
                        onToggleDimScreen = { enabled ->
                            viewModel.updateSleepGuardConfig(dimScreenOnPause = enabled)
                        },
                        onToggleDeviceScreenLock = { enabled ->
                            viewModel.updateSleepGuardConfig(lockDeviceScreenOnPause = enabled)
                        },
                        onSelectScreenLockDelaySeconds = { delaySec ->
                            viewModel.updateSleepGuardConfig(screenLockDelaySeconds = delaySec)
                        },
                        onRequestDeviceAdmin = {
                            runCatching {
                                deviceAdminLauncher.launch(SleepGuardManager.buildDeviceAdminRequestIntent(context))
                            }.onFailure {
                                runCatching {
                                    context.startActivity(SleepGuardManager.buildSecuritySettingsFallbackIntent())
                                }
                            }
                        },
                        onTestLockScreen = viewModel::testSleepGuardScreenLock,
                        onOpenBatteryOptimization = {
                            runCatching {
                                context.startActivity(SleepGuardManager.buildBatteryOptimizationSettingsIntent())
                            }
                        },
                        onStart = {
                            ensureNotificationPermission()
                            viewModel.startSleepGuard()
                        },
                        onStop = viewModel::stopSleepGuard,
                        onPauseTimer = viewModel::pauseSleepGuardTimer,
                        onResumeTimer = viewModel::resumeSleepGuardTimer
                    )
                }

                // Global Live Lock Folder Encryption / Move Progress Dialog (visible from ALL screens)
                val vaultProgress = vaultState.operationProgress
                if (vaultProgress.isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.68f))
                            .clickable(enabled = false) {},
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = Color(0xFF141126),
                            modifier = Modifier
                                .fillMaxWidth(0.86f)
                                .border(1.2.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                                .testTag("global_vault_progress_dialog")
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(CircleShape)
                                        .background(NeonViolet.copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = CyberCyan,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Text(
                                    text = "Lock Folder",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = vaultProgress.stageLabel.ifBlank { "Securing video..." },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (vaultProgress.progressFraction >= 0f) {
                                    val pct = (vaultProgress.progressFraction * 100f).toInt().coerceIn(0, 100)
                                    LinearProgressIndicator(
                                        progress = { vaultProgress.progressFraction.coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(CircleShape),
                                        color = CyberCyan,
                                        trackColor = Color.White.copy(alpha = 0.16f)
                                    )
                                    val progressLabel = if (vaultProgress.totalCount > 1) {
                                        "$pct%  •  File ${vaultProgress.currentIndex} of ${vaultProgress.totalCount}"
                                    } else {
                                        "$pct%"
                                    }
                                    Text(
                                        text = progressLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = CyberCyan
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        color = CyberCyan,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                if (vaultProgress.canCancel) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    OutlinedButton(
                                        onClick = { viewModel.cancelVaultMove() },
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = AlertCrimson
                                        ),
                                        border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.8f)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("vault_move_cancel_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Cancel Lock Folder move",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Cancel Move",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
                }

                // Trash File / Recycle Bin Dialog
                if (showTrashBinDialog) {
                    TrashBinDialog(
                        trashedVideos = trashedVideos,
                        onDismiss = { showTrashBinDialog = false },
                        onRestore = viewModel::restoreTrashedVideo,
                        onDeletePermanently = viewModel::deleteTrashedVideoPermanently,
                        onEmptyTrash = viewModel::emptyTrash
                    )
                }

                // Live Convert to MP3 / Save More Space Progress Overlay
                UtilityTaskProgressOverlay(
                    state = utilityTaskState,
                    onCancel = viewModel::cancelUtilityTask,
                    onDismiss = viewModel::resetUtilityTaskState,
                    onMoveSourceToTrash = viewModel::moveVideoToTrash
                )

                // Cast to TV Dialog (DLNA/UPnP + Smart TV Browser QR + Wireless Display)
                if (showCastToTvDialog) {
                    CastToTvDialog(
                        castState = tvCastState,
                        onDismiss = { showCastToTvDialog = false },
                        onRefreshDevices = viewModel::refreshCastDevices,
                        onCastToDevice = viewModel::castToDlnaDevice,
                        onRemotePlay = viewModel::castRemotePlay,
                        onRemotePause = viewModel::castRemotePause,
                        onStopCasting = viewModel::stopCastingToTv,
                        onOpenAndroidCastSettings = viewModel::openAndroidCastSettings
                    )
                }

                // Share MS Player App Dialog (Direct APK + Admin-Controlled Link + Zero-MB Offline Wi-Fi QR)
                if (showShareAppDialog) {
                    ShareMsPlayerDialog(
                        shareState = appShareState,
                        onDismiss = { showShareAppDialog = false },
                        onShareApkFile = viewModel::shareMsPlayerApk,
                        onShareLink = { viewModel.shareMsPlayerLink() },
                        onCopyLink = viewModel::copyMsPlayerLink,
                        onToggleOfflineServer = viewModel::toggleOfflineApkShareServer
                    )
                }

                // Hidden Admin Login Dialog (shown ONLY after exact keyword + manual Search submit)
                if (showAdminLoginDialog) {
                    AdminLoginDialog(
                        securityState = adminSecurityState,
                        onDismiss = { showAdminLoginDialog = false },
                        onSetupPassword = viewModel::setupAdminPassword,
                        onVerifyLogin = viewModel::verifyAdminLogin,
                        onAuthenticated = {
                            showAdminLoginDialog = false
                            adminDashboardInitialTab = AdminDashboardTab.NOTICE
                            safeNavigate(Routes.ADMIN_DASHBOARD)
                        }
                    )
                }

                // Remote Google Drive Notice Dialog — shown per repeat/acknowledge/update rules,
                // and NEVER interrupts active video or music/audio playback
                val pendingNotice = appNoticeState.pendingNotice
                if (pendingNotice != null &&
                    !showWelcomeSplash &&
                    !showFirstLaunchPermissionIntro &&
                    !isInPipMode &&
                    !showAdminLoginDialog &&
                    currentRoute != Routes.ADMIN_DASHBOARD &&
                    currentRoute != Routes.VIDEO_PLAYER &&
                    !isVideoPlaying &&
                    !isMusicPlaying
                ) {
                    AppNoticeDialog(
                        notice = pendingNotice,
                        apkDownloadState = noticeApkDownloadState,
                        onTemporaryDismiss = { viewModel.dismissAppNoticeTemporarily(pendingNotice.noticeId) },
                        onAcknowledge = { viewModel.acknowledgeAppNotice(pendingNotice.noticeId) },
                        onStartApkDownload = {
                            val url = pendingNotice.downloadUrl.orEmpty()
                            if (url.isNotBlank()) {
                                viewModel.startSmartNoticeUpdateDownload(pendingNotice)
                            }
                        },
                        onCancelApkDownload = viewModel::cancelNoticeApkUpdateDownload,
                        onRetryApkDownload = viewModel::retryNoticeApkUpdateDownload,
                        onDownloadFullApkFallback = viewModel::startFullApkFallbackDownload,
                        onInstallApk = viewModel::installVerifiedNoticeApk,
                        onOpenInstallPermissionSettings = viewModel::openApkInstallPermissionSettings
                    )
                }

                // Water-Wave Floating "Welcome" Splash Overlay on App Entry
                WelcomeWaveSplash(
                    visible = showWelcomeSplash && !isInPipMode,
                    welcomeText = appStrings.welcomeWord,
                    tagline = appStrings.tagline,
                    onFinished = { showWelcomeSplash = false }
                )

                // Exit Confirmation Dialog (Are you sure you want to exit MS Player?)
                if (showExitConfirmDialog) {
                    AlertDialog(
                        onDismissRequest = { showExitConfirmDialog = false },
                        title = {
                            Text(
                                text = appStrings.exitConfirmTitle,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        text = {
                            Text(text = appStrings.exitConfirmBody)
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    showExitConfirmDialog = false
                                    viewModel.stopVideoPlayback()
                                    hostActivity?.finish()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson),
                                modifier = Modifier.testTag("exit_confirm_yes_button")
                            ) {
                                Text(appStrings.exitYesButton, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { showExitConfirmDialog = false },
                                modifier = Modifier.testTag("exit_confirm_stay_button")
                            ) {
                                Text(appStrings.exitStayButton, color = CyberCyan, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun MiniNowPlayingBar(
    title: String,
    isPlaying: Boolean,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpenPlayer)
            .testTag("mini_now_playing_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title.ifBlank { "Now Playing" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.testTag("mini_bar_toggle_play")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("mini_bar_close_x")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Stop and close video",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
