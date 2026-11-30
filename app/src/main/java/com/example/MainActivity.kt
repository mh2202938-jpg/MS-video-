package com.example

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.Rational
import android.view.View
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.ai.configureAppCheck
import com.example.data.LocalVideoScanner
import com.example.data.VideoPermissionAccess
import com.example.music.LocalMusicScanner
import com.example.player.PlayerManager
import com.example.ui.MsPlayerApp
import com.example.viewmodel.MsPlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    companion object {
        private const val TAG = "MsPlayerPermissions"
        private const val ACTION_PIP_CONTROL = "com.example.MS_PLAYER_PIP_CONTROL"
        private const val EXTRA_PIP_CMD = "pip_cmd"
        private const val CMD_PLAY_PAUSE = 1
        private const val CMD_REWIND = 2
        private const val CMD_FORWARD = 3
    }

    private val viewModel: MsPlayerViewModel by viewModels()

    // Activity-scoped runtime media permission launchers (Android 7–14+).
    // Keeping these at Activity scope guarantees reliable native dialog delivery and accurate
    // permanent-denial detection across recompositions and permission-intro dismissal.
    private var videoRationaleBeforeRequest = false
    private var audioRationaleBeforeRequest = false
    private var mediaPermRequestStartedMs = 0L
    private var audioPermRequestStartedMs = 0L

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantResults ->
        val elapsedMs = SystemClock.elapsedRealtime() - mediaPermRequestStartedMs
        val videoAccess = LocalVideoScanner.getVideoPermissionAccess(this)
        val audioGranted = LocalMusicScanner.hasAudioPermission(this)
        val videoPerm = LocalVideoScanner.requiredVideoPermission()
        val audioPerm = LocalMusicScanner.requiredAudioPermission()

        val videoRationaleAfter = ActivityCompat.shouldShowRequestPermissionRationale(this, videoPerm)
        val audioRationaleAfter = ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm)
        val priorDenials = viewModel.preferences.value.mediaPermissionDenialCount

        Log.d(
            TAG,
            "mediaPermissionLauncher result (elapsed=${elapsedMs}ms): map=$grantResults, " +
                "videoAccess=$videoAccess, audioGranted=$audioGranted, " +
                "videoRationaleBefore=$videoRationaleBeforeRequest, videoRationaleAfter=$videoRationaleAfter, " +
                "priorDenials=$priorDenials"
        )

        val videoPermDenied = videoAccess == VideoPermissionAccess.DENIED &&
            !videoRationaleAfter &&
            (videoRationaleBeforeRequest || priorDenials >= 1 || elapsedMs < 250L)

        val audioPermDenied = !audioGranted &&
            !audioRationaleAfter &&
            (audioRationaleBeforeRequest || priorDenials >= 1 || elapsedMs < 250L)

        viewModel.onMediaPermissionsResult(
            videoPermanentlyDenied = videoPermDenied,
            audioPermanentlyDenied = audioPermDenied
        )
    }

    private val videoReSelectionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grantResults ->
        Log.d(TAG, "videoReSelectionLauncher result: $grantResults")
        viewModel.refreshAllPermissions()
        viewModel.refreshDeviceVideos(silent = false)
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val elapsedMs = SystemClock.elapsedRealtime() - audioPermRequestStartedMs
        val audioPerm = LocalMusicScanner.requiredAudioPermission()
        val audioGrantedNow = granted || LocalMusicScanner.hasAudioPermission(this)
        val rationaleAfter = ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm)
        Log.d(
            TAG,
            "audioPermissionLauncher result (elapsed=${elapsedMs}ms): granted=$granted, " +
                "audioGrantedNow=$audioGrantedNow, rationaleBefore=$audioRationaleBeforeRequest, " +
                "rationaleAfter=$rationaleAfter"
        )
        val permanentlyDenied = !audioGrantedNow &&
            !rationaleAfter &&
            (audioRationaleBeforeRequest || elapsedMs < 250L)
        viewModel.onAudioPermissionResult(
            granted = audioGrantedNow,
            permanentlyDenied = permanentlyDenied
        )
    }

    // Activity-scoped Android MediaStore.createDeleteRequest() launchers — immune to Compose
    // recomposition / modal teardown cancellation so Android's system confirmation sheet always appears.
    private val vaultDeletePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onVaultDeletePermissionResult(result.resultCode)
    }

    private val storageDeletePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onStorageDeletePermissionResult(result.resultCode)
    }

    private val storageWritePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onStorageWritePermissionResult(result.resultCode)
    }

    private var isInPipState by mutableStateOf(false)
    private var wasInPipSession = false
    private var wasVideoPlayingBeforeStop = false
    private var isOnVideoPlayerRoute by mutableStateOf(false)
    private var pendingExternalUri by mutableStateOf<Uri?>(null)
    private var pipSourceRect: Rect? = null

    private val pipControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            when (intent.getIntExtra(EXTRA_PIP_CMD, 0)) {
                CMD_PLAY_PAUSE -> {
                    PlayerManager.togglePlayPause(applicationContext)
                    updatePipParamsNow()
                }
                CMD_REWIND -> PlayerManager.seekRelative(-10_000L)
                CMD_FORWARD -> PlayerManager.seekRelative(10_000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        runCatching {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            )
            window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
        }

        runCatching {
            ContextCompat.registerReceiver(
                this,
                pipControlReceiver,
                IntentFilter(ACTION_PIP_CONTROL),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }

        extractViewIntentUri(intent)?.let { pendingExternalUri = it }

        observeSystemDeleteConfirmations()

        setContent {
            val pb by viewModel.playbackState.collectAsStateWithLifecycle()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()

            // Dynamically enable seamless Auto-PiP on Android 12+ ONLY while a normal video is playing on screen
            LaunchedEffect(
                isOnVideoPlayerRoute,
                pb.isPlaying,
                pb.isVaultVideo,
                pb.isAudioOnlyMode,
                prefs.autoPipEnabled
            ) {
                updatePipParamsNow()
            }

            MsPlayerApp(
                viewModel = viewModel,
                isInPipMode = isInPipState,
                pendingExternalUri = pendingExternalUri,
                onExternalUriConsumed = { pendingExternalUri = null },
                onRequestMediaPermissions = ::requestMediaPermissions,
                onRequestMoreSelectedVideos = ::requestMoreSelectedVideos,
                onRequestAudioPermission = ::requestAudioPermission,
                onOpenAppSettings = ::openAppSettingsScreen,
                onRequestPip = { enterPipIfSupported() },
                onActivePlayerRouteChanged = { active ->
                    isOnVideoPlayerRoute = active
                    applyPipWindowOpaque(active || isInPipState)
                    applyImmersiveVideoFullscreen(active && !isInPipState)
                    updatePipParamsNow()
                },
                onSecureScreenChanged = { secure -> applySecureWindowFlag(secure) },
                onPipSourceRectChanged = { rect ->
                    if (!rect.isEmpty && pipSourceRect != rect) {
                        pipSourceRect = Rect(rect)
                        updatePipParamsNow()
                    }
                }
            )
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipControlReceiver) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        runCatching {
            setIntent(intent)
            extractViewIntentUri(intent)?.let { pendingExternalUri = it }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        runCatching {
            val prefs = viewModel.preferences.value
            val pb = PlayerManager.state.value
            // On Android 12+ (API 31+), setAutoEnterEnabled(true) handles Auto-PiP natively.
            // Calling enterPictureInPictureMode() again mid-transition causes cross-fade alpha glitches.
            val handledByAutoEnter = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            if (!handledByAutoEnter &&
                !isInPictureInPictureMode &&
                !isInPipState &&
                isOnVideoPlayerRoute &&
                pb.isPlaying &&
                prefs.autoPipEnabled &&
                !pb.isVaultVideo &&
                !pb.isAudioOnlyMode
            ) {
                enterPipIfSupported()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveVideoFullscreen(isOnVideoPlayerRoute && !isInPipState)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipState = isInPictureInPictureMode
        applyPipWindowOpaque(isInPictureInPictureMode || isOnVideoPlayerRoute)
        if (isInPictureInPictureMode) {
            wasInPipSession = true
            applyImmersiveVideoFullscreen(false)
        } else if (wasInPipSession && lifecycle.currentState == Lifecycle.State.CREATED) {
            // User tapped the Close (X) button or swiped away the floating Home Screen PiP pop-up.
            // Stop video playback completely and immediately, regardless of background play settings.
            wasInPipSession = false
            PlayerManager.stopVideoPlayback(applicationContext)
        } else {
            // Expanded back from PiP to full-screen video player
            wasInPipSession = false
            applyImmersiveVideoFullscreen(isOnVideoPlayerRoute)
        }
    }

    override fun onResume() {
        super.onResume()
        wasInPipSession = isInPictureInPictureMode
        applyImmersiveVideoFullscreen(isOnVideoPlayerRoute && !isInPipState)
        if (isOnVideoPlayerRoute && !isInPipState) {
            val shouldResume = wasVideoPlayingBeforeStop
            wasVideoPlayingBeforeStop = false
            runCatching {
                PlayerManager.onForegroundResume(applicationContext, autoResume = shouldResume)
            }
        } else {
            wasVideoPlayingBeforeStop = false
        }
        runCatching {
            viewModel.refreshAllPermissions()
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching { viewModel.persistCurrentPlaybackProgress() }
        // STRICT SECURITY RULE: Always lock Private Lock Folder when app goes to background,
        // EXCEPT when Android's own MediaStore delete confirmation dialog is temporarily shown
        // on top during a Vault Move.
        if (!viewModel.isVaultSystemDialogActive()) {
            runCatching { viewModel.lockVaultSession() }
        }

        runCatching {
            val prefs = viewModel.preferences.value
            val pb = PlayerManager.state.value
            if (wasInPipSession && !isChangingConfigurations) {
                // On Android 12-16, tapping Close (X) or swiping away the floating Home Screen PiP
                // window triggers onStop() while isInPictureInPictureMode may still be true.
                // Stopping here guarantees the video ALWAYS turns off immediately when crossed off!
                wasInPipSession = false
                wasVideoPlayingBeforeStop = false
                isInPipState = false
                PlayerManager.stopVideoPlayback(applicationContext)
            } else if (!isInPictureInPictureMode && !isChangingConfigurations) {
                // User left app without PiP (e.g. paused video or pressed Home with PiP off) -> do NOT keep playing!
                val keepPlayingInBg = prefs.backgroundPlaybackEnabled || pb.isAudioOnlyMode
                if (!keepPlayingInBg) {
                    wasVideoPlayingBeforeStop = isOnVideoPlayerRoute && pb.isPlaying && !pb.isVaultVideo
                    PlayerManager.pause(applicationContext)
                } else {
                    wasVideoPlayingBeforeStop = false
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveVideoFullscreen(immersive: Boolean) {
        runCatching {
            val win = window ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = win.attributes
                lp.layoutInDisplayCutoutMode = if (immersive) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
                win.attributes = lp
            }
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            if (immersive) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                )
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    win.decorView.systemUiVisibility = (
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_FULLSCREEN
                        )
                }
            } else {
                controller.show(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
                )
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    win.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
                }
            }
        }
    }

    private fun applySecureWindowFlag(secure: Boolean) {
        runCatching {
            if (secure) {
                window.setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
                )
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    private fun applyPipWindowOpaque(opaque: Boolean) {
        runCatching {
            val win = window ?: return
            win.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
            win.setFormat(if (opaque) PixelFormat.OPAQUE else PixelFormat.TRANSLUCENT)
            win.decorView.alpha = 1f
            val lp = win.attributes
            if (lp.alpha != 1f) {
                lp.alpha = 1f
                win.attributes = lp
            }
        }
    }

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val isPlaying = PlayerManager.state.value.isPlaying
        val actions = listOf(
            createPipAction(
                cmd = CMD_REWIND,
                iconRes = android.R.drawable.ic_media_rew,
                title = "Rewind 10s"
            ),
            createPipAction(
                cmd = CMD_PLAY_PAUSE,
                iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                title = if (isPlaying) "Pause" else "Play"
            ),
            createPipAction(
                cmd = CMD_FORWARD,
                iconRes = android.R.drawable.ic_media_ff,
                title = "Forward 10s"
            )
        )
        val videoSize = runCatching { PlayerManager.getOrCreatePlayer(applicationContext).videoSize }.getOrNull()
        val aspectRatio = if (videoSize != null && videoSize.width > 0 && videoSize.height > 0) {
            val ratio = videoSize.width.toFloat() / videoSize.height.toFloat()
            if (ratio in 0.42f..2.38f) Rational(videoSize.width, videoSize.height) else Rational(16, 9)
        } else {
            Rational(16, 9)
        }
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(aspectRatio)
            .setActions(actions)
        pipSourceRect?.takeIf { !it.isEmpty }?.let { rect ->
            builder.setSourceRectHint(rect)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun createPipAction(cmd: Int, iconRes: Int, title: String): RemoteAction {
        val intent = Intent(ACTION_PIP_CONTROL).apply {
            setPackage(packageName)
            putExtra(EXTRA_PIP_CMD, cmd)
        }
        val pi = PendingIntent.getBroadcast(
            this,
            5100 + cmd,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteAction(
            Icon.createWithResource(this, iconRes),
            title,
            title,
            pi
        )
    }

    private fun updatePipParamsNow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val prefs = viewModel.preferences.value
        val pb = PlayerManager.state.value
        val shouldAutoEnter = isOnVideoPlayerRoute &&
            pb.isPlaying &&
            prefs.autoPipEnabled &&
            !pb.isVaultVideo &&
            !pb.isAudioOnlyMode
        runCatching {
            buildPipParams(autoEnter = shouldAutoEnter)?.let { params ->
                setPictureInPictureParams(params)
            }
        }
    }

    private fun enterPipIfSupported() {
        val pb = PlayerManager.state.value
        if (pb.isVaultVideo || pb.isAudioOnlyMode) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !isInPictureInPictureMode) {
            applyPipWindowOpaque(true)
            runCatching {
                buildPipParams(autoEnter = true)?.let { params ->
                    enterPictureInPictureMode(params)
                }
            }
        }
    }

    private fun isActivityReadyForLauncher(): Boolean {
        return !isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }

    private fun requestMediaPermissions() {
        if (!isActivityReadyForLauncher()) {
            Log.w(TAG, "Skipping media permission launch: activity not ready (state=${lifecycle.currentState}, finishing=$isFinishing, destroyed=$isDestroyed)")
            viewModel.emitUserMessage("Unable to open permission dialog right now. Please try again.")
            return
        }
        val videoPerm = LocalVideoScanner.requiredVideoPermission()
        val audioPerm = LocalMusicScanner.requiredAudioPermission()
        val permissions = LocalVideoScanner.requiredVideoPermissions()
        videoRationaleBeforeRequest = ActivityCompat.shouldShowRequestPermissionRationale(this, videoPerm)
        audioRationaleBeforeRequest = ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm)
        mediaPermRequestStartedMs = SystemClock.elapsedRealtime()
        viewModel.markMediaPermissionsRequested()
        Log.d(
            TAG,
            "Launching mediaPermissionLauncher on API ${Build.VERSION.SDK_INT} with ${permissions.joinToString()}"
        )
        try {
            mediaPermissionLauncher.launch(permissions)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch media permission dialog for ${permissions.joinToString()}", e)
            viewModel.emitUserMessage(
                "Could not open permission dialog (${e.localizedMessage ?: e.javaClass.simpleName}). Use Open Settings to allow Videos & Music."
            )
        }
    }

    private fun requestMoreSelectedVideos() {
        if (!isActivityReadyForLauncher()) {
            Log.w(TAG, "Skipping video re-selection launch: activity not ready (state=${lifecycle.currentState})")
            viewModel.emitUserMessage("Unable to open video selection dialog right now. Please try again.")
            return
        }
        val permissions = LocalVideoScanner.requiredVideoReSelectionPermissions()
        Log.d(TAG, "Launching videoReSelectionLauncher on API ${Build.VERSION.SDK_INT} with ${permissions.joinToString()}")
        try {
            videoReSelectionLauncher.launch(permissions)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Android 14 video re-selection dialog", e)
            viewModel.emitUserMessage(
                "Could not open video selection dialog (${e.localizedMessage ?: e.javaClass.simpleName})."
            )
        }
    }

    private fun requestAudioPermission() {
        if (!isActivityReadyForLauncher()) {
            Log.w(TAG, "Skipping audio permission launch: activity not ready (state=${lifecycle.currentState})")
            viewModel.emitUserMessage("Unable to open audio permission dialog right now. Please try again.")
            return
        }
        val audioPerm = LocalMusicScanner.requiredAudioPermission()
        val alreadyPermanentlyDenied = viewModel.audioPermissionPermanentlyDenied.value &&
            !ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm)
        if (alreadyPermanentlyDenied) {
            openAppSettingsScreen()
            return
        }
        audioRationaleBeforeRequest = ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm)
        audioPermRequestStartedMs = SystemClock.elapsedRealtime()
        viewModel.markMediaPermissionsRequested()
        Log.d(TAG, "Launching audioPermissionLauncher on API ${Build.VERSION.SDK_INT} with $audioPerm")
        try {
            audioPermissionLauncher.launch(audioPerm)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch audio permission dialog for $audioPerm", e)
            viewModel.emitUserMessage(
                "Could not open audio permission dialog (${e.localizedMessage ?: e.javaClass.simpleName})."
            )
        }
    }

    private fun openAppSettingsScreen() {
        try {
            startActivity(LocalVideoScanner.buildAppSettingsIntent(this))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open Android App Settings screen", e)
            viewModel.emitUserMessage(
                "Could not open App Settings (${e.localizedMessage ?: e.javaClass.simpleName})."
            )
        }
    }

    private fun observeSystemDeleteConfirmations() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    viewModel.vaultState
                        .map { it.pendingDeleteConfirmation }
                        .distinctUntilChangedBy { it?.requestId }
                        .collect { pending ->
                            if (pending != null && viewModel.tryMarkVaultDeleteDispatched(pending.requestId)) {
                                try {
                                    val request = pending.pendingIntent?.let {
                                        IntentSenderRequest.Builder(it).build()
                                    } ?: IntentSenderRequest.Builder(pending.intentSender).build()
                                    vaultDeletePermissionLauncher.launch(request)
                                } catch (e: Exception) {
                                    viewModel.onVaultDeleteLaunchFailed(
                                        e.localizedMessage ?: e.javaClass.simpleName
                                    )
                                }
                            }
                        }
                }
                launch {
                    viewModel.pendingStorageDelete
                        .distinctUntilChangedBy { it?.requestId }
                        .collect { pending ->
                            if (pending != null && viewModel.tryMarkStorageDeleteDispatched(pending.requestId)) {
                                try {
                                    val request = pending.pendingIntent?.let {
                                        IntentSenderRequest.Builder(it).build()
                                    } ?: IntentSenderRequest.Builder(pending.intentSender).build()
                                    storageDeletePermissionLauncher.launch(request)
                                } catch (e: Exception) {
                                    viewModel.onStorageDeleteLaunchFailed(
                                        e.localizedMessage ?: e.javaClass.simpleName
                                    )
                                }
                            }
                        }
                }
                launch {
                    viewModel.pendingStorageWrite
                        .distinctUntilChangedBy { it?.requestId }
                        .collect { pending ->
                            if (pending != null && viewModel.tryMarkStorageWriteDispatched(pending.requestId)) {
                                try {
                                    val request = pending.pendingIntent?.let {
                                        IntentSenderRequest.Builder(it).build()
                                    } ?: IntentSenderRequest.Builder(pending.intentSender).build()
                                    storageWritePermissionLauncher.launch(request)
                                } catch (e: Exception) {
                                    viewModel.onStorageWriteLaunchFailed(
                                        e.localizedMessage ?: e.javaClass.simpleName
                                    )
                                }
                            }
                        }
                }
            }
        }
    }

    private fun extractViewIntentUri(intent: Intent?): Uri? {
        if (intent?.action == Intent.ACTION_VIEW) {
            return intent.data
        }
        return null
    }
}
