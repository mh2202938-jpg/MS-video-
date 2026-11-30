package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiSubtitleEngine
import com.example.ai.AiSubtitleLanguage
import com.example.ai.AiSubtitleMode
import com.example.ai.AiSubtitleState
import com.example.ai.AiSubtitleStatus
import com.example.cast.CastTvDevice
import com.example.cast.TvCastEngine
import com.example.cast.TvCastUiState
import com.example.data.DownloadedVideoEntity
import com.example.data.LocalVideoScanner
import com.example.data.MediaPermissionSnapshot
import com.example.data.MediaRepository
import com.example.data.MsPlayerDatabase
import com.example.data.MusicPlaylistEntity
import com.example.data.PlaylistTrackEntity
import com.example.data.StorageDeleteOutcome
import com.example.data.StorageFileDeleter
import com.example.data.TransferHistoryEntity
import com.example.data.TrashedVideoItem
import com.example.data.UserPreferences
import com.example.data.UserPreferencesRepository
import com.example.data.VideoFolderEntity
import com.example.data.VideoPlaylist
import com.example.data.VideoPlaylistManager
import com.example.data.VideoRecordEntity
import com.example.data.VideoTitleFormatter
import com.example.data.VideoTrashManager
import com.example.data.VideoUrlNormalizer
import com.example.downloader.ActiveVideoDownload
import com.example.downloader.SocialVideoLinkResolver
import com.example.downloader.VideoDownloadManager
import com.example.downloader.VideoPlatform
import com.example.downloader.VideoResolutionResult
import com.example.editor.RenameVideoOutcome
import com.example.editor.SpaceSaverPreset
import com.example.editor.UtilityTaskState
import com.example.editor.VideoEditSpec
import com.example.editor.VideoEditorEngine
import com.example.editor.VideoExportState
import com.example.editor.VideoMediaInfo
import com.example.editor.VideoUtilityEngine
import com.example.i18n.AppLanguage
import com.example.music.AiLyricsSyncEngine
import com.example.music.AiLyricsSyncState
import com.example.music.AudioPlayerTheme
import com.example.music.AudioTrack
import com.example.music.AudioVocalProfile
import com.example.music.LocalMusicScanner
import com.example.music.LrcLyricsEngine
import com.example.music.LyricLine
import com.example.music.MusicPlaybackState
import com.example.music.MusicPlayerManager
import com.example.music.ParsedLyrics
import com.example.music.VideoDisplayMode
import com.example.player.CinemaEqPreset
import com.example.player.MediaTrackOption
import com.example.player.PlaybackState
import com.example.player.PlayerManager
import com.example.player.StreamingQualityCap
import com.example.admin.AdminAuthResult
import com.example.admin.AdminFileShareManager
import com.example.admin.AdminPasswordLength
import com.example.admin.AdminSecurityManager
import com.example.admin.AdminSecurityState
import com.example.admin.AdminSessionTimeout
import com.example.admin.AdminSharedFileItem
import com.example.notice.ApkUpdateDownloadState
import com.example.notice.AppNoticeManager
import com.example.notice.AppNoticeState
import com.example.notice.NoticeApkUpdateDownloader
import com.example.notice.RemoteAppNotice
import com.example.player.VideoQueueItem
import com.example.share.AppShareManager
import com.example.share.AppShareState
import com.example.sleepguard.SleepGuardManager
import com.example.sleepguard.SleepGuardState
import com.example.subtitle.CalibrationResult
import com.example.subtitle.SubtitleSyncEngine
import com.example.subtitle.UniversalSubtitleParser
import com.example.transfer.MsFileTransferManager
import com.example.transfer.TransferUiState
import com.example.ui.components.VideoThumbnailCache
import com.example.ui.theme.AppThemePreset
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateState
import com.example.update.delta.OwnerUpdateControlManager
import com.example.update.delta.OwnerUpdateControlState
import com.example.update.delta.ReleaseValidationReport
import com.example.update.delta.SmartUpdateManifest
import com.example.update.delta.UpdatePublishStatus
import com.example.vault.VaultItem
import com.example.vault.VaultLockMethod
import com.example.vault.VaultManager
import com.example.vault.VaultMoveOutcome
import com.example.vault.VaultUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

enum class VideoSortOption { RECENT, NAME, DURATION, SIZE }
enum class VideoFormatFilter { ALL, MP4, MKV, OTHER }

data class FolderSummary(
    val folderName: String,
    val treeUri: String?,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val previewUri: String?
)

class MsPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val db = MsPlayerDatabase.getInstance(application)
    private val mediaRepo = MediaRepository(application, db.mediaDao())
    private val prefsRepo = UserPreferencesRepository(application)
    val vaultManager = VaultManager.getInstance(application)
    val downloadManager = VideoDownloadManager(
        context = application,
        onDownloadCompleted = { entity ->
            mediaRepo.saveDownloadedVideo(entity)
            if (entity.mimeType.startsWith("audio/", ignoreCase = true)) {
                refreshDeviceAudio(silent = true)
            } else {
                mediaRepo.syncDeviceMemoryVideos()
            }
            _toastMessages.tryEmit("Download completed: ${entity.title}")
        }
    )
    val transferManager = MsFileTransferManager(
        context = application,
        onRecordHistory = { entry -> mediaRepo.recordTransferHistory(entry) },
        onReceivedFileCommitted = {
            mediaRepo.syncDeviceMemoryVideos()
            refreshDeviceAudio(silent = true)
        }
    )

    val videoEditorEngine = VideoEditorEngine(application)
    val videoTrashManager = VideoTrashManager(application)
    val videoPlaylistManager = VideoPlaylistManager(application)
    val videoUtilityEngine = VideoUtilityEngine(application)
    val tvCastEngine = TvCastEngine(application)
    val appShareManager = AppShareManager(application)
    val appUpdateManager = AppUpdateManager(
        context = application,
        onSyncLiveShareLink = { /* Share link is strictly owner-controlled via Admin Dashboard */ }
    )
    val appNoticeManager = AppNoticeManager(application)
    val noticeApkUpdateDownloader = NoticeApkUpdateDownloader(application)
    val ownerUpdateControlManager = OwnerUpdateControlManager(application)
    val adminSecurityManager = AdminSecurityManager(application)
    val adminFileShareManager = AdminFileShareManager(application)

    private val _preferencesLoaded = MutableStateFlow(false)
    val preferencesLoaded: StateFlow<Boolean> = _preferencesLoaded.asStateFlow()

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .onEach { _preferencesLoaded.value = true }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            prefsRepo.initialPreferencesSnapshot()
        )

    val playbackState: StateFlow<PlaybackState> = PlayerManager.state
    val musicPlaybackState: StateFlow<MusicPlaybackState> = MusicPlayerManager.state
    val sleepGuardState: StateFlow<SleepGuardState> = SleepGuardManager.state
    val vaultState: StateFlow<VaultUiState> = vaultManager.uiState
    val activeDownloads: StateFlow<List<ActiveVideoDownload>> = downloadManager.downloads
    val transferState: StateFlow<TransferUiState> = transferManager.state
    val videoExportState: StateFlow<VideoExportState> = videoEditorEngine.exportState
    val trashedVideos: StateFlow<List<TrashedVideoItem>> = videoTrashManager.trashedVideos
    val videoPlaylists: StateFlow<List<VideoPlaylist>> = videoPlaylistManager.playlists
    val utilityTaskState: StateFlow<UtilityTaskState> = videoUtilityEngine.taskState
    val tvCastState: StateFlow<TvCastUiState> = tvCastEngine.state
    val appShareState: StateFlow<AppShareState> = appShareManager.state
    val appUpdateState: StateFlow<AppUpdateState> = appUpdateManager.state
    val appNoticeState: StateFlow<AppNoticeState> = appNoticeManager.state
    val noticeApkDownloadState: StateFlow<ApkUpdateDownloadState> = noticeApkUpdateDownloader.state
    val ownerUpdateControlState: StateFlow<OwnerUpdateControlState> = ownerUpdateControlManager.state
    val adminSecurityState: StateFlow<AdminSecurityState> = adminSecurityManager.state
    val adminSharedFiles: StateFlow<List<AdminSharedFileItem>> = adminFileShareManager.items

    private val _editorInitialVideo = MutableStateFlow<VideoRecordEntity?>(null)
    val editorInitialVideo: StateFlow<VideoRecordEntity?> = _editorInitialVideo.asStateFlow()

    private val _currentTrackLyrics = MutableStateFlow<ParsedLyrics?>(null)
    val currentTrackLyrics: StateFlow<ParsedLyrics?> = _currentTrackLyrics.asStateFlow()

    private val _aiLyricsSyncState = MutableStateFlow(AiLyricsSyncState())
    val aiLyricsSyncState: StateFlow<AiLyricsSyncState> = _aiLyricsSyncState.asStateFlow()
    private val _currentTrackVocalProfile = MutableStateFlow<AudioVocalProfile?>(null)
    val currentTrackVocalProfile: StateFlow<AudioVocalProfile?> = _currentTrackVocalProfile.asStateFlow()
    private var aiLyricsSyncJob: Job? = null
    private val trackVocalProfileCache = ConcurrentHashMap<String, AudioVocalProfile>()

    // Live AI Subtitle state (Gemini via Firebase AI Logic, 10 most widely spoken languages)
    private val _aiSubtitleState = MutableStateFlow(AiSubtitleState())
    val aiSubtitleState: StateFlow<AiSubtitleState> = _aiSubtitleState.asStateFlow()
    private var aiSubtitleJob: Job? = null
    private val aiProcessedChunks = ConcurrentHashMap.newKeySet<String>()

    val localVideos: StateFlow<List<VideoRecordEntity>> = mediaRepo.localVideos.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val history: StateFlow<List<VideoRecordEntity>> = mediaRepo.history.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val onlineHistory: StateFlow<List<VideoRecordEntity>> = mediaRepo.onlineHistory.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val favorites: StateFlow<List<VideoRecordEntity>> = mediaRepo.favorites.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val registeredFolders: StateFlow<List<VideoFolderEntity>> = mediaRepo.folders.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val musicPlaylists: StateFlow<List<MusicPlaylistEntity>> = mediaRepo.musicPlaylists.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val musicPlaylistTracks: StateFlow<List<PlaylistTrackEntity>> = mediaRepo.musicPlaylistTracks.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val transferHistory: StateFlow<List<TransferHistoryEntity>> = mediaRepo.transferHistory.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val downloadedVideos: StateFlow<List<DownloadedVideoEntity>> = mediaRepo.downloadedVideos.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrack>> = _audioTracks.asStateFlow()

    private val _mediaPermissionSnapshot = MutableStateFlow(
        MediaPermissionSnapshot(
            videoAccess = LocalVideoScanner.getVideoPermissionAccess(application),
            audioGranted = LocalMusicScanner.hasAudioPermission(application)
        )
    )
    val mediaPermissionSnapshot: StateFlow<MediaPermissionSnapshot> = _mediaPermissionSnapshot.asStateFlow()

    private val _hasAudioPermission = MutableStateFlow(
        _mediaPermissionSnapshot.value.audioGranted
    )
    val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

    private val _introDismissedThisSession = MutableStateFlow(false)
    val introDismissedThisSession: StateFlow<Boolean> = _introDismissedThisSession.asStateFlow()

    private val _videoPermissionPermanentlyDenied = MutableStateFlow(false)
    val videoPermissionPermanentlyDenied: StateFlow<Boolean> = _videoPermissionPermanentlyDenied.asStateFlow()

    private val _audioPermissionPermanentlyDenied = MutableStateFlow(false)
    val audioPermissionPermanentlyDenied: StateFlow<Boolean> = _audioPermissionPermanentlyDenied.asStateFlow()

    private val _isScanningAudio = MutableStateFlow(false)
    val isScanningAudio: StateFlow<Boolean> = _isScanningAudio.asStateFlow()

    @Volatile
    private var pendingVideoRescanSilent: Boolean? = null

    // Pending Android system delete confirmation (API 29/30+ Play-Store-compliant storage deletion)
    private val _pendingStorageDelete = MutableStateFlow<StorageDeleteOutcome.NeedsSystemConfirmation?>(null)
    val pendingStorageDelete: StateFlow<StorageDeleteOutcome.NeedsSystemConfirmation?> = _pendingStorageDelete.asStateFlow()
    private val dispatchedStorageDeleteIds = ConcurrentHashMap.newKeySet<String>()
    private val stagedTrashByDeleteRequestId = ConcurrentHashMap<String, List<TrashedVideoItem>>()

    // Pending Android system write confirmation for MediaStore Rename on API 29/30+
    private val _pendingStorageWrite = MutableStateFlow<RenameVideoOutcome.NeedsWriteConfirmation?>(null)
    val pendingStorageWrite: StateFlow<RenameVideoOutcome.NeedsWriteConfirmation?> = _pendingStorageWrite.asStateFlow()
    private val dispatchedStorageWriteIds = ConcurrentHashMap.newKeySet<String>()

    val folderSummaries: StateFlow<List<FolderSummary>> = combine(
        localVideos,
        registeredFolders
    ) { videos, folders ->
        val grouped = videos.groupBy { it.folderName }
        val mapByName = folders.associateBy { it.displayName }
        val allNames = (grouped.keys + mapByName.keys).distinct().sortedBy { it.lowercase() }
        allNames.map { name ->
            val list = grouped[name].orEmpty()
            FolderSummary(
                folderName = name,
                treeUri = mapByName[name]?.treeUri,
                videoCount = list.size,
                totalSizeBytes = list.sumOf { it.sizeBytes },
                previewUri = list.firstOrNull()?.uri
            )
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _hasStoragePermission = MutableStateFlow(
        LocalVideoScanner.hasVideoStoragePermission(application)
    )
    val hasStoragePermission: StateFlow<Boolean> = _hasStoragePermission.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortOption = MutableStateFlow(
        VideoSortOption.entries.firstOrNull {
            it.name == prefsRepo.getSavedVideoSortOptionCodeSync()
        } ?: VideoSortOption.RECENT
    )
    val sortOption: StateFlow<VideoSortOption> = _sortOption.asStateFlow()

    private val _videoHomeTab = MutableStateFlow(prefsRepo.getSavedVideoHomeTabSync())
    val videoHomeTab: StateFlow<Int> = _videoHomeTab.asStateFlow()

    private val _formatFilter = MutableStateFlow(VideoFormatFilter.ALL)
    val formatFilter: StateFlow<VideoFormatFilter> = _formatFilter.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    val sortedLocalVideos: StateFlow<List<VideoRecordEntity>> = combine(
        localVideos,
        sortOption
    ) { videos, sort ->
        when (sort) {
            VideoSortOption.NAME -> videos.sortedWith(VideoTitleFormatter.naturalEpisodeComparator)
            VideoSortOption.RECENT -> videos.sortedByDescending { it.addedAt }
            VideoSortOption.DURATION -> videos.sortedByDescending { it.durationMs }
            VideoSortOption.SIZE -> videos.sortedByDescending { it.sizeBytes }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredLocalVideos: StateFlow<List<VideoRecordEntity>> = combine(
        localVideos,
        searchQuery,
        sortOption,
        formatFilter
    ) { videos, query, sort, filter ->
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty() && filter == VideoFormatFilter.ALL) {
            videos
        } else {
            videos.filter { v ->
                val matchesQuery = q.isEmpty() ||
                    v.title.lowercase().contains(q) ||
                    v.folderName.lowercase().contains(q)
                val ext = v.title.substringAfterLast('.', "").lowercase()
                val matchesFilter = when (filter) {
                    VideoFormatFilter.ALL -> true
                    VideoFormatFilter.MP4 -> ext == "mp4" || ext == "m4v" || v.mimeType.contains("mp4")
                    VideoFormatFilter.MKV -> ext == "mkv" || v.mimeType.contains("matroska")
                    VideoFormatFilter.OTHER -> ext !in setOf("mp4", "m4v", "mkv")
                }
                matchesQuery && matchesFilter
            }
        }
        when (sort) {
            VideoSortOption.NAME -> filtered.sortedWith(VideoTitleFormatter.naturalEpisodeComparator)
            VideoSortOption.RECENT -> filtered.sortedByDescending { it.addedAt }
            VideoSortOption.DURATION -> filtered.sortedByDescending { it.durationMs }
            VideoSortOption.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentVideoIsFavorite: StateFlow<Boolean> = combine(
        playbackState.map { it.currentUri }.distinctUntilChanged(),
        favorites
    ) { uri, favList ->
        uri != null && favList.any { it.uri == uri }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    init {
        SleepGuardManager.initialize(application)
        PlayerManager.setStreamingQualityCap(
            StreamingQualityCap.fromName(prefsRepo.getSavedStreamingQualityCapNameSync())
        )
        PlayerManager.setPlaybackCompletionHandler { handleQueuePlaybackCompleted() }
        refreshDeviceVideos(silent = true)
        observeActiveTrackLyrics()
    }

    override fun onCleared() {
        aiSubtitleJob?.cancel()
        runCatching { transferManager.shutdown() }
        runCatching { videoEditorEngine.cancelExport() }
        runCatching { tvCastEngine.stopCasting() }
        runCatching { appShareManager.stopOfflineWifiShareServer() }
        super.onCleared()
    }

    fun isVaultSystemDialogActive(): Boolean {
        return vaultManager.isMoveOrPermissionInProgress() || _pendingStorageDelete.value != null
    }

    private fun observeActiveTrackLyrics() {
        viewModelScope.launch {
            musicPlaybackState
                .map { it.currentTrack?.uri }
                .distinctUntilChanged()
                .collect { trackUri ->
                    aiLyricsSyncJob?.cancel()
                    _aiLyricsSyncState.value = AiLyricsSyncState()
                    _currentTrackVocalProfile.value = trackUri?.let { trackVocalProfileCache[it] }
                    if (trackUri.isNullOrBlank()) {
                        _currentTrackLyrics.value = null
                    } else {
                        loadLyricsForTrack(trackUri)
                    }
                }
        }
    }

    private suspend fun loadLyricsForTrack(audioUri: String) {
        val stored = mediaRepo.getTrackLyrics(audioUri)
        if (stored != null && stored.lrcContent.isNotBlank()) {
            _currentTrackLyrics.value = LrcLyricsEngine.parseLrc(stored.lrcContent, stored.sourceLabel)
            return
        }
        val sidecar = withContext(Dispatchers.IO) {
            LrcLyricsEngine.findMatchingLocalSidecarLrc(getApplication(), audioUri)
        }
        if (sidecar != null && !sidecar.isEmpty) {
            _currentTrackLyrics.value = sidecar
            return
        }
        val embeddedText = withContext(Dispatchers.IO) {
            LrcLyricsEngine.extractEmbeddedId3Lyrics(getApplication(), audioUri)
        }
        if (!embeddedText.isNullOrBlank()) {
            pasteLyricsText(embeddedText)
            return
        }
        _currentTrackLyrics.value = null
    }

    fun emitUserMessage(message: String) {
        if (message.isNotBlank()) {
            _toastMessages.tryEmit(message)
        }
    }

    fun markMediaPermissionsRequested() {
        viewModelScope.launch {
            prefsRepo.setMediaPermissionsRequested(true)
        }
    }

    fun dismissPermissionIntroForSession() {
        _introDismissedThisSession.value = true
    }

    fun completePermissionIntro() {
        viewModelScope.launch {
            prefsRepo.setPermissionIntroCompleted(true)
        }
    }

    fun onMediaPermissionsResult(
        videoPermanentlyDenied: Boolean,
        audioPermanentlyDenied: Boolean
    ) {
        val ctx = getApplication<Application>()
        val snapshot = MediaPermissionSnapshot(
            videoAccess = LocalVideoScanner.getVideoPermissionAccess(ctx),
            audioGranted = LocalMusicScanner.hasAudioPermission(ctx)
        )
        _mediaPermissionSnapshot.value = snapshot
        _hasStoragePermission.value = snapshot.hasAnyVideoAccess
        _hasAudioPermission.value = snapshot.audioGranted

        viewModelScope.launch {
            prefsRepo.setMediaPermissionsRequested(true)
        }

        if (snapshot.hasAnyVideoAccess) {
            _videoPermissionPermanentlyDenied.value = false
            _introDismissedThisSession.value = false
            viewModelScope.launch {
                prefsRepo.resetMediaPermissionDenialCount()
                prefsRepo.setPermissionIntroCompleted(true)
            }
            refreshDeviceVideos(silent = false)
        } else {
            _videoPermissionPermanentlyDenied.value = videoPermanentlyDenied
            viewModelScope.launch {
                prefsRepo.incrementMediaPermissionDenialCount()
            }
            if (_introDismissedThisSession.value) {
                val msg = if (videoPermanentlyDenied) {
                    "Permission permanently denied. Use Open App Settings to allow Videos & Music."
                } else {
                    "Video permission is needed to load your local library. Tap Allow to try again."
                }
                _toastMessages.tryEmit(msg)
            }
        }

        if (snapshot.audioGranted) {
            _audioPermissionPermanentlyDenied.value = false
            refreshDeviceAudio(silent = true)
        } else {
            _audioPermissionPermanentlyDenied.value = audioPermanentlyDenied
        }
    }

    fun onAudioPermissionResult(granted: Boolean, permanentlyDenied: Boolean) {
        val ctx = getApplication<Application>()
        val audioNow = granted || LocalMusicScanner.hasAudioPermission(ctx)
        val snapshot = MediaPermissionSnapshot(
            videoAccess = LocalVideoScanner.getVideoPermissionAccess(ctx),
            audioGranted = audioNow
        )
        _mediaPermissionSnapshot.value = snapshot
        _hasStoragePermission.value = snapshot.hasAnyVideoAccess
        _hasAudioPermission.value = audioNow

        viewModelScope.launch {
            prefsRepo.setMediaPermissionsRequested(true)
        }

        if (audioNow) {
            _audioPermissionPermanentlyDenied.value = false
            refreshDeviceAudio(silent = false)
        } else {
            _audioPermissionPermanentlyDenied.value = permanentlyDenied
            val msg = if (permanentlyDenied) {
                "Audio permission permanently denied. Enable Music & audio in App Settings."
            } else {
                "Audio permission is needed to scan your device songs."
            }
            _toastMessages.tryEmit(msg)
        }
    }

    fun refreshAllPermissions() {
        val ctx = getApplication<Application>()
        val prevSnapshot = _mediaPermissionSnapshot.value
        val snapshot = MediaPermissionSnapshot(
            videoAccess = LocalVideoScanner.getVideoPermissionAccess(ctx),
            audioGranted = LocalMusicScanner.hasAudioPermission(ctx)
        )
        _mediaPermissionSnapshot.value = snapshot
        val hadStorage = prevSnapshot.hasAnyVideoAccess
        val nowStorage = snapshot.hasAnyVideoAccess
        val nowAudio = snapshot.audioGranted
        _hasStoragePermission.value = nowStorage
        _hasAudioPermission.value = nowAudio
        SleepGuardManager.refreshSystemCapabilities(ctx)

        if (nowStorage) {
            _videoPermissionPermanentlyDenied.value = false
            _introDismissedThisSession.value = false
            viewModelScope.launch {
                if (preferences.value.mediaPermissionDenialCount > 0) {
                    prefsRepo.resetMediaPermissionDenialCount()
                }
                if (!preferences.value.hasCompletedPermissionIntro) {
                    prefsRepo.setPermissionIntroCompleted(true)
                }
            }
            val newlyGrantedOrChanged = !hadStorage || prevSnapshot.videoAccess != snapshot.videoAccess
            refreshDeviceVideos(silent = !newlyGrantedOrChanged)
        }
        if (nowAudio) {
            _audioPermissionPermanentlyDenied.value = false
            if (!prevSnapshot.audioGranted || _audioTracks.value.isEmpty()) {
                refreshDeviceAudio(silent = prevSnapshot.audioGranted)
            }
        }
    }

    fun refreshDeviceVideos(silent: Boolean = false) {
        val ctx = getApplication<Application>()
        val snapshot = MediaPermissionSnapshot(
            videoAccess = LocalVideoScanner.getVideoPermissionAccess(ctx),
            audioGranted = LocalMusicScanner.hasAudioPermission(ctx)
        )
        _mediaPermissionSnapshot.value = snapshot
        _hasStoragePermission.value = snapshot.hasAnyVideoAccess
        if (_isScanning.value) {
            // Queue a follow-up scan so a scan triggered right after granting permission is never dropped.
            val prev = pendingVideoRescanSilent
            pendingVideoRescanSilent = if (prev == null) silent else (prev && silent)
            return
        }
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val count = mediaRepo.syncDeviceMemoryVideos()
                if (!silent) {
                    _toastMessages.tryEmit("$count videos loaded from storage")
                }
            } catch (e: Exception) {
                if (!silent) {
                    _toastMessages.tryEmit("Scan error: ${e.localizedMessage ?: "Storage unavailable"}")
                }
            } finally {
                _isScanning.value = false
                val nextSilent = pendingVideoRescanSilent
                if (nextSilent != null) {
                    pendingVideoRescanSilent = null
                    refreshDeviceVideos(silent = nextSilent)
                }
            }
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setSortOption(option: VideoSortOption) {
        _sortOption.value = option
        prefsRepo.saveVideoSortOptionSync(option.name)
        viewModelScope.launch { prefsRepo.setVideoSortOption(option.name) }
    }

    fun setVideoHomeTab(tab: Int) {
        val clamped = tab.coerceIn(0, 3)
        _videoHomeTab.value = clamped
        prefsRepo.saveVideoHomeTabSync(clamped)
        viewModelScope.launch { prefsRepo.setVideoHomeTab(clamped) }
    }

    fun setFormatFilter(filter: VideoFormatFilter) {
        _formatFilter.value = filter
    }

    fun addVideoFolder(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val count = mediaRepo.addAndScanFolder(treeUri)
                _toastMessages.tryEmit("Folder added ($count videos)")
            } catch (e: Exception) {
                _toastMessages.tryEmit("Could not scan folder: ${e.localizedMessage ?: "Permission error"}")
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun removeFolder(treeUri: String) {
        viewModelScope.launch {
            mediaRepo.removeFolder(treeUri)
        }
    }

    fun importLocalVideosAndPlayFirst(uris: List<Uri>, onReadyToPlay: (VideoRecordEntity) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val imported = mediaRepo.importLocalVideos(uris)
                imported.firstOrNull()?.let { first -> onReadyToPlay(first) }
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun openVideo(
        video: VideoRecordEntity,
        customReferer: String? = null,
        startMuted: Boolean = false,
        startAudioOnly: Boolean = false
    ) {
        MusicPlayerManager.pause()
        viewModelScope.launch {
            val prefs = preferences.value
            val latestRecord = mediaRepo.getVideo(video.uri) ?: video
            val resumeMs = if (latestRecord.durationMs > 0 &&
                latestRecord.lastPositionMs > (latestRecord.durationMs * 0.96).toLong()
            ) {
                0L
            } else {
                latestRecord.lastPositionMs
            }

            val savedSync = mediaRepo.getLatestSubtitleSyncForVideo(video.uri)
            val restoredSub = savedSync?.subtitleUri?.let { subUriStr ->
                runCatching {
                    UniversalSubtitleParser.loadFromUri(getApplication(), Uri.parse(subUriStr))
                }.getOrNull()
            }

            if (!prefs.privateModeNoHistory) {
                mediaRepo.savePlaybackProgress(
                    uri = video.uri,
                    title = video.title,
                    folderName = video.folderName,
                    sizeBytes = video.sizeBytes,
                    mimeType = video.mimeType,
                    isOnline = video.isOnline,
                    positionMs = resumeMs,
                    durationMs = latestRecord.durationMs,
                    recordHistory = true
                )
            }

            if (!video.isOnline) {
                val baseList = localVideos.value
                val openedMeta = VideoTitleFormatter.parse(video.title)
                val orderedForQueue = if (sortOption.value == VideoSortOption.NAME || openedMeta.episodeNumber != null) {
                    baseList.sortedWith(VideoTitleFormatter.naturalEpisodeComparator)
                } else {
                    baseList
                }
                val queueItems = orderedForQueue.map {
                    VideoQueueItem(
                        uri = it.uri,
                        title = it.title,
                        folderName = it.folderName,
                        sizeBytes = it.sizeBytes,
                        mimeType = it.mimeType,
                        isOnline = false,
                        durationMs = it.durationMs
                    )
                }
                if (queueItems.isNotEmpty()) {
                    PlayerManager.setVideoQueue(queueItems, video.uri)
                }
            } else {
                PlayerManager.setVideoQueue(emptyList(), video.uri)
            }

            // Reset live AI subtitle buffers when switching to a different video
            if (_aiSubtitleState.value.enabled) {
                aiProcessedChunks.clear()
                _aiSubtitleState.update { it.copy(cues = emptyList(), status = AiSubtitleStatus.Idle) }
            }

            PlayerManager.prepareAndPlay(
                context = getApplication(),
                uriString = video.uri,
                title = video.title,
                folderName = video.folderName,
                sizeBytes = video.sizeBytes,
                mimeType = video.mimeType,
                isOnline = video.isOnline,
                customReferer = customReferer,
                startPositionMs = resumeMs,
                defaultSpeed = prefs.defaultPlaybackSpeed,
                savedOffsetMs = savedSync?.offsetMs ?: 0L,
                restoredExternalSub = restoredSub,
                startMuted = startMuted,
                startAudioOnly = startAudioOnly
            )
            prefsRepo.saveActivePlaybackSessionSync(
                uri = video.uri,
                title = video.title,
                folderName = video.folderName,
                sizeBytes = video.sizeBytes,
                mimeType = video.mimeType,
                isOnline = video.isOnline,
                customReferer = customReferer,
                positionMs = resumeMs,
                isAudioOnly = startAudioOnly || video.mimeType.startsWith("audio/", ignoreCase = true),
                isVault = VaultItem.isVaultUri(video.uri)
            )

            // Fast background extraction of ALL embedded subtitle tracks (00:00 -> very end)
            // so CloudStream-style sync displays the complete script and Apply shifts embedded subtitles accurately!
            if (!video.isOnline && !VaultItem.isVaultUri(video.uri)) {
                viewModelScope.launch(Dispatchers.IO) {
                    val extracted = com.example.subtitle.EmbeddedSubtitleExtractor.extractAllTextTracks(
                        context = getApplication(),
                        uriString = video.uri
                    )
                    if (extracted.isNotEmpty()) {
                        PlayerManager.setExtractedEmbeddedTracks(video.uri, extracted)
                    }
                }
            }
        }
    }

    fun openOnlineUrl(
        rawUrl: String,
        customTitle: String?,
        customReferer: String? = null,
        onLaunchPlayer: () -> Unit
    ) {
        val normalized = VideoUrlNormalizer.extractAndNormalize(rawUrl)
        if (normalized == null) {
            _toastMessages.tryEmit("Please paste a valid http:// or https:// video link")
            return
        }
        viewModelScope.launch {
            val platform = SocialVideoLinkResolver.detectPlatform(normalized.playableUrl)
            var finalNormalized = normalized
            var finalTitle = customTitle
            var finalReferer = customReferer?.trim()?.takeIf { it.isNotEmpty() }

            if (platform == VideoPlatform.YOUTUBE) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized.playableUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    getApplication<Application>().startActivity(intent)
                }.onFailure {
                    _toastMessages.tryEmit("Open this YouTube link in the YouTube app.")
                }
                return@launch
            }

            if (platform in setOf(
                    VideoPlatform.FACEBOOK,
                    VideoPlatform.TIKTOK,
                    VideoPlatform.INSTAGRAM,
                    VideoPlatform.X_TWITTER,
                    VideoPlatform.REDDIT,
                    VideoPlatform.VIMEO,
                    VideoPlatform.DAILYMOTION,
                    VideoPlatform.PINTEREST
                ) && !SocialVideoLinkResolver.isDirectMediaUrl(normalized.playableUrl)
            ) {
                _toastMessages.tryEmit("Resolving ${platform.displayName} video...")
                val resolved = withContext(Dispatchers.IO) {
                    SocialVideoLinkResolver.resolve(normalized.playableUrl, finalReferer)
                }
                when (resolved) {
                    is VideoResolutionResult.DirectMedia -> {
                        finalNormalized = normalized.copy(
                            playableUrl = resolved.mediaUrl,
                            suggestedTitle = resolved.title ?: normalized.suggestedTitle
                        )
                        if (finalTitle.isNullOrBlank()) finalTitle = resolved.title
                        if (finalReferer.isNullOrBlank()) finalReferer = resolved.referer
                    }
                    is VideoResolutionResult.RestrictedOrUnsupported -> {
                        _toastMessages.tryEmit(resolved.reason)
                        return@launch
                    }
                }
            }

            val prefs = preferences.value
            val record = mediaRepo.registerOnlineStream(
                normalized = finalNormalized,
                customTitle = finalTitle,
                recordHistory = !prefs.privateModeNoHistory
            )
            openVideo(record, customReferer = finalReferer)
            onLaunchPlayer()
        }
    }

    fun openExternalIntentUri(uri: Uri, onLaunchPlayer: () -> Unit) {
        viewModelScope.launch {
            val isOnline = uri.scheme.equals("http", true) || uri.scheme.equals("https", true)
            if (isOnline) {
                openOnlineUrl(uri.toString(), null, null, onLaunchPlayer)
            } else {
                val imported = mediaRepo.importLocalVideos(listOf(uri))
                imported.firstOrNull()?.let {
                    openVideo(it)
                    onLaunchPlayer()
                }
            }
        }
    }

    fun retryPlayback() {
        PlayerManager.retryCurrentMedia(getApplication())
    }

    fun persistCurrentPlaybackProgress() {
        val st = PlayerManager.state.value
        val uri = st.currentUri ?: return
        // STRICT SECURITY RULE: Never save private Vault video progress or history into Room/Recent!
        if (st.isVaultVideo || VaultItem.isVaultUri(uri)) return
        val currentPos = PlayerManager.getCurrentPositionMs()
        prefsRepo.saveActivePlaybackSessionSync(
            uri = uri,
            title = st.title,
            folderName = st.folderName,
            sizeBytes = st.sizeBytes,
            mimeType = st.mimeType,
            isOnline = st.isOnline,
            customReferer = st.customReferer,
            positionMs = currentPos,
            isAudioOnly = st.isAudioOnlyMode,
            isVault = false
        )
        val prefs = preferences.value
        if (prefs.privateModeNoHistory) return
        viewModelScope.launch {
            mediaRepo.savePlaybackProgress(
                uri = uri,
                title = st.title,
                folderName = st.folderName,
                sizeBytes = st.sizeBytes,
                mimeType = st.mimeType,
                isOnline = st.isOnline,
                positionMs = currentPos,
                durationMs = st.durationMs,
                recordHistory = true
            )
        }
    }

    fun toggleFavorite(video: VideoRecordEntity) {
        viewModelScope.launch {
            mediaRepo.toggleFavorite(video)
        }
    }

    fun toggleFavoriteVideos(videos: List<VideoRecordEntity>) {
        if (videos.isEmpty()) return
        viewModelScope.launch {
            val shouldMarkFav = videos.any { !it.isFavorite }
            var changed = 0
            videos.forEach { v ->
                if (v.isFavorite != shouldMarkFav) {
                    mediaRepo.toggleFavorite(v)
                    changed++
                }
            }
            val msg = if (shouldMarkFav) {
                "Added $changed video(s) to Favorites"
            } else {
                "Removed $changed video(s) from Favorites"
            }
            _toastMessages.tryEmit(msg)
        }
    }

    fun playVideoQueue(videos: List<VideoRecordEntity>, onReady: () -> Unit = {}) {
        val first = videos.firstOrNull() ?: return
        openVideo(first)
        if (videos.size > 1) {
            val queueItems = videos.map {
                VideoQueueItem(
                    uri = it.uri,
                    title = it.title,
                    folderName = it.folderName,
                    sizeBytes = it.sizeBytes,
                    mimeType = it.mimeType,
                    isOnline = it.isOnline,
                    durationMs = it.durationMs
                )
            }
            PlayerManager.setVideoQueue(queueItems, first.uri)
            _toastMessages.tryEmit("Playing ${videos.size} selected videos in queue")
        }
        onReady()
    }

    fun deleteVideoRecord(uri: String) {
        viewModelScope.launch {
            mediaRepo.deleteVideoRecord(uri)
        }
    }

    fun loadExternalSubtitleUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                getApplication<Application>().contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            try {
                val parsed = UniversalSubtitleParser.loadFromUri(getApplication(), uri)
                if (parsed.cues.isEmpty()) {
                    _toastMessages.tryEmit("Subtitle file has no dialogue lines.")
                    return@launch
                }
                val videoUri = PlayerManager.state.value.currentUri
                val subtitleKey = "file:$uri"
                val existingSync = videoUri?.let { mediaRepo.getSubtitleSync(it, subtitleKey) }
                val initialOffset = existingSync?.offsetMs ?: 0L
                PlayerManager.attachExternalSubtitle(parsed, initialOffsetMs = initialOffset)
                if (videoUri != null) {
                    mediaRepo.saveSubtitleSync(
                        videoUri = videoUri,
                        subtitleKey = subtitleKey,
                        subtitleUri = uri.toString(),
                        subtitleTitle = parsed.title,
                        offsetMs = initialOffset
                    )
                }
                refreshAiSubtitlesForActiveTrack("Translating ${parsed.title}...")
                val msg = if (_aiSubtitleState.value.enabled) {
                    "Loaded ${parsed.title} • Translating into ${_aiSubtitleState.value.language.nativeName}..."
                } else {
                    "Loaded ${parsed.title} (${parsed.cues.size} lines)"
                }
                _toastMessages.tryEmit(msg)
            } catch (e: Exception) {
                _toastMessages.tryEmit("Failed to load subtitle: ${e.localizedMessage ?: "Unsupported file"}")
            }
        }
    }

    // --- Universal Smart Subtitle Sync (Tap-to-Sync + Multi-Tap Calibration + Undo + Audio Match + Export) ---

    fun setSubtitleOffset(offsetMs: Long, persist: Boolean = false) {
        PlayerManager.setSubtitleOffset(offsetMs, recordUndo = true)
        if (persist) {
            persistSubtitleSyncOffset(offsetMs)
        }
    }

    fun revertSubtitleOffsetSilently(offsetMs: Long) {
        PlayerManager.setSubtitleOffset(offsetMs, recordUndo = false, clearCalibration = true)
    }

    fun adjustSubtitleOffset(deltaMs: Long, persist: Boolean = true) {
        PlayerManager.adjustSubtitleOffset(deltaMs)
        if (persist) {
            persistSubtitleSyncOffset(PlayerManager.state.value.subtitleOffsetMs)
        }
    }

    fun tapSyncSubtitle(targetOriginalMs: Long, label: String): CalibrationResult {
        val result = PlayerManager.applyTapSync(targetOriginalMs = targetOriginalMs, label = label)
        persistSubtitleSyncOffset(result.appliedOffsetMs)
        return result
    }

    fun undoSubtitleOffset(persist: Boolean = true) {
        val restored = PlayerManager.undoSubtitleOffset() ?: return
        if (persist) {
            persistSubtitleSyncOffset(restored)
        }
    }

    fun saveCurrentSubtitleSync() {
        val offset = PlayerManager.state.value.subtitleOffsetMs
        persistSubtitleSyncOffset(offset)
        _toastMessages.tryEmit(
            "Subtitle synced: ${SubtitleSyncEngine.formatOffsetMs(offset)} (${SubtitleSyncEngine.formatOffsetSeconds(offset)})"
        )
    }

    fun resetSubtitleOffset(persist: Boolean = true) {
        PlayerManager.resetSubtitleOffset()
        if (persist) {
            persistSubtitleSyncOffset(0L)
        }
    }

    private fun persistSubtitleSyncOffset(offsetMs: Long) {
        val st = PlayerManager.state.value
        val videoUri = st.currentUri ?: return
        viewModelScope.launch {
            mediaRepo.saveSubtitleSync(
                videoUri = videoUri,
                subtitleKey = st.activeSubtitleKey,
                subtitleUri = if (st.useExternalSubtitle) st.externalSubtitleTrack?.sourceUri else null,
                subtitleTitle = st.activeSubtitleName,
                offsetMs = offsetMs
            )
        }
    }

    // Player pass-throughs
    fun togglePlayPause() = PlayerManager.togglePlayPause(getApplication())
    fun stopVideoPlayback() {
        aiSubtitleJob?.cancel()
        _aiSubtitleState.update { it.copy(enabled = false, status = AiSubtitleStatus.Idle, cues = emptyList()) }
        prefsRepo.clearActivePlaybackSessionSync()
        PlayerManager.stopVideoPlayback(getApplication())
    }

    private fun openQueueItemByIndex(index: Int) {
        val queue = PlayerManager.getVideoQueue()
        if (index !in queue.indices) return
        val item = queue[index]
        persistCurrentPlaybackProgress()
        viewModelScope.launch {
            val latestRecord = mediaRepo.getVideo(item.uri)
            val duration = latestRecord?.durationMs ?: item.durationMs
            val savedPos = latestRecord?.lastPositionMs ?: 0L
            val resumeMs = if (duration > 0L && savedPos > (duration * 0.96).toLong()) {
                0L
            } else {
                savedPos.coerceAtLeast(0L)
            }
            val savedSync = mediaRepo.getLatestSubtitleSyncForVideo(item.uri)
            val restoredSub = savedSync?.subtitleUri?.let { subUriStr ->
                runCatching {
                    UniversalSubtitleParser.loadFromUri(getApplication(), Uri.parse(subUriStr))
                }.getOrNull()
            }
            if (PlayerManager.playQueueIndex(
                    context = getApplication(),
                    index = index,
                    startPositionMs = resumeMs,
                    savedOffsetMs = savedSync?.offsetMs ?: 0L,
                    restoredExternalSub = restoredSub
                )
            ) {
                prefsRepo.saveActivePlaybackSessionSync(
                    uri = item.uri,
                    title = item.title,
                    folderName = item.folderName,
                    sizeBytes = item.sizeBytes,
                    mimeType = item.mimeType,
                    isOnline = item.isOnline,
                    customReferer = null,
                    positionMs = resumeMs,
                    isAudioOnly = PlayerManager.state.value.isAudioOnlyMode,
                    isVault = VaultItem.isVaultUri(item.uri)
                )
                triggerEmbeddedSubtitleExtractionForCurrentVideo()
            }
        }
    }

    fun playNextVideo() {
        val pb = PlayerManager.state.value
        val queue = PlayerManager.getVideoQueue()
        if (queue.isEmpty() || pb.queueIndex < 0) return
        val nextIdx = when {
            pb.shuffleEnabled && queue.size > 1 -> {
                val candidates = queue.indices.filter { it != pb.queueIndex }
                candidates.random()
            }
            pb.queueIndex < queue.lastIndex -> pb.queueIndex + 1
            pb.repeatMode == 2 -> 0
            else -> return
        }
        openQueueItemByIndex(nextIdx)
    }

    fun playPreviousVideo() {
        val pb = PlayerManager.state.value
        val queue = PlayerManager.getVideoQueue()
        if (PlayerManager.getCurrentPositionMs() > 4_000L && (queue.isEmpty() || pb.queueIndex <= 0)) {
            PlayerManager.seekTo(0L)
            return
        }
        if (queue.isEmpty() || pb.queueIndex < 0) return
        val prevIdx = when {
            pb.queueIndex > 0 -> pb.queueIndex - 1
            pb.repeatMode == 2 -> queue.lastIndex
            else -> return
        }
        openQueueItemByIndex(prevIdx)
    }

    fun playQueueItemAt(index: Int) {
        openQueueItemByIndex(index)
    }

    private fun handleQueuePlaybackCompleted() {
        val pb = PlayerManager.state.value
        val queue = PlayerManager.getVideoQueue()
        if (queue.isEmpty() || pb.queueIndex < 0) return
        val nextIdx = when {
            pb.shuffleEnabled && queue.size > 1 -> queue.indices.filter { it != pb.queueIndex }.random()
            pb.queueIndex < queue.lastIndex -> pb.queueIndex + 1
            pb.repeatMode == 2 -> 0
            else -> return
        }
        openQueueItemByIndex(nextIdx)
    }

    fun setRepeatMode(mode: Int) = PlayerManager.setRepeatMode(mode)
    fun toggleShuffleMode() = PlayerManager.toggleShuffleMode()

    fun quickSetSleepGuardTimer(minutes: Int) {
        if (minutes <= 0) {
            stopSleepGuard()
        } else {
            SleepGuardManager.updateSettings(
                context = getApplication(),
                intervalMinutes = minutes
            )
            startSleepGuard()
        }
    }

    fun setStreamingQualityCap(cap: StreamingQualityCap) {
        PlayerManager.setStreamingQualityCap(cap)
        viewModelScope.launch {
            prefsRepo.setStreamingQualityCapName(cap.name)
        }
        _toastMessages.tryEmit("Stream quality set to ${cap.shortLabel}")
    }

    fun toggleCurrentVideoFavorite() {
        val pb = PlayerManager.state.value
        val uri = pb.currentUri ?: return
        if (pb.isVaultVideo || VaultItem.isVaultUri(uri)) {
            _toastMessages.tryEmit("Vault videos cannot be added to public Favorites")
            return
        }
        viewModelScope.launch {
            val existing = mediaRepo.getVideo(uri)
            val target = existing ?: VideoRecordEntity(
                uri = uri,
                title = pb.title,
                folderName = pb.folderName,
                sizeBytes = pb.sizeBytes,
                durationMs = pb.durationMs,
                mimeType = pb.mimeType,
                isOnline = pb.isOnline,
                isFavorite = false
            )
            mediaRepo.toggleFavorite(target)
            _toastMessages.tryEmit(if (target.isFavorite) "Removed from Favorites" else "Added to Favorites")
        }
    }

    fun shareCurrentVideo() {
        val pb = PlayerManager.state.value
        val uri = pb.currentUri ?: return
        if (pb.isVaultVideo || VaultItem.isVaultUri(uri)) {
            _toastMessages.tryEmit("Private Vault videos cannot be shared directly")
            return
        }
        if (pb.isOnline) {
            val ctx = getApplication<Application>()
            runCatching {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, pb.title)
                    putExtra(Intent.EXTRA_TEXT, "${pb.title}\n$uri")
                }
                val chooser = Intent.createChooser(sendIntent, "Share \"${pb.title}\"").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(chooser)
            }.onFailure {
                _toastMessages.tryEmit("Could not share link")
            }
        } else {
            shareVideo(
                VideoRecordEntity(
                    uri = uri,
                    title = pb.title,
                    folderName = pb.folderName,
                    sizeBytes = pb.sizeBytes,
                    durationMs = pb.durationMs,
                    mimeType = pb.mimeType
                )
            )
        }
    }

    fun saveLastSafeRoute(route: String) {
        prefsRepo.saveLastSafeRouteSync(route)
    }

    fun getRestoredSessionSnapshot(): UserPreferencesRepository.RestoredSessionSnapshot? =
        prefsRepo.getRestoredSessionSnapshotSync()

    fun restoreSessionPlayback(snapshot: UserPreferencesRepository.RestoredSessionSnapshot) {
        val uri = snapshot.playbackUri ?: return
        if (VaultItem.isVaultUri(uri)) return
        viewModelScope.launch {
            val latest = mediaRepo.getVideo(uri)
            val savedPos = maxOf(snapshot.playbackPositionMs, latest?.lastPositionMs ?: 0L)
            val duration = latest?.durationMs ?: 0L
            val resumeMs = if (duration > 0L && savedPos > (duration * 0.96).toLong()) 0L else savedPos
            val savedSync = mediaRepo.getLatestSubtitleSyncForVideo(uri)
            val restoredSub = savedSync?.subtitleUri?.let { subUriStr ->
                runCatching {
                    UniversalSubtitleParser.loadFromUri(getApplication(), Uri.parse(subUriStr))
                }.getOrNull()
            }
            PlayerManager.prepareAndPlay(
                context = getApplication(),
                uriString = uri,
                title = latest?.title ?: snapshot.playbackTitle,
                folderName = latest?.folderName ?: snapshot.playbackFolder,
                sizeBytes = latest?.sizeBytes ?: snapshot.playbackSizeBytes,
                mimeType = latest?.mimeType ?: snapshot.playbackMimeType,
                isOnline = snapshot.playbackIsOnline,
                customReferer = snapshot.playbackReferer,
                startPositionMs = resumeMs,
                defaultSpeed = preferences.value.defaultPlaybackSpeed,
                savedOffsetMs = savedSync?.offsetMs ?: 0L,
                restoredExternalSub = restoredSub,
                startAudioOnly = snapshot.playbackAudioOnly,
                autoPlay = false
            )
            triggerEmbeddedSubtitleExtractionForCurrentVideo()
        }
    }

    private fun triggerEmbeddedSubtitleExtractionForCurrentVideo() {
        val pb = PlayerManager.state.value
        val uri = pb.currentUri ?: return
        viewModelScope.launch(Dispatchers.IO) {
            // Silently pre-warm cached AI subtitle model if already downloaded (0ms toggle!)
            val savedLang = AiSubtitleLanguage.fromCode(preferences.value.aiSubtitleLanguageCode)
            runCatching { com.example.ai.OnDeviceAiTranslator.prewarmIfDownloaded(savedLang) }

            if (pb.isOnline || VaultItem.isVaultUri(uri)) return@launch
            val extracted = com.example.subtitle.EmbeddedSubtitleExtractor.extractAllTextTracks(
                context = getApplication(),
                uriString = uri
            )
            if (extracted.isNotEmpty()) {
                PlayerManager.setExtractedEmbeddedTracks(uri, extracted)
            }
        }
    }
    fun setAudioOnlyMode(enabled: Boolean) {
        PlayerManager.setAudioOnlyMode(getApplication(), enabled)
        if (enabled) {
            _toastMessages.tryEmit("Audio Mode active — video continues with screen off")
        }
    }

    fun toggleSoftwareDecoder() {
        val mode = PlayerManager.cycleDecoderMode(getApplication())
        _toastMessages.tryEmit("Decoder switched to ${mode.badge} (${mode.label})")
    }

    fun setVolumeBoostPercent(percent: Int) = PlayerManager.setVolumeBoostPercent(percent)
    fun setMuted(muted: Boolean) = PlayerManager.setMuted(muted)

    fun setCinemaEqPreset(preset: CinemaEqPreset) {
        PlayerManager.setCinemaEqPreset(preset)
        _toastMessages.tryEmit("Cinema Audio: ${preset.label}")
    }

    fun markPlayerTutorialSeen() {
        viewModelScope.launch {
            prefsRepo.setPlayerTutorialSeen(true)
        }
    }

    // --- Live AI Subtitles (59+ World Languages: AI Sub + Live Voice AI) ---

    fun setAiSubtitleMode(mode: AiSubtitleMode) {
        aiProcessedChunks.clear()
        val pb = PlayerManager.state.value
        val lang = _aiSubtitleState.value.language
        PlayerManager.setAiSubtitlesOverlayActive(true)
        com.example.player.LiveAudioCaptureBuffer.setSession(
            uri = pb.currentUri,
            enabled = (mode == AiSubtitleMode.AI_TRANSLATE && !pb.isVaultVideo)
        )
        _aiSubtitleState.update {
            it.copy(
                enabled = true,
                mode = mode,
                cues = emptyList(),
                status = AiSubtitleStatus.Generating("${mode.label} • ${lang.nativeName}...")
            )
        }
        startLiveAiSubtitleLoop()
    }

    fun setAiSubtitleLanguage(language: AiSubtitleLanguage) {
        viewModelScope.launch {
            prefsRepo.setAiSubtitleLanguageCode(language.code)
        }
        aiProcessedChunks.clear()
        val pb = PlayerManager.state.value
        val currentState = _aiSubtitleState.value
        val hasSubtitleTracks = pb.syncableCues.isNotEmpty() || pb.embeddedSubtitleTracks.isNotEmpty()
        val effectiveMode = when {
            !currentState.enabled && !hasSubtitleTracks && !pb.isVaultVideo -> AiSubtitleMode.AI_TRANSLATE
            else -> currentState.mode
        }
        PlayerManager.setAiSubtitlesOverlayActive(true)
        com.example.player.LiveAudioCaptureBuffer.setSession(
            uri = pb.currentUri,
            enabled = (effectiveMode == AiSubtitleMode.AI_TRANSLATE && !pb.isVaultVideo)
        )
        _aiSubtitleState.update {
            it.copy(
                enabled = true,
                mode = effectiveMode,
                language = language,
                cues = emptyList(),
                status = AiSubtitleStatus.Generating("${effectiveMode.label} • ${language.nativeName}...")
            )
        }
        startLiveAiSubtitleLoop()
    }

    fun toggleAiSubtitles(enabled: Boolean) {
        val savedLang = AiSubtitleLanguage.fromCode(preferences.value.aiSubtitleLanguageCode)
        if (!enabled) {
            aiSubtitleJob?.cancel()
            aiSubtitleJob = null
            aiProcessedChunks.clear()
            com.example.player.LiveAudioCaptureBuffer.setSession(uri = null, enabled = false)
            _aiSubtitleState.update {
                it.copy(
                    enabled = false,
                    language = savedLang,
                    status = AiSubtitleStatus.Idle
                )
            }
            return
        }
        aiProcessedChunks.clear()
        val pb = PlayerManager.state.value
        val hasSubtitleTracks = pb.syncableCues.isNotEmpty() || pb.embeddedSubtitleTracks.isNotEmpty()
        val effectiveMode = if (!hasSubtitleTracks && !pb.isVaultVideo) {
            AiSubtitleMode.AI_TRANSLATE
        } else {
            _aiSubtitleState.value.mode
        }
        PlayerManager.setAiSubtitlesOverlayActive(true)
        com.example.player.LiveAudioCaptureBuffer.setSession(
            uri = pb.currentUri,
            enabled = (effectiveMode == AiSubtitleMode.AI_TRANSLATE && !pb.isVaultVideo)
        )
        _aiSubtitleState.value = AiSubtitleState(
            enabled = true,
            language = savedLang,
            mode = effectiveMode,
            status = AiSubtitleStatus.Generating("${effectiveMode.label} • Preparing ${savedLang.nativeName}..."),
            cues = emptyList()
        )
        startLiveAiSubtitleLoop()
    }

    private var lastAiVideoUri: String? = null
    private var lastAiSubtitleKey: String? = null
    private var autoSelectedEmbeddedForUri: String? = null
    private var aiExtractionAttemptedForUri: String? = null

    private fun refreshAiSubtitlesForActiveTrack(statusDetail: String? = null) {
        val videoUri = PlayerManager.state.value.currentUri
        com.example.ai.OnDeviceAiTranslator.clearVideoLanguageCache(videoUri)
        aiProcessedChunks.clear()
        lastAiSubtitleKey = null
        if (_aiSubtitleState.value.enabled) {
            val lang = _aiSubtitleState.value.language
            _aiSubtitleState.update {
                it.copy(
                    cues = emptyList(),
                    status = AiSubtitleStatus.Generating(statusDetail ?: "AI Sub • ${lang.nativeName}...")
                )
            }
            startLiveAiSubtitleLoop()
        }
    }

    private fun startLiveAiSubtitleLoop() {
        aiSubtitleJob?.cancel()
        aiSubtitleJob = viewModelScope.launch {
            var emptyEmbeddedWaitCycles = 0
            while (isActive && _aiSubtitleState.value.enabled) {
                val pb = PlayerManager.state.value
                val videoUri = pb.currentUri
                val targetLang = _aiSubtitleState.value.language
                val mode = _aiSubtitleState.value.mode
                val activeSubKey = pb.activeSubtitleKey
                if (videoUri.isNullOrBlank()) {
                    delay(800L)
                    continue
                }

                // Clear stale AI subtitle cues immediately if user switched video OR changed subtitle track/external file
                if ((lastAiVideoUri != null && lastAiVideoUri != videoUri) ||
                    (lastAiSubtitleKey != null && lastAiSubtitleKey != activeSubKey)
                ) {
                    aiProcessedChunks.clear()
                    emptyEmbeddedWaitCycles = 0
                    if (lastAiVideoUri != videoUri) {
                        autoSelectedEmbeddedForUri = null
                        aiExtractionAttemptedForUri = null
                    }
                    com.example.ai.OnDeviceAiTranslator.clearVideoLanguageCache(videoUri)
                    _aiSubtitleState.update {
                        it.copy(
                            cues = emptyList(),
                            status = AiSubtitleStatus.Generating("${mode.label} • Preparing ${targetLang.nativeName}...")
                        )
                    }
                }
                lastAiVideoUri = videoUri
                lastAiSubtitleKey = activeSubKey

                try {
                    val recentContext = _aiSubtitleState.value.cues
                        .filter { it.endMs <= pb.positionMs + 2_000L }
                        .takeLast(2)
                        .map { it.cleanText.replace('\n', ' ') }

                    if (mode == AiSubtitleMode.AI_SUB) {
                        // 1. Always support manually loaded external subtitles FIRST, then selected embedded track,
                        //    then any extracted embedded track, then live ExoPlayer cues!
                        var sourceCues: List<com.example.subtitle.SubtitleCue> = when {
                            pb.useExternalSubtitle && pb.externalSubtitleTrack != null ->
                                pb.externalSubtitleTrack.cues
                            pb.extractedEmbeddedSubtitleTrack != null ->
                                pb.extractedEmbeddedSubtitleTrack.cues
                            pb.extractedEmbeddedTracks.isNotEmpty() -> {
                                val fallbackExt = pb.extractedEmbeddedTracks.firstOrNull { ext ->
                                    val l = ext.language?.lowercase().orEmpty()
                                    l == "en" || l == "eng" || ext.label.contains("english", ignoreCase = true)
                                } ?: pb.extractedEmbeddedTracks.first()
                                fallbackExt.parsedTrack.cues
                            }
                            else -> (pb.capturedEmbeddedCues + pb.liveEmbeddedCues)
                                .distinctBy { "${it.startMs}_${it.cleanText}" }
                                .sortedBy { it.startMs }
                        }

                        // 2. If video has embedded tracks listed but cues aren't extracted yet (e.g., Next/Prev video,
                        //    zlib-compressed MKV, or fast AI toggle), run on-demand extraction immediately!
                        if (sourceCues.isEmpty() && !pb.useExternalSubtitle &&
                            !pb.isOnline && !pb.isVaultVideo &&
                            aiExtractionAttemptedForUri != videoUri &&
                            (pb.embeddedSubtitleTracks.isNotEmpty() || pb.extractedEmbeddedTracks.isEmpty())
                        ) {
                            aiExtractionAttemptedForUri = videoUri
                            _aiSubtitleState.update {
                                it.copy(status = AiSubtitleStatus.Generating("AI Sub • Reading video subtitles..."))
                            }
                            val extracted = com.example.subtitle.EmbeddedSubtitleExtractor.extractAllTextTracks(
                                context = getApplication(),
                                uriString = videoUri
                            )
                            if (extracted.isNotEmpty()) {
                                PlayerManager.setExtractedEmbeddedTracks(videoUri, extracted)
                                val refreshed = PlayerManager.state.value
                                sourceCues = refreshed.extractedEmbeddedSubtitleTrack?.cues
                                    ?: extracted.first().parsedTrack.cues
                            }
                        }

                        // 3. If still empty & embedded tracks exist (e.g., online HLS/MKV stream where ExoPlayer emits live cues),
                        //    ensure an embedded subtitle track is active so live onCues() feeds AI Sub!
                        if (sourceCues.isEmpty() && !pb.useExternalSubtitle &&
                            pb.embeddedSubtitleTracks.isNotEmpty() && autoSelectedEmbeddedForUri != videoUri
                        ) {
                            autoSelectedEmbeddedForUri = videoUri
                            val preferredTrack = pb.embeddedSubtitleTracks.firstOrNull { it.isSelected }
                                ?: pb.embeddedSubtitleTracks.firstOrNull { track ->
                                    val lang = track.language?.lowercase().orEmpty()
                                    lang == "en" || lang == "eng" || lang.startsWith("en-") ||
                                        track.label.contains("english", ignoreCase = true)
                                }
                                ?: pb.embeddedSubtitleTracks.first()
                            PlayerManager.selectEmbeddedSubtitleTrack(preferredTrack)
                            _aiSubtitleState.update {
                                it.copy(status = AiSubtitleStatus.Generating("AI Sub • Reading ${preferredTrack.label}..."))
                            }
                            delay(250L)
                            val latest = PlayerManager.state.value
                            sourceCues = when {
                                latest.extractedEmbeddedSubtitleTrack != null -> latest.extractedEmbeddedSubtitleTrack.cues
                                latest.extractedEmbeddedTracks.isNotEmpty() -> latest.extractedEmbeddedTracks.first().parsedTrack.cues
                                else -> (latest.capturedEmbeddedCues + latest.liveEmbeddedCues)
                                    .distinctBy { "${it.startMs}_${it.cleanText}" }
                                    .sortedBy { it.startMs }
                            }
                        }

                        if (sourceCues.isEmpty()) {
                            val hasEmbeddedInContainer = PlayerManager.state.value.embeddedSubtitleTracks.isNotEmpty()
                            if (hasEmbeddedInContainer) {
                                if (pb.isPlaying) {
                                    emptyEmbeddedWaitCycles++
                                }
                                val detail = if (emptyEmbeddedWaitCycles >= 24) {
                                    "Embedded track may be image-based (PGS/VobSub). Load a .srt/.ass subtitle file for AI Sub."
                                } else {
                                    "AI Sub • Waiting for video subtitle text..."
                                }
                                _aiSubtitleState.update {
                                    it.copy(
                                        status = if (emptyEmbeddedWaitCycles >= 24) {
                                            AiSubtitleStatus.Error(detail)
                                        } else {
                                            AiSubtitleStatus.Generating(detail)
                                        }
                                    )
                                }
                            } else if (!pb.isVaultVideo) {
                                // No subtitle track found — seamlessly switch to Voice AI so speech becomes subtitles automatically
                                aiProcessedChunks.clear()
                                com.example.player.LiveAudioCaptureBuffer.setSession(videoUri, enabled = true)
                                _aiSubtitleState.update {
                                    it.copy(
                                        mode = AiSubtitleMode.AI_TRANSLATE,
                                        status = AiSubtitleStatus.Generating("Voice AI • Listening to audio (${targetLang.nativeName})...")
                                    )
                                }
                                continue
                            } else {
                                _aiSubtitleState.update {
                                    it.copy(
                                        status = AiSubtitleStatus.Error(
                                            "No subtitle track found. Tap CC to load a subtitle file for AI Sub."
                                        )
                                    )
                                }
                            }
                            delay(350L)
                            continue
                        }
                        emptyEmbeddedWaitCycles = 0

                        val nowMs = PlayerManager.getCurrentPositionMs().coerceAtLeast(pb.positionMs)
                        val trackCacheKey = "$videoUri|$activeSubKey"
                        val sourceLangHint: String? = when {
                            pb.useExternalSubtitle && pb.externalSubtitleTrack != null ->
                                pb.externalSubtitleTrack.title
                            else -> {
                                val selectedEmb = pb.embeddedSubtitleTracks.firstOrNull { it.isSelected }
                                selectedEmb?.language?.takeIf { it.isNotBlank() }
                                    ?: selectedEmb?.label?.takeIf { it.isNotBlank() }
                                    ?: pb.extractedEmbeddedTracks.firstOrNull()?.let { it.language ?: it.label }
                                    ?: pb.extractedEmbeddedSubtitleTrack?.title
                            }
                        }

                        val alreadyTranslatedStarts = _aiSubtitleState.value.cues.mapTo(HashSet()) { it.startMs }
                        val windowStartIdx = sourceCues.indexOfFirst { it.endMs >= nowMs - 1_500L }
                            .takeIf { it >= 0 } ?: 0

                        // Stage 1: Ultra-fast 3-cue priority window right around exact live playback position
                        val immediateWindow = sourceCues.drop(windowStartIdx).take(3)
                        val pendingImmediate = immediateWindow.filter { it.startMs !in alreadyTranslatedStarts }

                        if (pendingImmediate.isNotEmpty()) {
                            val batchSig = "tr:$trackCacheKey:${targetLang.code}:${pendingImmediate.first().startMs}:${pendingImmediate.last().startMs}:${pendingImmediate.size}"
                            if (aiProcessedChunks.add(batchSig)) {
                                if (_aiSubtitleState.value.cues.isEmpty()) {
                                    _aiSubtitleState.update {
                                        it.copy(status = AiSubtitleStatus.Generating("AI Sub • ${targetLang.nativeName}..."))
                                    }
                                }
                                val result = AiSubtitleEngine.translateSubtitleBatch(
                                    sourceCues = pendingImmediate,
                                    targetLanguage = targetLang,
                                    previousContext = recentContext,
                                    videoCacheKey = trackCacheKey,
                                    sourceLanguageHint = sourceLangHint,
                                    onStatusUpdate = { detail ->
                                        if (_aiSubtitleState.value.cues.isEmpty()) {
                                            _aiSubtitleState.update { st ->
                                                if (st.enabled) st.copy(status = AiSubtitleStatus.Generating(detail)) else st
                                            }
                                        }
                                    }
                                )
                                result.onSuccess { translated ->
                                    mergeAiSubtitleCues(translated, "AI Sub • ${targetLang.nativeName}")
                                }.onFailure { err ->
                                    aiProcessedChunks.remove(batchSig)
                                    Log.e("MsPlayerViewModel", "AI Sub translate failed", err)
                                    _aiSubtitleState.update {
                                        it.copy(status = AiSubtitleStatus.Error(err.localizedMessage ?: "AI Sub failed"))
                                    }
                                    delay(1_200L)
                                }
                            }
                        } else {
                            // Stage 2: Nimble 10-cue lookahead prefetch so seeking NEVER stalls waiting on huge batches
                            val nextWindow = sourceCues.drop(windowStartIdx + 3).take(10)
                            val pendingNext = nextWindow.filter { it.startMs !in alreadyTranslatedStarts }
                            if (pendingNext.isNotEmpty()) {
                                val nextSig = "tr:$trackCacheKey:${targetLang.code}:${pendingNext.first().startMs}:${pendingNext.last().startMs}:${pendingNext.size}"
                                if (aiProcessedChunks.add(nextSig)) {
                                    val result = AiSubtitleEngine.translateSubtitleBatch(
                                        sourceCues = pendingNext,
                                        targetLanguage = targetLang,
                                        previousContext = recentContext,
                                        videoCacheKey = trackCacheKey,
                                        sourceLanguageHint = sourceLangHint
                                    )
                                    result.onSuccess { translated ->
                                        mergeAiSubtitleCues(translated, "AI Sub • ${targetLang.nativeName}")
                                    }.onFailure { err ->
                                        aiProcessedChunks.remove(nextSig)
                                        Log.e("MsPlayerViewModel", "AI Sub prefetch failed", err)
                                    }
                                }
                            }
                        }
                    } else if (!pb.isVaultVideo) {
                        // MODE 2: Voice AI — Listens directly to video voice & translates live (local + direct + HLS/DASH streams)
                        com.example.player.LiveAudioCaptureBuffer.setSession(videoUri, enabled = true)
                        val chunkDuration = AiSubtitleEngine.AUDIO_CHUNK_DURATION_MS
                        val currentPosMs = PlayerManager.getCurrentPositionMs().coerceAtLeast(pb.positionMs)
                        val chunkIdx = (currentPosMs / chunkDuration).coerceAtLeast(0L)
                        val chunkKey = "au:$videoUri:${targetLang.code}:$chunkIdx"
                        val httpHeaders = if (pb.isOnline) PlayerManager.currentHttpHeaders() else emptyMap()
                        if (aiProcessedChunks.add(chunkKey)) {
                            val startMs = chunkIdx * chunkDuration
                            _aiSubtitleState.update {
                                it.copy(status = AiSubtitleStatus.Generating("Voice AI • Listening to voice (${targetLang.nativeName})..."))
                            }
                            val result = AiSubtitleEngine.transcribeVideoAudioChunk(
                                context = getApplication(),
                                videoUriString = videoUri,
                                chunkStartMs = startMs,
                                chunkDurationMs = chunkDuration,
                                targetLanguage = targetLang,
                                previousContext = recentContext,
                                httpHeaders = httpHeaders
                            )
                            result.onSuccess { generated ->
                                mergeAiSubtitleCues(generated, "Voice AI • ${targetLang.nativeName}")
                            }.onFailure { err ->
                                aiProcessedChunks.remove(chunkKey)
                                if (err is com.example.ai.AudioCapturePendingException) {
                                    _aiSubtitleState.update {
                                        it.copy(status = AiSubtitleStatus.Generating("Voice AI • Listening to audio (${targetLang.nativeName})..."))
                                    }
                                    delay(1_500L)
                                } else {
                                    Log.e("MsPlayerViewModel", "Voice AI failed", err)
                                    val isAppCheckBlocked = err is com.example.ai.AppCheckBlockedException ||
                                        err.message.orEmpty().contains("App Check", ignoreCase = true)
                                    val latestPb = PlayerManager.state.value
                                    val canFallbackToEmbeddedSub = latestPb.syncableCues.isNotEmpty() ||
                                        latestPb.embeddedSubtitleTracks.isNotEmpty()
                                    if (isAppCheckBlocked && canFallbackToEmbeddedSub) {
                                        aiProcessedChunks.clear()
                                        com.example.player.LiveAudioCaptureBuffer.setSession(videoUri, enabled = false)
                                        _aiSubtitleState.update {
                                            it.copy(
                                                mode = AiSubtitleMode.AI_SUB,
                                                status = AiSubtitleStatus.Generating(
                                                    "AI Sub • Switching to On-Device AI (${targetLang.nativeName})..."
                                                )
                                            )
                                        }
                                        _toastMessages.tryEmit("Switched to AI Sub (On-Device AI) for live ${targetLang.nativeName} subtitles")
                                    } else {
                                        _aiSubtitleState.update {
                                            it.copy(
                                                status = AiSubtitleStatus.Error(
                                                    if (isAppCheckBlocked) {
                                                        "Voice AI verification failed. Ensure internet & Release/signed APK, or load a subtitle file for offline AI Sub."
                                                    } else {
                                                        err.localizedMessage ?: "Voice AI failed"
                                                    }
                                                )
                                            )
                                        }
                                        delay(if (isAppCheckBlocked) 7_000L else 4_000L)
                                    }
                                }
                            }
                        } else {
                            // Pre-fetch next 18s voice clip ahead of playback for zero-gap live translation
                            val nextIdx = chunkIdx + 1L
                            val nextStartMs = nextIdx * chunkDuration
                            val withinDuration = pb.durationMs <= 0L || nextStartMs < pb.durationMs
                            val nextKey = "au:$videoUri:${targetLang.code}:$nextIdx"
                            if (withinDuration && currentPosMs >= (nextStartMs - 8_000L) && aiProcessedChunks.add(nextKey)) {
                                val result = AiSubtitleEngine.transcribeVideoAudioChunk(
                                    context = getApplication(),
                                    videoUriString = videoUri,
                                    chunkStartMs = nextStartMs,
                                    chunkDurationMs = chunkDuration,
                                    targetLanguage = targetLang,
                                    previousContext = recentContext,
                                    httpHeaders = httpHeaders
                                )
                                result.onSuccess { generated ->
                                    mergeAiSubtitleCues(generated, "Voice AI • ${targetLang.nativeName}")
                                }.onFailure { err ->
                                    aiProcessedChunks.remove(nextKey)
                                    if (err !is com.example.ai.AudioCapturePendingException) {
                                        Log.e("MsPlayerViewModel", "Voice AI prefetch failed", err)
                                    }
                                }
                            }
                        }
                    } else {
                        _aiSubtitleState.update {
                            it.copy(status = AiSubtitleStatus.Error("Private Lock Folder videos stay 100% offline. Load a subtitle file to use AI Sub."))
                        }
                        delay(5_000L)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.e("MsPlayerViewModel", "AI subtitle loop error", e)
                    _aiSubtitleState.update {
                        it.copy(status = AiSubtitleStatus.Error(e.localizedMessage ?: "AI subtitle error"))
                    }
                    delay(2_000L)
                }
                delay(300L)
            }
        }
    }

    private fun mergeAiSubtitleCues(
        newCues: List<com.example.subtitle.SubtitleCue>,
        modeLabel: String
    ) {
        _aiSubtitleState.update { current ->
            val merged = (current.cues + newCues)
                .distinctBy { "${it.startMs}_${it.endMs}_${it.cleanText}" }
                .sortedBy { it.startMs }
            current.copy(
                cues = merged,
                status = AiSubtitleStatus.Active(modeLabel = modeLabel, cueCount = merged.size)
            )
        }
    }
    fun seekTo(ms: Long) = PlayerManager.seekTo(ms)
    fun seekRelative(deltaMs: Long) = PlayerManager.seekRelative(deltaMs)
    fun setPlaybackSpeed(speed: Float) = PlayerManager.setPlaybackSpeed(speed)
    fun cycleAspectRatio() = PlayerManager.cycleAspectRatio()
    fun selectAudioTrack(opt: MediaTrackOption) = PlayerManager.selectAudioTrack(opt)
    fun disableSubtitles() = PlayerManager.disableSubtitles()

    fun selectEmbeddedSubtitle(opt: MediaTrackOption) {
        viewModelScope.launch {
            val videoUri = PlayerManager.state.value.currentUri
            val key = "embedded:${opt.id}"
            val saved = videoUri?.let { mediaRepo.getSubtitleSync(it, key) }
            PlayerManager.selectEmbeddedSubtitleTrack(opt, initialOffsetMs = saved?.offsetMs ?: 0L)
            refreshAiSubtitlesForActiveTrack("Translating ${opt.label}...")
        }
    }

    fun selectLoadedExternalSubtitle() {
        viewModelScope.launch {
            val st = PlayerManager.state.value
            val ext = st.externalSubtitleTrack ?: return@launch
            val videoUri = st.currentUri
            val key = ext.sourceUri?.let { "file:$it" } ?: "title:${ext.title}"
            val saved = videoUri?.let { mediaRepo.getSubtitleSync(it, key) }
            PlayerManager.attachExternalSubtitle(ext, initialOffsetMs = saved?.offsetMs ?: 0L)
            refreshAiSubtitlesForActiveTrack("Translating ${ext.title}...")
        }
    }

    // Preferences updates
    fun setDarkTheme(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDarkTheme(enabled) }
    fun setLanguage(language: AppLanguage) = viewModelScope.launch { prefsRepo.setLanguage(language) }
    fun setDefaultSpeed(speed: Float) = viewModelScope.launch { prefsRepo.setDefaultSpeed(speed) }
    fun setSubtitleFontSize(sizeSp: Float) = viewModelScope.launch { prefsRepo.setSubtitleFontSize(sizeSp) }
    fun setSubtitleTextColor(argb: Long) = viewModelScope.launch { prefsRepo.setSubtitleTextColor(argb) }
    fun setSubtitleBgOpacity(opacity: Float) = viewModelScope.launch { prefsRepo.setSubtitleBgOpacity(opacity) }
    fun setSubtitleBottomPadding(dp: Float) = viewModelScope.launch { prefsRepo.setSubtitleBottomPadding(dp) }
    fun setBrightnessGesture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBrightnessGesture(enabled) }
    fun setVolumeGesture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setVolumeGesture(enabled) }
    fun setPinchZoomGesture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setPinchZoomGesture(enabled) }
    fun setTwoFingerSpeedGesture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setTwoFingerSpeedGesture(enabled) }
    fun setSwipeSeekGesture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setSwipeSeekGesture(enabled) }
    fun setDoubleTapPlayPauseGesture(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDoubleTapPlayPauseGesture(enabled) }
    fun setDoubleTapSeekSeconds(sec: Int) = viewModelScope.launch { prefsRepo.setDoubleTapSeekSeconds(sec) }
    fun setBackgroundPlayback(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBackgroundPlayback(enabled) }
    fun setAutoPip(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoPip(enabled) }
    fun setPrivateMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setPrivateMode(enabled) }
    fun setAudioPlayerTheme(theme: AudioPlayerTheme) = viewModelScope.launch { prefsRepo.setAudioPlayerTheme(theme) }
    fun setVideoDisplayMode(mode: VideoDisplayMode) {
        prefsRepo.saveVideoDisplayModeSync(mode)
        viewModelScope.launch { prefsRepo.setVideoDisplayMode(mode) }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            mediaRepo.clearAllHistory()
            _toastMessages.tryEmit("Watch history cleared")
        }
    }

    fun removeFromRecentHistory(video: VideoRecordEntity) {
        viewModelScope.launch {
            mediaRepo.clearHistoryForUri(video.uri)
            _toastMessages.tryEmit("Removed from Recent")
        }
    }

    fun removeMultipleFromRecentHistory(videos: List<VideoRecordEntity>) {
        if (videos.isEmpty()) return
        viewModelScope.launch {
            mediaRepo.clearHistoryForUris(videos.map { it.uri })
            _toastMessages.tryEmit("Removed ${videos.size} item(s) from Recent")
        }
    }

    fun clearAllSubtitleSyncs() {
        viewModelScope.launch {
            mediaRepo.clearAllSubtitleSyncs()
            PlayerManager.resetSubtitleOffset()
            _toastMessages.tryEmit("Subtitle delays reset")
        }
    }

    // --- Smart Auto Pause & Sleep Guard Actions ---

    fun refreshSleepGuardCapabilities() {
        SleepGuardManager.refreshSystemCapabilities(getApplication())
    }

    fun onDeviceAdminResult() {
        val granted = SleepGuardManager.autoEnableDeviceLockIfGranted(getApplication())
        if (granted) {
            _toastMessages.tryEmit("Phone Screen Lock enabled! Your screen will lock automatically on Auto Pause.")
        } else {
            _toastMessages.tryEmit("Screen Lock permission not enabled. In-app Sleep Guard Lock remains active.")
        }
    }

    fun testSleepGuardScreenLock() {
        val locked = SleepGuardManager.lockScreenNow(getApplication())
        if (!locked) {
            _toastMessages.tryEmit("Enable Screen Lock (Device Admin) permission first.")
        }
    }

    fun updateSleepGuardConfig(
        activeDurationHours: Int? = null,
        intervalMinutes: Int? = null,
        autoLockPlayerOnPause: Boolean? = null,
        dimScreenOnPause: Boolean? = null,
        lockDeviceScreenOnPause: Boolean? = null,
        screenLockDelaySeconds: Int? = null
    ) {
        SleepGuardManager.updateSettings(
            context = getApplication(),
            activeDurationHours = activeDurationHours,
            intervalMinutes = intervalMinutes,
            autoLockPlayerOnPause = autoLockPlayerOnPause,
            dimScreenOnPause = dimScreenOnPause,
            lockDeviceScreenOnPause = lockDeviceScreenOnPause,
            screenLockDelaySeconds = screenLockDelaySeconds
        )
    }

    fun startSleepGuard() {
        SleepGuardManager.startSleepGuard(getApplication())
        val st = SleepGuardManager.state.value
        _toastMessages.tryEmit(
            "Sleep Guard ON: ${st.activeDurationHours}h active • auto-pause every ${st.intervalMinutes}m"
        )
    }

    fun stopSleepGuard() {
        SleepGuardManager.stopSleepGuard(getApplication())
        _toastMessages.tryEmit("Smart Auto Pause & Sleep Guard turned off")
    }

    fun pauseSleepGuardTimer() = SleepGuardManager.pauseTimer(getApplication())
    fun resumeSleepGuardTimer() = SleepGuardManager.resumeTimer(getApplication())
    fun unlockSleepGuardLock() = SleepGuardManager.unlockSleepGuardPlayerLock()

    // --- Private Lock Folder / Encrypted Vault Actions ---

    fun setupVaultLock(
        method: VaultLockMethod,
        rawSecret: String,
        enableFingerprint: Boolean,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val res = vaultManager.setupVaultLock(method, rawSecret, enableFingerprint)
            if (res.isSuccess) {
                _toastMessages.tryEmit("Lock Folder secured successfully")
            }
            onResult(res)
        }
    }

    fun authenticateVault(rawSecret: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val res = vaultManager.authenticateWithSecret(rawSecret)
            onResult(res)
        }
    }

    fun changeVaultLock(
        currentSecret: String,
        newMethod: VaultLockMethod,
        newSecret: String,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val res = vaultManager.changeVaultLock(currentSecret, newMethod, newSecret)
            if (res.isSuccess) {
                _toastMessages.tryEmit("Lock Folder security updated")
            }
            onResult(res)
        }
    }

    fun setVaultFingerprintEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val res = vaultManager.setFingerprintEnabled(enabled)
            res.onSuccess {
                _toastMessages.tryEmit(if (enabled) "Fingerprint unlock enabled" else "Fingerprint unlock disabled")
            }
        }
    }

    fun lockVaultSession() {
        PlayerManager.stopAndClearIfVault()
        vaultManager.lockSession()
    }

    fun resetVaultCompletely() {
        viewModelScope.launch {
            PlayerManager.stopAndClearIfVault()
            vaultManager.resetVaultCompletelyByUserChoice()
            _toastMessages.tryEmit("Lock Folder has been reset")
        }
    }

    fun openVaultVideo(item: VaultItem) {
        if (!vaultManager.uiState.value.isUnlocked) {
            _toastMessages.tryEmit("Unlock Lock Folder first to play private videos.")
            return
        }
        MusicPlayerManager.pause()
        val prefs = preferences.value
        // STRICT SECURITY: Never record vault video in Room, Recent, Favorites, or Subtitle DB
        PlayerManager.prepareAndPlay(
            context = getApplication(),
            uriString = item.vaultUri,
            title = item.title,
            folderName = "Lock Folder",
            sizeBytes = item.sizeBytes,
            mimeType = item.mimeType,
            isOnline = false,
            startPositionMs = 0L,
            defaultSpeed = prefs.defaultPlaybackSpeed,
            savedOffsetMs = 0L,
            restoredExternalSub = null
        )
    }

    private fun stopPlaybackIfTargetLoaded(targetUris: List<String>) {
        val currentUriStr = PlayerManager.state.value.currentUri ?: return
        val currentId = runCatching { LocalVideoScanner.extractMediaStoreVideoId(Uri.parse(currentUriStr)) }.getOrNull()
        val matches = targetUris.any { uriStr ->
            if (uriStr == currentUriStr) return@any true
            if (currentId != null) {
                val targetId = runCatching { LocalVideoScanner.extractMediaStoreVideoId(Uri.parse(uriStr)) }.getOrNull()
                targetId == currentId
            } else {
                false
            }
        }
        if (matches) {
            PlayerManager.stopVideoPlayback(getApplication())
        }
    }

    fun moveVideosToVault(videos: List<VideoRecordEntity>) {
        stopPlaybackIfTargetLoaded(videos.map { it.uri })
        viewModelScope.launch {
            when (val outcome = vaultManager.beginMoveVideosToVault(videos)) {
                is VaultMoveOutcome.Success -> {
                    purgeMovedVideosFromPublicCaches(outcome.movedUris)
                    _toastMessages.tryEmit("Moved ${outcome.movedCount} video(s) into Lock Folder")
                }
                is VaultMoveOutcome.NeedsDeletePermission -> {
                    // Handled automatically by MainActivity launching Android's official MediaStore delete confirmation dialog
                }
                is VaultMoveOutcome.Cancelled -> {
                    _toastMessages.tryEmit("Move cancelled — original videos kept safe.")
                }
                is VaultMoveOutcome.Failed -> {
                    _toastMessages.tryEmit(outcome.reason)
                }
            }
        }
    }

    fun cancelVaultMove() {
        vaultManager.cancelOngoingMove()
    }

    fun tryMarkVaultDeleteDispatched(requestId: String): Boolean {
        return vaultManager.tryMarkDeleteConfirmationDispatched(requestId)
    }

    fun onVaultDeletePermissionResult(resultCode: Int) {
        viewModelScope.launch {
            when (val outcome = vaultManager.finalizePendingMoveAfterPermission(resultCode)) {
                is VaultMoveOutcome.Success -> {
                    purgeMovedVideosFromPublicCaches(outcome.movedUris)
                    _toastMessages.tryEmit("Moved ${outcome.movedCount} video(s) into Lock Folder")
                }
                is VaultMoveOutcome.Cancelled -> {
                    _toastMessages.tryEmit("Move cancelled — original videos kept safe.")
                }
                is VaultMoveOutcome.Failed -> {
                    _toastMessages.tryEmit(outcome.reason)
                }
                is VaultMoveOutcome.NeedsDeletePermission -> Unit
            }
        }
    }

    fun onVaultDeleteLaunchFailed(reason: String) {
        viewModelScope.launch {
            val outcome = vaultManager.failPendingMoveOnLaunchError(reason)
            if (outcome is VaultMoveOutcome.Failed) {
                _toastMessages.tryEmit(outcome.reason)
            }
        }
    }

    private suspend fun purgeMovedVideosFromPublicCaches(uris: List<String>) {
        for (u in uris) {
            VideoThumbnailCache.evict(u)
            mediaRepo.deleteVideoRecord(u)
        }
        mediaRepo.syncDeviceMemoryVideos()
    }

    fun restoreVaultItems(items: List<VaultItem>) {
        viewModelScope.launch {
            val res = vaultManager.restoreVaultItemsToPublicStorage(items)
            res.onSuccess { count ->
                mediaRepo.syncDeviceMemoryVideos()
                _toastMessages.tryEmit("Restored $count video(s) to phone Movies/MS Player Restored")
            }.onFailure { err ->
                _toastMessages.tryEmit("Restore failed: ${err.localizedMessage ?: "Storage error"}")
            }
        }
    }

    fun deleteVaultItemsPermanently(items: List<VaultItem>) {
        viewModelScope.launch {
            val currentUri = PlayerManager.state.value.currentUri
            if (items.any { it.vaultUri == currentUri }) {
                PlayerManager.stopAndClearIfVault()
            }
            val res = vaultManager.deleteVaultItems(items)
            res.onSuccess { count ->
                _toastMessages.tryEmit("Deleted $count private video(s)")
            }.onFailure { err ->
                _toastMessages.tryEmit(err.localizedMessage ?: "Delete failed")
            }
        }
    }

    // --- Theme Preset, Multi-Color Mixer & Gallery Theme Background ---

    fun setThemePreset(preset: AppThemePreset) {
        viewModelScope.launch {
            prefsRepo.setThemePreset(preset)
        }
    }

    fun setCustomThemeColors(colorArgbs: List<Long>) {
        viewModelScope.launch {
            prefsRepo.setCustomThemeColors(colorArgbs)
        }
    }

    fun importGalleryThemeBackground(uri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                try {
                    val app = getApplication<Application>()
                    val target = File(app.filesDir, "ms_gallery_theme_bg_${System.currentTimeMillis()}.jpg")
                    // Clean up older theme bg copies
                    app.filesDir.listFiles { f -> f.name.startsWith("ms_gallery_theme_bg_") }
                        ?.forEach { old -> runCatching { old.delete() } }
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { output ->
                            input.copyTo(output)
                        }
                    } ?: return@withContext null
                    if (target.exists() && target.length() > 0L) target.absolutePath else null
                } catch (e: Exception) {
                    Log.e("MsPlayerViewModel", "Failed to copy gallery theme image", e)
                    null
                }
            }
            if (savedPath != null) {
                prefsRepo.setGalleryThemeBgPath(savedPath)
                _toastMessages.tryEmit("Gallery theme applied!")
            } else {
                _toastMessages.tryEmit("Could not load selected gallery photo.")
            }
        }
    }

    fun clearGalleryThemeBackground() {
        viewModelScope.launch {
            val existing = preferences.value.galleryThemeBgPath
            if (!existing.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching { File(existing).delete() }
                }
            }
            prefsRepo.setGalleryThemeBgPath(null)
            _toastMessages.tryEmit("Gallery background removed")
        }
    }

    fun setGalleryThemeBgDimAlpha(alpha: Float) {
        viewModelScope.launch {
            prefsRepo.setGalleryThemeBgDimAlpha(alpha)
        }
    }

    // --- Real Storage File Deletion (Never removes DB only; confirms actual file deleted!) ---

    fun requestDeleteOriginalVideo(video: VideoRecordEntity) {
        stopPlaybackIfTargetLoaded(listOf(video.uri))
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                StorageFileDeleter.deleteOriginalStorageFile(
                    context = getApplication(),
                    uriString = video.uri,
                    title = video.title
                )
            }
            handleStorageDeleteOutcome(outcome, video.title)
        }
    }

    fun requestDeleteMultipleVideos(videos: List<VideoRecordEntity>) {
        if (videos.isEmpty()) return
        if (videos.size == 1) {
            requestDeleteOriginalVideo(videos.first())
            return
        }
        stopPlaybackIfTargetLoaded(videos.map { it.uri })
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                StorageFileDeleter.deleteMultipleOriginalStorageFiles(
                    context = getApplication(),
                    items = videos.map { it.uri to it.title }
                )
            }
            handleStorageDeleteOutcome(outcome, "${videos.size} videos")
        }
    }

    fun requestDeleteAudioTrack(track: AudioTrack) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                StorageFileDeleter.deleteOriginalStorageFile(
                    context = getApplication(),
                    uriString = track.uri,
                    title = track.title
                )
            }
            when (outcome) {
                is StorageDeleteOutcome.Deleted -> {
                    MusicPlayerManager.removeFromCurrentQueue(track.uri)
                    _audioTracks.value = _audioTracks.value.filterNot { it.uri == track.uri }
                    _toastMessages.tryEmit("Deleted \"${track.title}\" from device storage")
                }
                is StorageDeleteOutcome.NeedsSystemConfirmation -> {
                    _pendingStorageDelete.value = outcome
                }
                is StorageDeleteOutcome.Failed -> {
                    _toastMessages.tryEmit(outcome.reason)
                }
            }
        }
    }

    fun tryMarkStorageDeleteDispatched(requestId: String): Boolean {
        return dispatchedStorageDeleteIds.add(requestId)
    }

    fun onStorageDeletePermissionResult(resultCode: Int) {
        val pending = _pendingStorageDelete.value ?: return
        _pendingStorageDelete.value = null
        dispatchedStorageDeleteIds.remove(pending.requestId)
        val stagedTrash = stagedTrashByDeleteRequestId.remove(pending.requestId)
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                if (pending.batchUris.size > 1 || pending.alreadyDeletedUris.isNotEmpty()) {
                    StorageFileDeleter.finalizeBatchAfterSystemConfirmation(
                        context = getApplication(),
                        batchUris = pending.batchUris,
                        batchOriginalRecordUris = pending.batchOriginalRecordUris,
                        alreadyDeletedUris = pending.alreadyDeletedUris,
                        resultCode = resultCode
                    )
                } else {
                    StorageFileDeleter.finalizeAfterSystemConfirmation(
                        context = getApplication(),
                        uriString = pending.uri,
                        originalRecordUri = pending.originalRecordUri,
                        resultCode = resultCode
                    )
                }
            }
            handleStorageDeleteOutcome(outcome, pending.title, stagedTrash)
        }
    }

    fun onStorageDeleteLaunchFailed(reason: String) {
        val pending = _pendingStorageDelete.value ?: return
        _pendingStorageDelete.value = null
        dispatchedStorageDeleteIds.remove(pending.requestId)
        val stagedTrash = stagedTrashByDeleteRequestId.remove(pending.requestId)
        if (!stagedTrash.isNullOrEmpty()) {
            videoTrashManager.rollbackStagedTrashBatch(stagedTrash)
        }
        _toastMessages.tryEmit(
            "Could not open Android's delete confirmation dialog ($reason). Original file preserved."
        )
    }

    private suspend fun handleStorageDeleteOutcome(
        outcome: StorageDeleteOutcome,
        title: String,
        stagedTrashItems: List<TrashedVideoItem>? = null
    ) {
        when (outcome) {
            is StorageDeleteOutcome.Deleted -> {
                val deletedUris = outcome.uris.toSet()
                if (PlayerManager.state.value.currentUri in deletedUris) {
                    PlayerManager.pause()
                }
                val currentMusicUri = MusicPlayerManager.state.value.currentTrack?.uri
                if (currentMusicUri != null && currentMusicUri in deletedUris) {
                    MusicPlayerManager.removeFromCurrentQueue(currentMusicUri)
                }
                for (u in deletedUris) {
                    VideoThumbnailCache.evict(u)
                    mediaRepo.deleteVideoRecord(u)
                    videoPlaylistManager.removeVideoFromAllPlaylists(u)
                }
                _audioTracks.value = _audioTracks.value.filterNot { it.uri in deletedUris }
                mediaRepo.syncDeviceMemoryVideos()
                if (!stagedTrashItems.isNullOrEmpty()) {
                    videoTrashManager.commitStagedTrashBatch(stagedTrashItems)
                    _toastMessages.tryEmit("Moved \"$title\" to Trash File (recoverable for 30 days)")
                } else {
                    _toastMessages.tryEmit("Permanently deleted \"$title\" from device storage")
                }
            }
            is StorageDeleteOutcome.NeedsSystemConfirmation -> {
                if (!stagedTrashItems.isNullOrEmpty()) {
                    stagedTrashByDeleteRequestId[outcome.requestId] = stagedTrashItems
                }
                _pendingStorageDelete.value = outcome
            }
            is StorageDeleteOutcome.Failed -> {
                if (!stagedTrashItems.isNullOrEmpty()) {
                    videoTrashManager.rollbackStagedTrashBatch(stagedTrashItems)
                }
                _toastMessages.tryEmit(outcome.reason)
            }
        }
    }

    // --- Recoverable Trash File / Recycle Bin ---

    fun moveVideoToTrash(video: VideoRecordEntity) {
        moveMultipleVideosToTrash(listOf(video))
    }

    fun moveMultipleVideosToTrash(videos: List<VideoRecordEntity>) {
        if (videos.isEmpty()) return
        stopPlaybackIfTargetLoaded(videos.map { it.uri })
        viewModelScope.launch {
            _toastMessages.tryEmit(
                if (videos.size == 1) "Moving \"${videos.first().title}\" to Trash..."
                else "Moving ${videos.size} videos to Trash..."
            )
            val staged = mutableListOf<TrashedVideoItem>()
            for (v in videos) {
                val item = videoTrashManager.stageCopyToTrash(v)
                if (item != null) staged.add(item)
            }
            if (staged.isEmpty()) {
                _toastMessages.tryEmit("Could not copy video into Trash. Original file kept safe.")
                return@launch
            }
            val label = if (videos.size == 1) videos.first().title else "${videos.size} videos"
            val outcome = withContext(Dispatchers.IO) {
                if (videos.size == 1) {
                    StorageFileDeleter.deleteOriginalStorageFile(
                        context = getApplication(),
                        uriString = videos.first().uri,
                        title = videos.first().title
                    )
                } else {
                    StorageFileDeleter.deleteMultipleOriginalStorageFiles(
                        context = getApplication(),
                        items = videos.map { it.uri to it.title }
                    )
                }
            }
            handleStorageDeleteOutcome(outcome, label, stagedTrashItems = staged)
        }
    }

    fun restoreTrashedVideo(item: TrashedVideoItem) {
        viewModelScope.launch {
            val restored = videoTrashManager.restoreFromTrash(item)
            if (restored != null) {
                mediaRepo.syncDeviceMemoryVideos()
                _toastMessages.tryEmit("Restored \"${item.originalTitle}\" to Movies/${VideoTrashManager.RESTORED_SUBFOLDER}")
            } else {
                _toastMessages.tryEmit("Could not restore \"${item.originalTitle}\"")
            }
        }
    }

    fun deleteTrashedVideoPermanently(id: String) {
        viewModelScope.launch {
            val ok = videoTrashManager.deletePermanentlyFromTrash(id)
            if (ok) _toastMessages.tryEmit("Deleted permanently from Trash")
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val count = videoTrashManager.emptyTrash()
            _toastMessages.tryEmit(
                if (count > 0) "Emptied Trash ($count video(s) permanently removed)"
                else "Trash is already empty"
            )
        }
    }

    // --- Video Playlists ---

    fun createVideoPlaylist(name: String, initialVideoUri: String? = null) {
        val created = videoPlaylistManager.createPlaylist(name, initialVideoUri)
        if (created != null) {
            val msg = if (initialVideoUri != null) {
                "Created playlist \"${created.name}\" & added video"
            } else {
                "Created playlist \"${created.name}\""
            }
            _toastMessages.tryEmit(msg)
        }
    }

    fun deleteVideoPlaylist(playlistId: String) {
        videoPlaylistManager.deletePlaylist(playlistId)
        _toastMessages.tryEmit("Video playlist deleted")
    }

    fun addVideoToPlaylist(playlistId: String, videoUri: String) {
        val added = videoPlaylistManager.addVideoToPlaylist(playlistId, videoUri)
        _toastMessages.tryEmit(if (added) "Added video to playlist" else "Video is already in this playlist")
    }

    fun addVideosToPlaylist(playlistId: String, videos: List<VideoRecordEntity>) {
        if (videos.isEmpty()) return
        var addedCount = 0
        videos.forEach { v ->
            if (videoPlaylistManager.addVideoToPlaylist(playlistId, v.uri)) {
                addedCount++
            }
        }
        _toastMessages.tryEmit(
            if (addedCount > 0) "Added $addedCount video(s) to playlist" else "Selected videos are already in this playlist"
        )
    }

    fun createVideoPlaylistWithVideos(name: String, videos: List<VideoRecordEntity>) {
        val first = videos.firstOrNull()
        val created = videoPlaylistManager.createPlaylist(name, first?.uri) ?: return
        videos.drop(1).forEach { v ->
            videoPlaylistManager.addVideoToPlaylist(created.id, v.uri)
        }
        _toastMessages.tryEmit("Created \"${created.name}\" with ${videos.size} video(s)")
    }

    fun removeVideoFromPlaylist(playlistId: String, videoUri: String) {
        videoPlaylistManager.removeVideoFromPlaylist(playlistId, videoUri)
        _toastMessages.tryEmit("Removed video from playlist")
    }

    // --- Video Three-Dot Utilities (Convert to MP3, Save More Space, Rename, File Info, Share) ---

    fun convertVideoToMp3(video: VideoRecordEntity) {
        videoUtilityEngine.convertVideoToAudio(video) {
            refreshDeviceAudio(silent = true)
            _toastMessages.tryEmit("Saved audio in Music/${VideoUtilityEngine.AUDIO_EXPORT_SUBFOLDER}")
        }
    }

    fun convertMultipleVideosToMp3(videos: List<VideoRecordEntity>) {
        val queue = videos.filter { !it.isOnline }
        if (queue.isEmpty()) {
            _toastMessages.tryEmit("Select local videos to convert to MP3")
            return
        }
        if (queue.size == 1) {
            convertVideoToMp3(queue.first())
            return
        }
        fun convertAt(index: Int) {
            if (index >= queue.size) {
                refreshDeviceAudio(silent = true)
                _toastMessages.tryEmit("Converted ${queue.size} videos to audio in Music/${VideoUtilityEngine.AUDIO_EXPORT_SUBFOLDER}")
                return
            }
            videoUtilityEngine.convertVideoToAudio(queue[index]) {
                convertAt(index + 1)
            }
        }
        _toastMessages.tryEmit("Converting ${queue.size} videos to audio...")
        convertAt(0)
    }

    fun compressVideoToSaveSpace(video: VideoRecordEntity, preset: SpaceSaverPreset) {
        videoUtilityEngine.compressVideoToSaveSpace(video, preset) {
            viewModelScope.launch {
                mediaRepo.syncDeviceMemoryVideos()
            }
        }
    }

    fun cancelUtilityTask() = videoUtilityEngine.cancelActiveTask()
    fun resetUtilityTaskState() = videoUtilityEngine.resetTaskState()

    suspend fun inspectVideoInfo(video: VideoRecordEntity): VideoMediaInfo {
        return videoUtilityEngine.inspectVideoInfo(video)
    }

    fun renameVideo(video: VideoRecordEntity, newTitle: String) {
        viewModelScope.launch {
            val outcome = videoUtilityEngine.renameVideoFile(video, newTitle)
            handleRenameOutcome(outcome, video.uri)
        }
    }

    fun tryMarkStorageWriteDispatched(requestId: String): Boolean {
        return dispatchedStorageWriteIds.add(requestId)
    }

    fun onStorageWritePermissionResult(resultCode: Int) {
        val pending = _pendingStorageWrite.value ?: return
        _pendingStorageWrite.value = null
        dispatchedStorageWriteIds.remove(pending.requestId)
        viewModelScope.launch {
            val outcome = videoUtilityEngine.finalizeRenameAfterWritePermission(pending, resultCode)
            handleRenameOutcome(outcome, pending.originalRecordUri)
        }
    }

    fun onStorageWriteLaunchFailed(reason: String) {
        val pending = _pendingStorageWrite.value ?: return
        _pendingStorageWrite.value = null
        dispatchedStorageWriteIds.remove(pending.requestId)
        _toastMessages.tryEmit("Could not open rename confirmation ($reason).")
    }

    private suspend fun handleRenameOutcome(outcome: RenameVideoOutcome, originalUri: String) {
        when (outcome) {
            is RenameVideoOutcome.Renamed -> {
                if (outcome.updatedUri != originalUri) {
                    mediaRepo.deleteVideoRecord(originalUri)
                }
                mediaRepo.syncDeviceMemoryVideos()
                _toastMessages.tryEmit("Renamed to \"${outcome.newTitle}\"")
            }
            is RenameVideoOutcome.NeedsWriteConfirmation -> {
                _pendingStorageWrite.value = outcome
            }
            is RenameVideoOutcome.Failed -> {
                _toastMessages.tryEmit(outcome.reason)
            }
        }
    }

    fun shareVideo(video: VideoRecordEntity) {
        val ctx = getApplication<Application>()
        runCatching {
            val uri = Uri.parse(video.uri)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = video.mimeType.ifBlank { "video/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, video.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share \"${video.title}\"").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
        }.onFailure {
            _toastMessages.tryEmit("Could not share this video (${it.localizedMessage ?: "error"})")
        }
    }

    fun shareMultipleVideos(videos: List<VideoRecordEntity>) {
        if (videos.isEmpty()) return
        if (videos.size == 1) {
            shareVideo(videos.first())
            return
        }
        val ctx = getApplication<Application>()
        runCatching {
            val uris = ArrayList<Uri>(videos.map { Uri.parse(it.uri) })
            val sendIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "video/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share ${videos.size} videos").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
        }.onFailure {
            _toastMessages.tryEmit("Could not share selected videos (${it.localizedMessage ?: "error"})")
        }
    }

    // --- Music Library & Playback ---

    fun onAudioPermissionChanged(granted: Boolean) {
        onAudioPermissionResult(granted = granted, permanentlyDenied = false)
    }

    fun refreshDeviceAudio(silent: Boolean = true) {
        val hasPerm = LocalMusicScanner.hasAudioPermission(getApplication())
        _hasAudioPermission.value = hasPerm
        if (!hasPerm) return
        viewModelScope.launch {
            _isScanningAudio.value = true
            try {
                val scanned = withContext(Dispatchers.IO) {
                    LocalMusicScanner.scanDeviceAudio(getApplication())
                }
                _audioTracks.value = scanned
                if (!silent) {
                    _toastMessages.tryEmit("Found ${scanned.size} audio track(s)")
                }
            } finally {
                _isScanningAudio.value = false
            }
        }
    }

    fun playMusicTrack(tracks: List<AudioTrack>, startIndex: Int) {
        MusicPlayerManager.playQueue(getApplication(), tracks, startIndex)
    }

    fun toggleMusicPlayPause() = MusicPlayerManager.togglePlayPause()
    fun playNextMusicTrack() = MusicPlayerManager.playNext(getApplication())
    fun playPreviousMusicTrack() = MusicPlayerManager.playPrevious(getApplication())
    fun seekMusicTo(ms: Long) = MusicPlayerManager.seekTo(ms)
    fun toggleMusicShuffle() = MusicPlayerManager.toggleShuffle()
    fun cycleMusicRepeat() = MusicPlayerManager.cycleRepeatMode()
    fun stopMusicPlayback() = MusicPlayerManager.stopAndClear()

    // --- Audio Sleep Mode ---

    fun startAudioSleepTimer(minutes: Int) {
        MusicPlayerManager.startSleepTimer(minutes)
        _toastMessages.tryEmit("Audio Sleep Timer set for $minutes min")
    }

    fun startAudioSleepEndOfTrack() {
        MusicPlayerManager.startSleepTimerEndOfTrack()
        _toastMessages.tryEmit("Audio will stop after current track")
    }

    fun cancelAudioSleepTimer() {
        MusicPlayerManager.cancelSleepTimer()
        _toastMessages.tryEmit("Audio Sleep Timer cancelled")
    }

    fun createMusicPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            mediaRepo.createMusicPlaylist(name)
            _toastMessages.tryEmit("Playlist \"${name.trim()}\" created")
        }
    }

    fun deleteMusicPlaylist(playlistId: String) {
        viewModelScope.launch {
            mediaRepo.deleteMusicPlaylist(playlistId)
            _toastMessages.tryEmit("Playlist deleted")
        }
    }

    fun addTrackToPlaylist(playlistId: String, audioUri: String) {
        viewModelScope.launch {
            mediaRepo.addTrackToPlaylist(playlistId, audioUri)
            _toastMessages.tryEmit("Added track to playlist")
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, audioUri: String) {
        viewModelScope.launch {
            mediaRepo.removeTrackFromPlaylist(playlistId, audioUri)
        }
    }

    // --- Online Video Downloader ---

    suspend fun probeDownloadQualities(
        rawUrl: String,
        referer: String? = null
    ): com.example.downloader.DownloadQualityProbeResult {
        return downloadManager.probeDownloadQualities(rawUrl, referer)
    }

    fun startVideoDownload(
        rawUrl: String,
        title: String? = null,
        referer: String? = null,
        qualityLabel: String? = null,
        targetTranscodeHeight: Int? = null,
        isAudioOnly: Boolean = false
    ) {
        val result = downloadManager.startDownload(
            rawUrl = rawUrl,
            title = title,
            referer = referer,
            qualityLabel = qualityLabel,
            targetTranscodeHeight = targetTranscodeHeight,
            isAudioOnly = isAudioOnly
        )
        result.onSuccess {
            val qualText = qualityLabel?.let { " ($it)" }.orEmpty()
            val folder = if (isAudioOnly) {
                "Music/${VideoDownloadManager.AUDIO_DOWNLOADS_SUBFOLDER}"
            } else {
                "Movies/${VideoDownloadManager.DOWNLOADS_SUBFOLDER}"
            }
            _toastMessages.tryEmit("Download started$qualText — saving to $folder")
        }.onFailure { err ->
            _toastMessages.tryEmit(err.message ?: "Unable to download this video URL")
        }
    }

    fun selectVideoQuality(option: MediaTrackOption?) {
        PlayerManager.selectVideoQuality(option)
    }

    fun pauseVideoDownload(id: String) = downloadManager.pauseDownload(id)
    fun resumeVideoDownload(id: String) = downloadManager.resumeDownload(id)
    fun cancelVideoDownload(id: String) = downloadManager.cancelDownload(id)
    fun dismissVideoDownload(id: String) = downloadManager.dismissDownload(id)

    fun deleteDownloadedVideo(item: DownloadedVideoEntity) {
        requestDeleteOriginalVideo(
            VideoRecordEntity(
                uri = item.localUri,
                title = item.title,
                folderName = VideoDownloadManager.DOWNLOADS_SUBFOLDER,
                sizeBytes = item.sizeBytes,
                mimeType = item.mimeType
            )
        )
    }

    /**
     * Removes ONLY the entry from the Online Streaming downloads list while keeping
     * the actual downloaded video file 100% safe on device storage / Videos library.
     */
    fun removeDownloadedFromList(item: DownloadedVideoEntity) {
        viewModelScope.launch {
            mediaRepo.removeDownloadedFromListOnly(item.id)
            _toastMessages.tryEmit("Removed from list — video kept safely in your Videos library")
        }
    }

    /**
     * Removes ONLY the saved online link from Online Streaming history (never deletes any video file).
     */
    fun removeOnlineLinkOnly(uri: String) {
        viewModelScope.launch {
            mediaRepo.deleteVideoRecord(uri)
            _toastMessages.tryEmit("Removed link from online history")
        }
    }

    fun removeMultipleOnlineLinks(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            uris.forEach { mediaRepo.deleteVideoRecord(it) }
            _toastMessages.tryEmit("Removed ${uris.size} link(s) from online history")
        }
    }

    // --- Synchronized .LRC Music Lyrics ---

    fun loadLrcFromUri(uri: Uri) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        viewModelScope.launch {
            val rawPair = withContext(Dispatchers.IO) {
                LrcLyricsEngine.readRawTextFromUri(getApplication(), uri)
            }
            if (rawPair == null || rawPair.first.isBlank()) {
                _toastMessages.tryEmit("Could not read selected lyrics file.")
                return@launch
            }
            val (rawText, fileName) = rawPair
            val parsedTimed = withContext(Dispatchers.IO) {
                LrcLyricsEngine.loadFromUri(getApplication(), uri)
            }
            val hasValidSpreadTimestamps = parsedTimed != null &&
                parsedTimed.lines.isNotEmpty() &&
                (parsedTimed.lines.size == 1 || parsedTimed.lines.distinctBy { it.timestampMs }.size > 1)

            if (hasValidSpreadTimestamps && parsedTimed != null) {
                val serialized = LrcLyricsEngine.serializeToLrc(
                    lines = parsedTimed.lines,
                    title = parsedTimed.title ?: track.title,
                    artist = parsedTimed.artist ?: track.artist,
                    album = parsedTimed.album ?: track.album,
                    offsetMs = parsedTimed.offsetMs
                )
                mediaRepo.saveTrackLyrics(track.uri, serialized, parsedTimed.sourceLabel)
                _currentTrackLyrics.value = parsedTimed
                _toastMessages.tryEmit("Loaded ${parsedTimed.lines.size} synced lines from $fileName")
            } else {
                // Plain .txt or untimed lyrics file -> automatically run AI Audio Vocal Sync!
                pasteLyricsText(rawText)
            }
        }
    }

    fun saveEditedLyrics(lines: List<LyricLine>) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        viewModelScope.launch {
            val serialized = LrcLyricsEngine.serializeToLrc(
                lines = lines,
                title = track.title,
                artist = track.artist,
                album = track.album
            )
            mediaRepo.saveTrackLyrics(track.uri, serialized, "Synced Lyrics")
            _currentTrackLyrics.value = ParsedLyrics(
                title = track.title,
                artist = track.artist,
                album = track.album,
                lines = lines.sortedBy { it.timestampMs },
                sourceLabel = "Synced Lyrics"
            )
            _toastMessages.tryEmit("Saved ${lines.size} lyric lines for ${track.title}")
        }
    }

    fun pasteLyricsText(rawText: String) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        val durationMs = MusicPlayerManager.state.value.durationMs.takeIf { it > 0L } ?: track.durationMs
        val lrcAttempt = LrcLyricsEngine.parseLrc(rawText, sourceLabel = "Pasted LRC")
        val hasDistinctTimedLrc = lrcAttempt.lines.isNotEmpty() &&
            (lrcAttempt.lines.size == 1 || lrcAttempt.lines.distinctBy { it.timestampMs }.size > 1)
        if (hasDistinctTimedLrc) {
            // User pasted timed [mm:ss] .LRC lyrics — preserve exact timestamps directly
            viewModelScope.launch {
                val parsed = lrcAttempt.copy(
                    title = lrcAttempt.title ?: track.title,
                    artist = lrcAttempt.artist ?: track.artist,
                    album = lrcAttempt.album ?: track.album
                )
                val serialized = LrcLyricsEngine.serializeToLrc(
                    lines = parsed.lines,
                    title = parsed.title ?: track.title,
                    artist = parsed.artist ?: track.artist,
                    album = parsed.album ?: track.album,
                    offsetMs = parsed.offsetMs
                )
                mediaRepo.saveTrackLyrics(track.uri, serialized, parsed.sourceLabel)
                _currentTrackLyrics.value = parsed
                _toastMessages.tryEmit("Loaded ${parsed.lines.size} timed .LRC lines! Tap AI Sync anytime to re-align with audio.")
            }
            return
        }

        // Plain untimed lyrics -> save cleanly as Lyrics Notes (fast, readable, 1-tap copy)
        val rawLines = if (lrcAttempt.lines.isNotEmpty()) {
            lrcAttempt.lines.map { it.text }
        } else {
            rawText
                .removePrefix("\uFEFF")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .split('\n')
        }.map { it.trim() }.filter { it.isNotEmpty() }

        if (rawLines.isEmpty()) {
            _toastMessages.tryEmit("Please paste at least one line of lyrics.")
            return
        }

        viewModelScope.launch {
            val noteLines = rawLines.map { text -> LyricLine(timestampMs = 0L, text = text) }
            val serialized = LrcLyricsEngine.serializeToLrc(
                lines = noteLines,
                title = track.title,
                artist = track.artist,
                album = track.album
            )
            mediaRepo.saveTrackLyrics(track.uri, serialized, "Lyrics Notes")
            _currentTrackLyrics.value = ParsedLyrics(
                title = track.title,
                artist = track.artist,
                album = track.album,
                offsetMs = 0L,
                lines = noteLines,
                sourceLabel = "Lyrics Notes"
            )
            _aiLyricsSyncState.value = AiLyricsSyncState()
            _toastMessages.tryEmit("Saved lyrics (${noteLines.size} lines) for ${track.title}")
        }
    }

    fun clearCurrentTrackLyrics() {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        viewModelScope.launch {
            mediaRepo.deleteTrackLyrics(track.uri)
            _currentTrackLyrics.value = null
            _aiLyricsSyncState.value = AiLyricsSyncState()
            _toastMessages.tryEmit("Lyrics cleared")
        }
    }

    /**
     * One-tap AI Sync for already-loaded or pasted lyrics:
     * Scans the real audio waveform/vocal-band energy of the playing track, detects vocal intro,
     * instrumental breaks, and outro, and re-aligns every lyric line cleanly!
     */
    fun aiSyncCurrentTrackLyrics() {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        val current = _currentTrackLyrics.value
        if (current == null || current.isEmpty) {
            _toastMessages.tryEmit("Paste or load lyrics first, then tap AI Sync.")
            return
        }
        val durationMs = MusicPlayerManager.state.value.durationMs.takeIf { it > 0L } ?: track.durationMs
        val plainLines = current.lines.map { it.text }

        aiLyricsSyncJob?.cancel()
        aiLyricsSyncJob = viewModelScope.launch {
            _aiLyricsSyncState.value = AiLyricsSyncState(
                isSyncing = true,
                statusText = "AI analyzing audio vocals & beats..."
            )
            try {
                val result = AiLyricsSyncEngine.aiSyncLyrics(
                    context = getApplication(),
                    audioUriString = track.uri,
                    trackTitle = current.title ?: track.title,
                    trackArtist = current.artist ?: track.artist,
                    trackDurationMs = durationMs,
                    rawLinesOrText = plainLines,
                    onProgress = { msg ->
                        _aiLyricsSyncState.value = AiLyricsSyncState(isSyncing = true, statusText = msg)
                    }
                )
                if (result.syncedLines.isEmpty()) {
                    _aiLyricsSyncState.value = AiLyricsSyncState(errorMessage = "Could not align lyrics.")
                    return@launch
                }
                trackVocalProfileCache[track.uri] = result.profile
                _currentTrackVocalProfile.value = result.profile
                val serialized = LrcLyricsEngine.serializeToLrc(
                    lines = result.syncedLines,
                    title = current.title ?: track.title,
                    artist = current.artist ?: track.artist,
                    album = current.album ?: track.album
                )
                mediaRepo.saveTrackLyrics(track.uri, serialized, "AI Synced Lyrics")
                _currentTrackLyrics.value = current.copy(
                    lines = result.syncedLines,
                    offsetMs = 0L,
                    sourceLabel = "AI Synced Lyrics"
                )
                _aiLyricsSyncState.value = AiLyricsSyncState(
                    isSyncing = false,
                    lastSyncSummary = result.summary
                )
                _toastMessages.tryEmit(result.summary)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiLyricsSyncState.value = AiLyricsSyncState(
                    isSyncing = false,
                    errorMessage = e.localizedMessage ?: "AI lyrics sync failed."
                )
                _toastMessages.tryEmit("AI lyrics sync error: ${e.localizedMessage ?: "Try again"}")
            }
        }
    }

    /**
     * Stamps [lineIndex] at the current audio playback position [positionMs] AND intelligently
     * AI-warps all following lines across remaining vocal regions so the rest of the song stays locked!
     */
    fun stampLyricLineNow(lineIndex: Int, positionMs: Long) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        val current = _currentTrackLyrics.value ?: return
        if (lineIndex !in current.lines.indices) return
        val durationMs = MusicPlayerManager.state.value.durationMs.takeIf { it > 0L } ?: track.durationMs
        val cachedProfile = trackVocalProfileCache[track.uri]
        val updated = AiLyricsSyncEngine.realignFromAnchor(
            lines = current.lines,
            anchorIndex = lineIndex,
            anchorPositionMs = positionMs,
            trackDurationMs = durationMs,
            vocalProfile = cachedProfile
        )
        viewModelScope.launch {
            val serialized = LrcLyricsEngine.serializeToLrc(
                lines = updated,
                title = current.title ?: track.title,
                artist = current.artist ?: track.artist,
                album = current.album ?: track.album
            )
            mediaRepo.saveTrackLyrics(track.uri, serialized, "AI Live Synced")
            _currentTrackLyrics.value = current.copy(lines = updated, offsetMs = 0L, sourceLabel = "AI Live Synced")
            _aiLyricsSyncState.value = _aiLyricsSyncState.value.copy(
                lastSyncSummary = "AI Locked from line ${lineIndex + 1} (${LrcLyricsEngine.formatLrcTimestamp(positionMs)})"
            )
        }
    }

    fun aiAnchorLyricLineNow(lineIndex: Int) {
        val posMs = MusicPlayerManager.state.value.positionMs
        stampLyricLineNow(lineIndex, posMs)
        _toastMessages.tryEmit("AI synced line ${lineIndex + 1} & remaining lyrics to current audio!")
    }

    fun shiftCurrentLyricsTiming(deltaMs: Long) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        val current = _currentTrackLyrics.value ?: return
        if (current.isEmpty) return
        val shifted = LrcLyricsEngine.shiftAllTimestamps(current.lines, deltaMs)
        viewModelScope.launch {
            val serialized = LrcLyricsEngine.serializeToLrc(
                lines = shifted,
                title = current.title ?: track.title,
                artist = current.artist ?: track.artist,
                album = current.album ?: track.album
            )
            mediaRepo.saveTrackLyrics(track.uri, serialized, current.sourceLabel)
            _currentTrackLyrics.value = current.copy(lines = shifted, offsetMs = 0L)
        }
    }

    fun setLyricsStartSecond(startSecond: Int) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        val current = _currentTrackLyrics.value ?: return
        if (current.isEmpty) return
        val clampedSec = startSecond.coerceAtLeast(0)
        val reanchored = LrcLyricsEngine.reanchorStartTime(current.lines, clampedSec * 1000L)
        viewModelScope.launch {
            val serialized = LrcLyricsEngine.serializeToLrc(
                lines = reanchored,
                title = current.title ?: track.title,
                artist = current.artist ?: track.artist,
                album = current.album ?: track.album
            )
            mediaRepo.saveTrackLyrics(track.uri, serialized, "Starts at ${clampedSec}s")
            _currentTrackLyrics.value = current.copy(
                lines = reanchored,
                offsetMs = 0L,
                sourceLabel = "Starts at ${clampedSec}s"
            )
            _toastMessages.tryEmit("Lyrics will start running at ${clampedSec}s")
        }
    }

    fun exportCurrentLyricsToUri(targetUri: Uri) {
        val track = MusicPlayerManager.state.value.currentTrack ?: return
        val current = _currentTrackLyrics.value
        if (current == null || current.isEmpty) {
            _toastMessages.tryEmit("No lyrics to save for this song.")
            return
        }
        viewModelScope.launch {
            val lrcText = LrcLyricsEngine.serializeToLrc(
                lines = current.lines,
                title = current.title ?: track.title,
                artist = current.artist ?: track.artist,
                album = current.album ?: track.album,
                offsetMs = current.offsetMs
            )
            val ok = withContext(Dispatchers.IO) {
                LrcLyricsEngine.writeToUri(getApplication(), targetUri, lrcText)
            }
            _toastMessages.tryEmit(if (ok) "Saved .LRC lyrics file" else "Could not write .LRC file")
        }
    }

    // --- Native Video Editor (Media3 Transformer) ---

    fun selectVideoForEditor(video: VideoRecordEntity?) {
        videoEditorEngine.resetState()
        _editorInitialVideo.value = video
    }

    fun startVideoExport(spec: VideoEditSpec) {
        videoEditorEngine.startExport(spec) {
            viewModelScope.launch {
                mediaRepo.syncDeviceMemoryVideos()
            }
        }
    }

    fun cancelVideoExport() = videoEditorEngine.cancelExport()
    fun resetVideoExportState() = videoEditorEngine.resetState()

    // --- File Transfer History ---

    fun clearTransferHistory() {
        viewModelScope.launch {
            mediaRepo.clearTransferHistory()
            _toastMessages.tryEmit("Transfer history cleared")
        }
    }

    // --- Cast to TV (DLNA/UPnP + Smart TV Browser Range Stream + Wireless Display) ---

    fun startCastToTvForVideo(video: VideoRecordEntity) {
        if (VaultItem.isVaultUri(video.uri)) {
            _toastMessages.tryEmit("Private Vault videos cannot be cast to TV for your privacy.")
            return
        }
        tvCastEngine.startCastSession(
            uriString = video.uri,
            title = video.title,
            mimeType = video.mimeType.ifBlank { "video/mp4" },
            isOnline = video.isOnline
        )
    }

    fun startCastToTvCurrentPlayback() {
        val pb = PlayerManager.state.value
        val uri = pb.currentUri
        if (pb.isVaultVideo || (uri != null && VaultItem.isVaultUri(uri))) {
            _toastMessages.tryEmit("Private Vault videos cannot be cast to TV for your privacy.")
            return
        }
        if (!uri.isNullOrBlank()) {
            tvCastEngine.startCastSession(
                uriString = uri,
                title = pb.title.ifBlank { "MS Player Video" },
                mimeType = pb.mimeType.ifBlank { "video/mp4" },
                isOnline = pb.isOnline
            )
        } else {
            val fallback = localVideos.value.firstOrNull()
            if (fallback != null) {
                startCastToTvForVideo(fallback)
            } else {
                tvCastEngine.refreshDevices()
            }
        }
    }

    fun refreshCastDevices() = tvCastEngine.refreshDevices()
    fun castToDlnaDevice(device: CastTvDevice) = tvCastEngine.castToDlnaDevice(device)
    fun castRemotePlay() = tvCastEngine.sendRemotePlay()
    fun castRemotePause() = tvCastEngine.sendRemotePause()
    fun stopCastingToTv() {
        tvCastEngine.stopCasting()
        _toastMessages.tryEmit("TV Cast session stopped")
    }

    fun openAndroidCastSettings() {
        val ok = tvCastEngine.openAndroidCastSettings(getApplication())
        if (!ok) {
            _toastMessages.tryEmit("Open your phone's Quick Settings -> Cast / Smart View.")
        }
    }

    // --- Share MS Player App (Direct APK + Shareable Link + Zero-MB Wi-Fi Link) ---

    fun shareMsPlayerApk() {
        viewModelScope.launch {
            val result = appShareManager.shareInstalledApk()
            result.onFailure { err ->
                _toastMessages.tryEmit(err.localizedMessage ?: "Could not prepare MS-Player.apk")
            }
        }
    }

    fun shareMsPlayerLink(customText: String? = null) {
        val ok = appShareManager.shareInviteLink(customText)
        if (!ok) {
            _toastMessages.tryEmit(
                appShareState.value.statusMessage
                    ?: "Set a public APK link or tap 'Send MS-Player.apk Directly'."
            )
        }
    }

    fun copyMsPlayerLink() {
        val copied = appShareManager.copyShareLinkToClipboard()
        if (copied != null) {
            _toastMessages.tryEmit("MS Player download link copied!")
        } else {
            _toastMessages.tryEmit(
                appShareState.value.statusMessage
                    ?: "Start Offline Wi-Fi Link or set your public Drive/GitHub APK link first."
            )
        }
    }

    fun saveCustomShareLink(link: String) {
        val ok = appShareManager.saveCustomShareLink(link)
        val msg = appShareState.value.statusMessage
            ?: if (ok) "Public APK download link saved!" else "Invalid public link"
        _toastMessages.tryEmit(msg)
    }

    fun resetShareLinkToDefault() {
        appShareManager.resetShareLinkToDefault()
        _toastMessages.tryEmit("Cleared saved online share link")
    }

    fun toggleOfflineApkShareServer() = appShareManager.toggleOfflineWifiShareServer()
    fun stopOfflineApkShareServer() = appShareManager.stopOfflineWifiShareServer()

    // --- Live In-App Updates (Remote update.json / GitHub Releases API) ---

    fun checkForLiveUpdates(silent: Boolean = false) {
        appUpdateManager.checkForUpdates(silent = silent)
    }

    fun saveLiveUpdateManifestUrl(url: String) {
        val normalized = appUpdateManager.saveManifestUrl(url)
        if (normalized.isNotBlank()) {
            _toastMessages.tryEmit("Live Update feed saved & checking now...")
        } else {
            _toastMessages.tryEmit("Live Update feed cleared")
        }
    }

    fun dismissLiveUpdatePrompt() {
        appUpdateManager.dismissUpdatePromptForSession()
    }

    fun openLiveUpdateDownloadPage() {
        val ok = appUpdateManager.openUpdateDownloadPage()
        if (!ok) {
            _toastMessages.tryEmit("Could not open update download link.")
        }
    }

    // --- Remote Notice System (Google Drive JSON Feed) & Verified In-App APK Update ---

    fun checkForAppNotice(force: Boolean = false) {
        appNoticeManager.checkForNotice(force = force)
    }

    fun onNoticeHostStop(isChangingConfigurations: Boolean) {
        appNoticeManager.onHostStop(isChangingConfigurations)
    }

    fun onNoticeHostStart() {
        appNoticeManager.onHostStart()
    }

    fun setNoticeTestModeEnabled(enabled: Boolean) {
        appNoticeManager.setTestModeEnabled(enabled)
        _toastMessages.tryEmit(
            if (enabled) "Notice Test Mode ON: Unlimited notices show on every launch & foreground."
            else "Notice Test Mode OFF: Standard repeat count & interval rules restored."
        )
    }

    fun resetNoticeLocalHistory() {
        appNoticeManager.resetAllLocalTracking()
        _toastMessages.tryEmit("Cleared local notice history & seen IDs.")
    }

    fun dismissAppNoticeTemporarily(noticeId: String) {
        appNoticeManager.dismissNoticeTemporarily(noticeId)
    }

    fun acknowledgeAppNotice(noticeId: String) {
        appNoticeManager.acknowledgeNotice(noticeId)
    }

    fun dismissAppNotice(noticeId: String) {
        appNoticeManager.dismissNoticeTemporarily(noticeId)
    }

    fun startNoticeApkUpdateDownload(
        noticeId: String,
        url: String,
        latestVersion: String? = null,
        versionCode: Int? = null
    ) {
        val matchedNotice = listOfNotNull(
            appNoticeState.value.pendingNotice,
            appNoticeState.value.latestRemoteNotice
        ).firstOrNull { it.noticeId == noticeId }
            ?: ownerUpdateControlState.value.activeManifest
                ?.takeIf { it.updateId == noticeId }
                ?.let { ownerUpdateControlManager.toRemoteAppNotice(it) }

        if (matchedNotice != null) {
            noticeApkUpdateDownloader.startSmartUpdateDownload(matchedNotice)
        } else {
            noticeApkUpdateDownloader.startApkDownload(
                noticeId = noticeId,
                rawUrl = url,
                targetVersionName = latestVersion,
                targetVersionCode = versionCode
            )
        }
    }

    fun startSmartNoticeUpdateDownload(notice: RemoteAppNotice) {
        noticeApkUpdateDownloader.startSmartUpdateDownload(notice)
    }

    fun startFullApkFallbackDownload() {
        noticeApkUpdateDownloader.startFullApkFallbackDownload()
    }

    fun checkForUpdateFromSettings() {
        appNoticeManager.checkForUpdateNoticeOnDemand { hasUpdate, message ->
            if (!hasUpdate) {
                _toastMessages.tryEmit(message)
            }
        }
    }

    fun validateAdminUpdateRelease(
        targetVersionName: String,
        targetVersionCode: Int,
        fullApkUrl: String,
        fullApkSha256: String,
        fullApkSizeBytes: Long,
        signingCertSha256: String,
        fromVersionCode: Int?,
        baseApkSha256: String,
        patchUrl: String,
        patchSha256: String,
        patchSizeBytes: Long
    ): ReleaseValidationReport = ownerUpdateControlManager.validatePackageBeforePublish(
        targetVersionName = targetVersionName,
        targetVersionCode = targetVersionCode,
        fullApkUrl = fullApkUrl,
        fullApkSha256 = fullApkSha256,
        fullApkSizeBytes = fullApkSizeBytes,
        signingCertSha256 = signingCertSha256,
        fromVersionCode = fromVersionCode,
        baseApkSha256 = baseApkSha256,
        patchUrl = patchUrl,
        patchSha256 = patchSha256,
        patchSizeBytes = patchSizeBytes
    )

    fun buildAndSaveOwnerUpdateRelease(
        targetVersionName: String,
        targetVersionCode: Int,
        fullApkUrl: String,
        fullApkSha256: String,
        fullApkSizeBytes: Long,
        signingCertSha256: String,
        fromVersionCode: Int?,
        fromVersionName: String,
        baseApkSha256: String,
        patchUrl: String,
        patchSha256: String,
        patchSizeBytes: Long,
        releaseNotes: String,
        publishStatus: UpdatePublishStatus
    ): Result<Pair<SmartUpdateManifest, RemoteAppNotice>> {
        val result = ownerUpdateControlManager.buildValidatedUpdateRelease(
            targetVersionName = targetVersionName,
            targetVersionCode = targetVersionCode,
            fullApkUrl = fullApkUrl,
            fullApkSha256 = fullApkSha256,
            fullApkSizeBytes = fullApkSizeBytes,
            signingCertSha256 = signingCertSha256,
            fromVersionCode = fromVersionCode,
            fromVersionName = fromVersionName,
            baseApkSha256 = baseApkSha256,
            patchUrl = patchUrl,
            patchSha256 = patchSha256,
            patchSizeBytes = patchSizeBytes,
            releaseNotes = releaseNotes,
            publishStatus = publishStatus
        )
        result.onSuccess { (_, notice) ->
            appNoticeManager.saveAdminDraft(notice)
        }
        return result
    }

    fun setOwnerUpdatePublishStatus(status: UpdatePublishStatus) {
        val updated = ownerUpdateControlManager.updatePublishStatus(status)
        if (updated != null) {
            val notice = ownerUpdateControlManager.toRemoteAppNotice(updated)
            appNoticeManager.saveAdminDraft(notice)
            _toastMessages.tryEmit("Update ${status.displayLabel}: v${updated.targetVersionName} (copy updated notice.json to sync Drive).")
        } else {
            _toastMessages.tryEmit("Owner update control set to ${status.displayLabel}.")
        }
    }

    fun importOwnerPatchHistoryJson(rawJson: String): Result<Int> =
        ownerUpdateControlManager.importPatchHistoryJson(rawJson)

    fun cancelNoticeApkUpdateDownload() {
        noticeApkUpdateDownloader.cancelDownload()
    }

    fun retryNoticeApkUpdateDownload() {
        noticeApkUpdateDownloader.retryDownload()
    }

    fun installVerifiedNoticeApk() {
        noticeApkUpdateDownloader.launchPackageInstaller().onFailure { err ->
            _toastMessages.tryEmit(err.message ?: "Unable to launch Android installer.")
        }
    }

    fun openApkInstallPermissionSettings() {
        val opened = noticeApkUpdateDownloader.openInstallUnknownAppsSettings()
        if (!opened) {
            _toastMessages.tryEmit("Open Android Settings → Install unknown apps → Allow MS Player.")
        }
    }

    fun refreshApkInstallPermission() {
        noticeApkUpdateDownloader.refreshInstallPermissionState()
    }

    // --- Hidden Admin Dashboard, Security & File Share ---

    fun matchesAdminSearchTrigger(query: String): Boolean =
        adminSecurityManager.matchesSearchTrigger(query)

    fun setupAdminPassword(
        password: String,
        confirm: String,
        length: AdminPasswordLength
    ): AdminAuthResult = adminSecurityManager.setupInitialPassword(password, confirm, length)

    fun verifyAdminLogin(password: String): AdminAuthResult =
        adminSecurityManager.verifyLogin(password)

    fun refreshAdminSession(): Boolean = adminSecurityManager.refreshSessionValidity()

    fun touchAdminSession() = adminSecurityManager.touchSessionActivity()

    fun onAdminDashboardExited() = adminSecurityManager.onDashboardExited()

    fun logoutAdmin() {
        adminSecurityManager.logout()
        _toastMessages.tryEmit("Admin logged out.")
    }

    fun updateAdminSearchKeyword(currentPassword: String, newKeyword: String): AdminAuthResult =
        adminSecurityManager.updateSearchTriggerKeyword(currentPassword, newKeyword)

    fun updateAdminPassword(
        currentPassword: String,
        newPassword: String,
        confirmPassword: String,
        newLength: AdminPasswordLength
    ): AdminAuthResult = adminSecurityManager.updatePassword(
        currentPassword = currentPassword,
        newPassword = newPassword,
        confirmNewPassword = confirmPassword,
        newLength = newLength
    )

    fun updateAdminSessionTimeout(timeout: AdminSessionTimeout) {
        adminSecurityManager.updateSessionTimeout(timeout)
        _toastMessages.tryEmit("Session timeout set to ${timeout.label}.")
    }

    fun saveAdminNoticeDraft(notice: RemoteAppNotice): Result<RemoteAppNotice> =
        appNoticeManager.saveAdminDraft(notice)

    fun toggleAdminNoticeDraftEnabled(noticeId: String) =
        appNoticeManager.toggleAdminDraftEnabled(noticeId)

    fun deleteAdminNoticeDraft(noticeId: String) =
        appNoticeManager.deleteAdminDraft(noticeId)

    fun copyAdminNoticeJson(notice: RemoteAppNotice) {
        if (appNoticeManager.copyNoticeJsonToClipboard(notice)) {
            _toastMessages.tryEmit("notice.json copied! Paste into Google Drive to publish.")
        } else {
            _toastMessages.tryEmit("Could not copy notice.json.")
        }
    }

    fun exportNoticeJsonToUri(targetUri: Uri, notice: RemoteAppNotice) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val json = AppNoticeManager.toNoticeJson(notice)
                getApplication<Application>().contentResolver.openOutputStream(targetUri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                true
            }.getOrDefault(false)
            _toastMessages.tryEmit(
                if (ok) "Exported notice.json! Upload/replace it on Google Drive to publish."
                else "Failed to export notice.json."
            )
        }
    }

    fun openGoogleDriveNoticeFile() {
        if (!appNoticeManager.openGoogleDriveNoticeFile()) {
            _toastMessages.tryEmit("Could not open Google Drive link.")
        }
    }

    fun resolveAdminPickedFileName(uri: Uri): String =
        adminFileShareManager.resolveDisplayName(uri)

    fun saveAdminSharedFile(item: AdminSharedFileItem): Result<AdminSharedFileItem> =
        adminFileShareManager.saveItem(item)

    fun deleteAdminSharedFile(id: String) =
        adminFileShareManager.deleteItem(id)

    fun copyAdminSharedFileLink(item: AdminSharedFileItem) {
        if (adminFileShareManager.copyShareLink(item)) {
            _toastMessages.tryEmit("Copied share link for ${item.fileName}.")
        } else {
            _toastMessages.tryEmit("No share link saved for this item.")
        }
    }

    fun shareAdminSharedFile(item: AdminSharedFileItem) {
        if (!adminFileShareManager.shareItem(item)) {
            _toastMessages.tryEmit("Could not open Android share sheet.")
        }
    }
}


