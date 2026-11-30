package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.MediaPermissionSnapshot
import com.example.data.VideoPermissionAccess
import com.example.data.VideoPlaylist
import com.example.data.VideoRecordEntity
import com.example.data.VideoTitleFormatter
import com.example.editor.SpaceSaverPreset
import com.example.editor.VideoMediaInfo
import com.example.i18n.LocalAppStrings
import com.example.music.VideoDisplayMode
import com.example.ui.components.AddToVideoPlaylistDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MsBrandWordmark
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.RenameVideoDialog
import com.example.ui.components.SaveMoreSpaceDialog
import com.example.ui.components.VideoFileInfoDialog
import com.example.ui.components.VideoListCard
import com.example.ui.components.VideoThreeDotMenuSheet
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.NeonViolet
import com.example.viewmodel.VideoSortOption
import java.util.Calendar

private val ActionChipShape = RoundedCornerShape(10.dp)
private val GridCardShape = RoundedCornerShape(14.dp)

private data class VideoDateSections(
    val today: List<VideoRecordEntity>,
    val yesterday: List<VideoRecordEntity>,
    val earlier: List<VideoRecordEntity>
)

/**
 * Clean, Premium Video Home Screen (MS Player – Play Smart, Watch Better.):
 * - Uncluttered top bar with MS Player branding, Global Search button, and Sort menu.
 * - Clean All Videos / Favorites pill switcher (no Folders chip, no MP4/MKV/AVI chips,
 *   no Sleep Mode or Refresh toolbar clutter, no Log File).
 * - Videos organized cleanly by Today, Yesterday, and Earlier with thumbnails, duration,
 *   file size, favorites, resume progress, Lock Folder move, and verified permanent file deletion.
 */
@Composable
fun LocalVideosScreen(
    allLocalVideos: List<VideoRecordEntity>,
    historyVideos: List<VideoRecordEntity> = emptyList(),
    currentPlayingUri: String?,
    hasStoragePermission: Boolean,
    mediaPermission: MediaPermissionSnapshot = MediaPermissionSnapshot(
        videoAccess = if (hasStoragePermission) VideoPermissionAccess.FULL else VideoPermissionAccess.DENIED
    ),
    isPermissionPermanentlyDenied: Boolean = false,
    sortOption: VideoSortOption,
    isScanning: Boolean,
    onOpenGlobalSearch: () -> Unit,
    onMoveVideoToVault: (VideoRecordEntity) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onSelectMoreVideos: () -> Unit = onRequestStoragePermission,
    onOpenAppSettings: () -> Unit = {},
    onSortChange: (VideoSortOption) -> Unit,
    onPickVideosClick: () -> Unit,
    onPlayVideo: (VideoRecordEntity) -> Unit,
    onBackgroundPlayVideo: (VideoRecordEntity) -> Unit = onPlayVideo,
    onMutePlayVideo: (VideoRecordEntity) -> Unit = onPlayVideo,
    onToggleFavorite: (VideoRecordEntity) -> Unit,
    onEditVideo: (VideoRecordEntity) -> Unit,
    onDeleteOriginalVideo: (VideoRecordEntity) -> Unit,
    onDeleteMultipleVideos: (List<VideoRecordEntity>) -> Unit = { list -> list.forEach(onDeleteOriginalVideo) },
    onMoveVideoToTrash: (VideoRecordEntity) -> Unit = onDeleteOriginalVideo,
    onMoveMultipleVideosToTrash: (List<VideoRecordEntity>) -> Unit = onDeleteMultipleVideos,
    onRemoveFromRecent: (VideoRecordEntity) -> Unit = onDeleteOriginalVideo,
    onRemoveMultipleFromRecent: (List<VideoRecordEntity>) -> Unit = onDeleteMultipleVideos,
    onClearAllRecent: () -> Unit = {},
    trashedCount: Int = 0,
    onOpenTrashBin: () -> Unit = {},
    videoPlaylists: List<VideoPlaylist> = emptyList(),
    onCreateVideoPlaylist: (String, String?) -> Unit = { _, _ -> },
    onDeleteVideoPlaylist: (String) -> Unit = {},
    onAddVideoToPlaylist: (String, String) -> Unit = { _, _ -> },
    onRemoveVideoFromPlaylist: (String, String) -> Unit = { _, _ -> },
    onConvertVideoToMp3: (VideoRecordEntity) -> Unit = {},
    onOpenFileTransfer: () -> Unit = {},
    onRenameVideo: (VideoRecordEntity, String) -> Unit = { _, _ -> },
    onSaveMoreSpace: (VideoRecordEntity, SpaceSaverPreset) -> Unit = { _, _ -> },
    onInspectVideoInfo: suspend (VideoRecordEntity) -> VideoMediaInfo = { v ->
        VideoMediaInfo(v.title, v.title, v.folderName, v.folderName, v.sizeBytes, v.durationMs, 0, 0, v.mimeType, 0, null, v.addedAt)
    },
    onShareVideo: (VideoRecordEntity) -> Unit = {},
    onCastVideoToTv: (VideoRecordEntity) -> Unit = {},
    videoDisplayMode: VideoDisplayMode = VideoDisplayMode.LIST,
    onVideoDisplayModeChange: (VideoDisplayMode) -> Unit = {},
    onPlaySelectedVideos: (List<VideoRecordEntity>) -> Unit = { list -> list.firstOrNull()?.let(onPlayVideo) },
    onMoveSelectedToVault: (List<VideoRecordEntity>) -> Unit = { list -> list.forEach(onMoveVideoToVault) },
    onConvertSelectedToMp3: (List<VideoRecordEntity>) -> Unit = { list -> list.firstOrNull()?.let(onConvertVideoToMp3) },
    onAddSelectedToPlaylist: (String, List<VideoRecordEntity>) -> Unit = { pid, list -> list.forEach { onAddVideoToPlaylist(pid, it.uri) } },
    onCreatePlaylistWithVideos: (String, List<VideoRecordEntity>) -> Unit = { name, list -> onCreateVideoPlaylist(name, list.firstOrNull()?.uri) },
    onToggleFavoriteSelected: (List<VideoRecordEntity>) -> Unit = { list -> list.forEach(onToggleFavorite) },
    onShareSelectedVideos: (List<VideoRecordEntity>) -> Unit = { list -> list.firstOrNull()?.let(onShareVideo) },
    selectedTab: Int? = null,
    onSelectedTabChange: ((Int) -> Unit)? = null,
    alreadySorted: Boolean = false
) {
    val strings = LocalAppStrings.current
    var localTabFallback by rememberSaveable { mutableIntStateOf(selectedTab ?: 0) } // 0 = All, 1 = Favorites, 2 = Playlists, 3 = Recent
    val activeTab = selectedTab ?: localTabFallback
    fun selectTab(tab: Int) {
        localTabFallback = tab
        onSelectedTabChange?.invoke(tab)
    }
    var activePlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeFolderName by rememberSaveable { mutableStateOf<String?>(null) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var displayModeMenuExpanded by remember { mutableStateOf(false) }
    var pendingDeleteVideo by remember { mutableStateOf<VideoRecordEntity?>(null) }
    var menuVideo by remember { mutableStateOf<VideoRecordEntity?>(null) }
    var renameTargetVideo by remember { mutableStateOf<VideoRecordEntity?>(null) }
    var infoTargetVideo by remember { mutableStateOf<VideoRecordEntity?>(null) }
    var saveSpaceTargetVideo by remember { mutableStateOf<VideoRecordEntity?>(null) }
    var playlistTargetVideo by remember { mutableStateOf<VideoRecordEntity?>(null) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var showBatchPlaylistDialog by remember { mutableStateOf(false) }
    var showClearRecentConfirm by remember { mutableStateOf(false) }
    val isSelectionMode = selectedUris.isNotEmpty()
    val mainListState = rememberLazyListState()
    val gridListState = rememberLazyListState()

    BackHandler(enabled = isSelectionMode || activePlaylistId != null || activeFolderName != null) {
        when {
            isSelectionMode -> selectedUris = emptySet()
            activeFolderName != null -> activeFolderName = null
            else -> activePlaylistId = null
        }
    }

    val sortedVideos = remember(allLocalVideos, sortOption, alreadySorted) {
        if (alreadySorted) {
            allLocalVideos
        } else {
            when (sortOption) {
                VideoSortOption.RECENT -> allLocalVideos.sortedByDescending { it.addedAt }
                VideoSortOption.NAME -> allLocalVideos.sortedWith(VideoTitleFormatter.naturalEpisodeComparator)
                VideoSortOption.DURATION -> allLocalVideos.sortedByDescending { it.durationMs }
                VideoSortOption.SIZE -> allLocalVideos.sortedByDescending { it.sizeBytes }
            }
        }
    }

    val dateSections = remember(sortedVideos, sortOption) {
        if (sortOption == VideoSortOption.RECENT) groupVideosByDate(sortedVideos) else null
    }

    LaunchedEffect(currentPlayingUri, activeTab, activePlaylistId, activeFolderName, videoDisplayMode, sortedVideos.size) {
        val targetUri = currentPlayingUri ?: return@LaunchedEffect
        if (activeTab != 0 || activePlaylistId != null || activeFolderName != null) return@LaunchedEffect
        if (videoDisplayMode == VideoDisplayMode.FOLDERS) return@LaunchedEffect

        if (videoDisplayMode == VideoDisplayMode.GRID) {
            val flatIdx = sortedVideos.indexOfFirst { it.uri == targetUri }
            if (flatIdx < 0) return@LaunchedEffect
            val rowIdx = flatIdx / 2
            snapshotFlow { gridListState.layoutInfo.totalItemsCount > 0 }.first { it }
            withFrameNanos { }
            val visible = gridListState.layoutInfo.visibleItemsInfo.any { it.index == rowIdx }
            if (!visible) {
                gridListState.scrollToItem((rowIdx - 1).coerceAtLeast(0))
            }
        } else {
            val targetLazyIdx = if (dateSections != null) {
                var offset = 0
                var found = -1
                if (dateSections.today.isNotEmpty()) {
                    offset += 1 // hdr_today
                    val idxInGroup = dateSections.today.indexOfFirst { it.uri == targetUri }
                    if (idxInGroup >= 0) found = offset + idxInGroup
                    offset += dateSections.today.size
                }
                if (found < 0 && dateSections.yesterday.isNotEmpty()) {
                    offset += 1 // hdr_yesterday
                    val idxInGroup = dateSections.yesterday.indexOfFirst { it.uri == targetUri }
                    if (idxInGroup >= 0) found = offset + idxInGroup
                    offset += dateSections.yesterday.size
                }
                if (found < 0 && dateSections.earlier.isNotEmpty()) {
                    offset += 1 // hdr_earlier
                    val idxInGroup = dateSections.earlier.indexOfFirst { it.uri == targetUri }
                    if (idxInGroup >= 0) found = offset + idxInGroup
                }
                found
            } else {
                sortedVideos.indexOfFirst { it.uri == targetUri }
            }
            if (targetLazyIdx < 0) return@LaunchedEffect
            snapshotFlow { mainListState.layoutInfo.totalItemsCount > 0 }.first { it }
            withFrameNanos { }
            val visible = mainListState.layoutInfo.visibleItemsInfo.any { it.key == targetUri }
            if (!visible) {
                mainListState.scrollToItem((targetLazyIdx - 1).coerceAtLeast(0))
            }
        }
    }

    val favoriteVideos = remember(sortedVideos) {
        sortedVideos.filter { it.isFavorite }
    }

    val visibleListForSelection = when (activeTab) {
        0 -> sortedVideos
        1 -> favoriteVideos
        else -> historyVideos
    }

    fun toggleVideoSelection(video: VideoRecordEntity) {
        selectedUris = if (video.uri in selectedUris) {
            selectedUris - video.uri
        } else {
            selectedUris + video.uri
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Multi-Select Batch Action Bar OR Clean Branded Top Header
        if (isSelectionMode) {
            val selectedVideosNow = remember(selectedUris, allLocalVideos, historyVideos) {
                val lookup = (allLocalVideos + historyVideos).associateBy { it.uri }
                selectedUris.mapNotNull { lookup[it] }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .testTag("multi_select_action_bar")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { selectedUris = emptySet() },
                            modifier = Modifier.testTag("multi_select_cancel_btn")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${selectedUris.size} ${strings.selectedCountSuffix}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val allVisible = visibleListForSelection.map { it.uri }.toSet()
                                selectedUris = if (selectedUris.size == allVisible.size) emptySet() else allVisible
                            },
                            modifier = Modifier.testTag("multi_select_all_btn")
                        ) {
                            Icon(Icons.Filled.SelectAll, contentDescription = "Select all", tint = CyberCyan)
                        }
                        Button(
                            onClick = { showBatchDeleteConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("multi_select_delete_btn")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text(
                                text = if (activeTab == 3) "Remove" else strings.deleteAction,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Rich Multi-Select Batch Actions (Play, Lock Folder, Convert to Audio, Playlist, Favorite, Share)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MultiSelectActionChip(
                            label = strings.playAction,
                            icon = Icons.Filled.PlayArrow,
                            accent = CyberCyan,
                            testTag = "multi_select_play_btn"
                        ) {
                            val list = selectedVideosNow
                            selectedUris = emptySet()
                            if (list.isNotEmpty()) onPlaySelectedVideos(list)
                        }
                        if (activeTab != 3) {
                            MultiSelectActionChip(
                                label = strings.vaultTitle,
                                icon = Icons.Filled.Lock,
                                accent = NeonViolet,
                                testTag = "multi_select_lock_btn"
                            ) {
                                val list = selectedVideosNow
                                selectedUris = emptySet()
                                if (list.isNotEmpty()) onMoveSelectedToVault(list)
                            }
                        }
                        MultiSelectActionChip(
                            label = "MP3",
                            icon = Icons.Filled.Audiotrack,
                            accent = CyberCyan,
                            testTag = "multi_select_mp3_btn"
                        ) {
                            val list = selectedVideosNow
                            selectedUris = emptySet()
                            if (list.isNotEmpty()) onConvertSelectedToMp3(list)
                        }
                        MultiSelectActionChip(
                            label = strings.playlistsTabLabel,
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            accent = NeonViolet,
                            testTag = "multi_select_playlist_btn"
                        ) {
                            showBatchPlaylistDialog = true
                        }
                        MultiSelectActionChip(
                            label = strings.favoriteAction,
                            icon = Icons.Filled.Favorite,
                            accent = Color(0xFFF43F5E),
                            testTag = "multi_select_favorite_btn"
                        ) {
                            val list = selectedVideosNow
                            selectedUris = emptySet()
                            if (list.isNotEmpty()) onToggleFavoriteSelected(list)
                        }
                        MultiSelectActionChip(
                            label = strings.shareAction,
                            icon = Icons.Filled.Share,
                            accent = CyberCyan,
                            testTag = "multi_select_share_btn"
                        ) {
                            val list = selectedVideosNow
                            selectedUris = emptySet()
                            if (list.isNotEmpty()) onShareSelectedVideos(list)
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MsBrandWordmark(tagline = strings.tagline)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 6.dp),
                            strokeWidth = 2.dp,
                            color = CyberCyan
                        )
                    }

                    // Video Display Mode Switcher (List / Grid / Folders)
                    Box {
                        IconButton(
                            onClick = { displayModeMenuExpanded = true },
                            modifier = Modifier.testTag("local_display_mode_button")
                        ) {
                            Icon(
                                imageVector = when (videoDisplayMode) {
                                    VideoDisplayMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                                    VideoDisplayMode.GRID -> Icons.Filled.GridView
                                    VideoDisplayMode.FOLDERS -> Icons.Filled.Folder
                                },
                                contentDescription = "Video layout mode",
                                tint = CyberCyan
                            )
                        }
                        DropdownMenu(
                            expanded = displayModeMenuExpanded,
                            onDismissRequest = { displayModeMenuExpanded = false }
                        ) {
                            VideoDisplayMode.entries.forEach { mode ->
                                val selected = videoDisplayMode == mode
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = when (mode) {
                                                VideoDisplayMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                                                VideoDisplayMode.GRID -> Icons.Filled.GridView
                                                VideoDisplayMode.FOLDERS -> Icons.Filled.Folder
                                            },
                                            contentDescription = null,
                                            tint = if (selected) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    text = {
                                        val modeText = when (mode) {
                                            VideoDisplayMode.LIST -> strings.viewListLabel
                                            VideoDisplayMode.GRID -> strings.viewGridLabel
                                            VideoDisplayMode.FOLDERS -> strings.viewFoldersLabel
                                        }
                                        Text(
                                            text = modeText,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (selected) CyberCyan else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        { Icon(Icons.Filled.Check, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp)) }
                                    } else null,
                                    onClick = {
                                        activeFolderName = null
                                        onVideoDisplayModeChange(mode)
                                        displayModeMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("local_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sort videos"
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${strings.sortByName} (Episode 1, 2, 3…)",
                                        fontWeight = if (sortOption == VideoSortOption.NAME) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortOption == VideoSortOption.NAME) CyberCyan else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = if (sortOption == VideoSortOption.NAME) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = { onSortChange(VideoSortOption.NAME); sortMenuExpanded = false }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${strings.sortByDate} (Today / Earlier)",
                                        fontWeight = if (sortOption == VideoSortOption.RECENT) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortOption == VideoSortOption.RECENT) CyberCyan else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = if (sortOption == VideoSortOption.RECENT) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = { onSortChange(VideoSortOption.RECENT); sortMenuExpanded = false }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = strings.sortByDuration,
                                        fontWeight = if (sortOption == VideoSortOption.DURATION) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortOption == VideoSortOption.DURATION) CyberCyan else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = if (sortOption == VideoSortOption.DURATION) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = { onSortChange(VideoSortOption.DURATION); sortMenuExpanded = false }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = strings.sortBySize,
                                        fontWeight = if (sortOption == VideoSortOption.SIZE) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortOption == VideoSortOption.SIZE) CyberCyan else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = if (sortOption == VideoSortOption.SIZE) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = { onSortChange(VideoSortOption.SIZE); sortMenuExpanded = false }
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenGlobalSearch,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("global_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = strings.globalSearchTitle,
                            tint = CyberCyan,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Clean horizontally scrollable pill selector: All Videos | Favorites | Playlists | Recent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { selectTab(0); activePlaylistId = null; selectedUris = emptySet() },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("${strings.tabAllVideos} (${allLocalVideos.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("videos_tab_all")
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { selectTab(1); activePlaylistId = null; selectedUris = emptySet() },
                leadingIcon = {
                    Icon(
                        imageVector = if (activeTab == 1) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("${strings.tabFavorites} (${favoriteVideos.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("videos_tab_favorites")
            )
            FilterChip(
                selected = activeTab == 2,
                onClick = { selectTab(2); selectedUris = emptySet() },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.PlaylistPlay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("${strings.playlistsTabLabel} (${videoPlaylists.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("videos_tab_playlists")
            )
            FilterChip(
                selected = activeTab == 3,
                onClick = { selectTab(3); activePlaylistId = null; selectedUris = emptySet() },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("${strings.navRecent} (${historyVideos.size})") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("videos_tab_recent")
            )
        }

        // Android 14+ Selected-Media Partial Access Banner (lets user add more videos or switch to Allow All)
        if (mediaPermission.isPartialVideoAccess) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, CyberCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .testTag("partial_media_access_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PermMedia,
                        contentDescription = null,
                        tint = CyberCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Showing Selected Videos Only",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tap Select More to add other videos or allow full library access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onSelectMoreVideos,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NeonViolet,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("select_more_videos_btn")
                    ) {
                        Text(strings.selectMoreLabel, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Storage Permission Banner when video access is denied
        if (!mediaPermission.hasAnyVideoAccess) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, MsPrimaryGradient, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF1D1042), Color(0xFF0E1833), Color(0xFF0A0A14))
                            )
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PermMedia,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = if (isPermissionPermanentlyDenied) {
                                "Enable Video Permission in Settings"
                            } else {
                                strings.allowStorageTitle
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                    }
                    Text(
                        text = if (isPermissionPermanentlyDenied) {
                            "Android blocked in-app permission popups for MS Player. Open App Settings -> Permissions and enable Photos & Videos."
                        } else {
                            strings.allowStorageBody
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    if (isPermissionPermanentlyDenied) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onOpenAppSettings,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_storage_settings_btn")
                            ) {
                                Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(strings.openSettingsLabel, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = onRequestStoragePermission,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("grant_storage_permission_btn")
                            ) {
                                Text(strings.retryPlayback, color = Color.White)
                            }
                        }
                    } else {
                        Button(
                            onClick = onRequestStoragePermission,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_storage_permission_btn")
                        ) {
                            Text(strings.allowStorageButton, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (activeTab == 0) {
            if (sortedVideos.isEmpty()) {
                val noPerm = !mediaPermission.hasAnyVideoAccess
                EmptyStateCard(
                    icon = Icons.Outlined.VideoLibrary,
                    title = strings.noVideosTitle,
                    body = strings.noVideosBody,
                    actionLabel = when {
                        noPerm && isPermissionPermanentlyDenied -> "Open App Settings"
                        noPerm -> strings.allowStorageButton
                        else -> strings.pickVideoFile
                    },
                    onAction = when {
                        noPerm && isPermissionPermanentlyDenied -> onOpenAppSettings
                        noPerm -> onRequestStoragePermission
                        else -> onPickVideosClick
                    }
                )
            } else if (videoDisplayMode == VideoDisplayMode.FOLDERS) {
                val groupedFolders = remember(sortedVideos) {
                    sortedVideos
                        .groupBy { it.folderName.ifBlank { "Device Videos" } }
                        .entries
                        .sortedByDescending { it.value.size }
                }
                val currentFolder = activeFolderName
                if (currentFolder != null) {
                    val folderVideos = remember(sortedVideos, currentFolder) {
                        sortedVideos.filter { it.folderName.ifBlank { "Device Videos" } == currentFolder }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = { activeFolderName = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CyberCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.allFoldersLabel, color = CyberCyan, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "$currentFolder (${folderVideos.size})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(folderVideos, key = { "fld_${it.uri}" }, contentType = { "video_row" }) { video ->
                            VideoListCard(
                                video = video,
                                isCurrentlyPlaying = video.uri == currentPlayingUri,
                                isSelectionMode = isSelectionMode,
                                isSelected = video.uri in selectedUris,
                                onLongClick = { toggleVideoSelection(video) },
                                onPlay = {
                                    if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                                },
                                onToggleFavorite = { onToggleFavorite(video) },
                                onMoveToVault = { onMoveVideoToVault(video) },
                                onEditVideo = { onEditVideo(video) },
                                onDelete = { pendingDeleteVideo = video },
                                onOpenMoreMenu = { menuVideo = video }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(groupedFolders, key = { "folder_${it.key}" }) { (folderName, vids) ->
                            val totalBytes = remember(vids) { vids.sumOf { it.sizeBytes } }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { activeFolderName = folderName }
                                    .testTag("video_folder_card_$folderName")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NeonViolet.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(26.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folderName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${vids.size} video(s) • ${formatFileSize(totalBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (videoDisplayMode == VideoDisplayMode.GRID) {
                val gridRows = remember(sortedVideos) { sortedVideos.chunked(2) }
                LazyColumn(
                    state = gridListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(gridRows, key = { row -> row.joinToString("_") { it.uri } }, contentType = { "video_grid_row" }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { video ->
                                VideoGridCard(
                                    video = video,
                                    isCurrentlyPlaying = video.uri == currentPlayingUri,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = video.uri in selectedUris,
                                    onLongClick = { toggleVideoSelection(video) },
                                    onPlay = {
                                        if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                                    },
                                    onOpenMoreMenu = { menuVideo = video },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = mainListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (dateSections != null) {
                        if (dateSections.today.isNotEmpty()) {
                            item(key = "hdr_today", contentType = "header") {
                                DateGroupHeader(title = strings.groupToday, count = dateSections.today.size)
                            }
                            items(dateSections.today, key = { it.uri }, contentType = { "video_row" }) { video ->
                                VideoListCard(
                                    video = video,
                                    isCurrentlyPlaying = video.uri == currentPlayingUri,
                                    showNewTag = true,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = video.uri in selectedUris,
                                    onLongClick = { toggleVideoSelection(video) },
                                    onPlay = {
                                        if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                                    },
                                    onToggleFavorite = { onToggleFavorite(video) },
                                    onMoveToVault = { onMoveVideoToVault(video) },
                                    onEditVideo = { onEditVideo(video) },
                                    onDelete = { pendingDeleteVideo = video },
                                    onOpenMoreMenu = { menuVideo = video }
                                )
                            }
                        }
                        if (dateSections.yesterday.isNotEmpty()) {
                            item(key = "hdr_yesterday", contentType = "header") {
                                DateGroupHeader(title = strings.groupYesterday, count = dateSections.yesterday.size)
                            }
                            items(dateSections.yesterday, key = { it.uri }, contentType = { "video_row" }) { video ->
                                VideoListCard(
                                    video = video,
                                    isCurrentlyPlaying = video.uri == currentPlayingUri,
                                    showNewTag = false,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = video.uri in selectedUris,
                                    onLongClick = { toggleVideoSelection(video) },
                                    onPlay = {
                                        if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                                    },
                                    onToggleFavorite = { onToggleFavorite(video) },
                                    onMoveToVault = { onMoveVideoToVault(video) },
                                    onEditVideo = { onEditVideo(video) },
                                    onDelete = { pendingDeleteVideo = video },
                                    onOpenMoreMenu = { menuVideo = video }
                                )
                            }
                        }
                        if (dateSections.earlier.isNotEmpty()) {
                            item(key = "hdr_earlier", contentType = "header") {
                                DateGroupHeader(title = strings.groupEarlier, count = dateSections.earlier.size)
                            }
                            items(dateSections.earlier, key = { it.uri }, contentType = { "video_row" }) { video ->
                                VideoListCard(
                                    video = video,
                                    isCurrentlyPlaying = video.uri == currentPlayingUri,
                                    showNewTag = false,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = video.uri in selectedUris,
                                    onLongClick = { toggleVideoSelection(video) },
                                    onPlay = {
                                        if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                                    },
                                    onToggleFavorite = { onToggleFavorite(video) },
                                    onMoveToVault = { onMoveVideoToVault(video) },
                                    onEditVideo = { onEditVideo(video) },
                                    onDelete = { pendingDeleteVideo = video },
                                    onOpenMoreMenu = { menuVideo = video }
                                )
                            }
                        }
                    } else {
                        items(sortedVideos, key = { it.uri }, contentType = { "video_row" }) { video ->
                            VideoListCard(
                                video = video,
                                isCurrentlyPlaying = video.uri == currentPlayingUri,
                                showNewTag = false,
                                isSelectionMode = isSelectionMode,
                                isSelected = video.uri in selectedUris,
                                onLongClick = { toggleVideoSelection(video) },
                                onPlay = {
                                    if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                                },
                                onToggleFavorite = { onToggleFavorite(video) },
                                onMoveToVault = { onMoveVideoToVault(video) },
                                onEditVideo = { onEditVideo(video) },
                                onDelete = { pendingDeleteVideo = video },
                                onOpenMoreMenu = { menuVideo = video }
                            )
                        }
                    }
                }
            }
        } else if (activeTab == 1) {
            if (favoriteVideos.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Outlined.FavoriteBorder,
                    title = strings.noFavoritesTitle,
                    body = strings.noFavoritesBody
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(favoriteVideos, key = { it.uri }, contentType = { "video_row" }) { video ->
                        VideoListCard(
                            video = video,
                            isCurrentlyPlaying = video.uri == currentPlayingUri,
                            isSelectionMode = isSelectionMode,
                            isSelected = video.uri in selectedUris,
                            onLongClick = { toggleVideoSelection(video) },
                            onPlay = {
                                if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                            },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onMoveToVault = { onMoveVideoToVault(video) },
                            onEditVideo = { onEditVideo(video) },
                            onDelete = { pendingDeleteVideo = video },
                            onOpenMoreMenu = { menuVideo = video }
                        )
                    }
                }
            }
        } else if (activeTab == 2) {
            // Video Playlists Tab
            val videoLookup = remember(allLocalVideos) { allLocalVideos.associateBy { it.uri } }
            val openedPlaylist = remember(videoPlaylists, activePlaylistId) {
                videoPlaylists.firstOrNull { it.id == activePlaylistId }
            }
            if (openedPlaylist != null) {
                val plVideos = remember(openedPlaylist, videoLookup) {
                    openedPlaylist.videoUris.mapNotNull { videoLookup[it] }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = { activePlaylistId = null }) {
                        Text("← All Playlists", color = CyberCyan, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "${openedPlaylist.name} (${plVideos.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (plVideos.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.PlaylistPlay,
                        title = strings.playlistEmptyTitle,
                        body = "Tap the three-dot (⋮) menu on any video and choose Add to playlist."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(plVideos, key = { "pl_${openedPlaylist.id}_${it.uri}" }) { video ->
                            VideoListCard(
                                video = video,
                                isCurrentlyPlaying = video.uri == currentPlayingUri,
                                onPlay = { onPlayVideo(video) },
                                onToggleFavorite = { onToggleFavorite(video) },
                                onOpenMoreMenu = { menuVideo = video }
                            )
                        }
                    }
                }
            } else if (videoPlaylists.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.PlaylistPlay,
                    title = strings.noPlaylistsYetTitle,
                    body = "Tap the three-dot (⋮) button on any video and choose \"Add to playlist\" to organize your favorite clips."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(videoPlaylists, key = { it.id }) { pl ->
                        val count = pl.videoUris.count { it in videoLookup }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { activePlaylistId = pl.id }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(NeonViolet.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.PlaylistPlay, contentDescription = null, tint = CyberCyan)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "$count video(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDeleteVideoPlaylist(pl.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete playlist", tint = AlertCrimson)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (historyVideos.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.History,
                    title = strings.noHistoryTitle,
                    body = strings.noHistoryBody
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${historyVideos.size} recent video(s) • Hold to select",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { showClearRecentConfirm = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("recent_clear_all_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = AlertCrimson,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear All", color = AlertCrimson, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(historyVideos, key = { "hist_${it.uri}" }, contentType = { "video_row" }) { video ->
                        VideoListCard(
                            video = video,
                            isCurrentlyPlaying = video.uri == currentPlayingUri,
                            isSelectionMode = isSelectionMode,
                            isSelected = video.uri in selectedUris,
                            onLongClick = { toggleVideoSelection(video) },
                            onPlay = {
                                if (isSelectionMode) toggleVideoSelection(video) else onPlayVideo(video)
                            },
                            onToggleFavorite = { onToggleFavorite(video) },
                            onMoveToVault = { onMoveVideoToVault(video) },
                            onEditVideo = { onEditVideo(video) },
                            onDelete = { pendingDeleteVideo = video },
                            onOpenMoreMenu = { menuVideo = video }
                        )
                    }
                }
            }
        }
    }

    // Full 12-Action Three-Dot (⋮) Menu Bottom Sheet
    val activeMenuVideo = menuVideo
    if (activeMenuVideo != null) {
        VideoThreeDotMenuSheet(
            video = activeMenuVideo,
            onDismiss = { menuVideo = null },
            onConvertToMp3 = { onConvertVideoToMp3(activeMenuVideo) },
            onBackgroundPlay = { onBackgroundPlayVideo(activeMenuVideo) },
            onToggleFavorite = { onToggleFavorite(activeMenuVideo) },
            onFileTransfer = onOpenFileTransfer,
            onAddToPlaylist = { playlistTargetVideo = activeMenuVideo },
            onMoveToPrivacyFolder = { onMoveVideoToVault(activeMenuVideo) },
            onRename = { renameTargetVideo = activeMenuVideo },
            onDelete = { pendingDeleteVideo = activeMenuVideo },
            onSaveMoreSpace = { saveSpaceTargetVideo = activeMenuVideo },
            onFileInfo = { infoTargetVideo = activeMenuVideo },
            onMutePlay = { onMutePlayVideo(activeMenuVideo) },
            onShare = { onShareVideo(activeMenuVideo) },
            onEditVideo = { onEditVideo(activeMenuVideo) },
            onCastToTv = { onCastVideoToTv(activeMenuVideo) }
        )
    }

    // Rename Video Dialog
    renameTargetVideo?.let { target ->
        RenameVideoDialog(
            video = target,
            onDismiss = { renameTargetVideo = null },
            onConfirmRename = { newName -> onRenameVideo(target, newName) }
        )
    }

    // File Info Dialog
    infoTargetVideo?.let { target ->
        VideoFileInfoDialog(
            video = target,
            onInspectInfo = onInspectVideoInfo,
            onDismiss = { infoTargetVideo = null }
        )
    }

    // Save More Space Compression Dialog
    saveSpaceTargetVideo?.let { target ->
        SaveMoreSpaceDialog(
            video = target,
            onDismiss = { saveSpaceTargetVideo = null },
            onStartCompress = { preset -> onSaveMoreSpace(target, preset) }
        )
    }

    // Add to Video Playlist Dialog
    playlistTargetVideo?.let { target ->
        AddToVideoPlaylistDialog(
            video = target,
            playlists = videoPlaylists,
            onDismiss = { playlistTargetVideo = null },
            onCreatePlaylist = { name, uri -> onCreateVideoPlaylist(name, uri) },
            onAddToExisting = { plId, uri -> onAddVideoToPlaylist(plId, uri) }
        )
    }

    // Batch Multi-Video Delete Dialog (Recent removes history only; Library allows Move to Trash or Permanent Delete)
    if (showBatchDeleteConfirm && selectedUris.isNotEmpty()) {
        val selectedVideos = remember(selectedUris, allLocalVideos, historyVideos) {
            val lookup = (allLocalVideos + historyVideos).associateBy { it.uri }
            selectedUris.mapNotNull { lookup[it] }
        }
        if (activeTab == 3) {
            AlertDialog(
                onDismissRequest = { showBatchDeleteConfirm = false },
                title = { Text("Remove ${selectedVideos.size} from Recent?", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        text = "This removes the selected entries from your Recent watch history only. Your video files stay safely on your device.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showBatchDeleteConfirm = false
                            selectedUris = emptySet()
                            onRemoveMultipleFromRecent(selectedVideos)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White),
                        modifier = Modifier.testTag("confirm_batch_recent_remove_btn")
                    ) {
                        Text("Remove (${selectedVideos.size})", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBatchDeleteConfirm = false }) {
                        Text(strings.cancel)
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { showBatchDeleteConfirm = false },
                title = { Text("Delete ${selectedVideos.size} Videos?", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Move to Trash File keeps your videos recoverable for 30 days. Or delete permanently to free storage immediately.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(
                            onClick = {
                                showBatchDeleteConfirm = false
                                selectedUris = emptySet()
                                onMoveMultipleVideosToTrash(selectedVideos)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_batch_trash_btn")
                        ) {
                            Text("${strings.moveToTrashLabel} (${selectedVideos.size})", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                showBatchDeleteConfirm = false
                                selectedUris = emptySet()
                                onDeleteMultipleVideos(selectedVideos)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_batch_delete_btn")
                        ) {
                            Text("${strings.deletePermanentlyButton} (${selectedVideos.size})", fontWeight = FontWeight.Bold)
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showBatchDeleteConfirm = false }) {
                        Text(strings.cancel)
                    }
                }
            )
        }
    }

    // Batch Add to Video Playlist Dialog
    if (showBatchPlaylistDialog && selectedUris.isNotEmpty()) {
        val selectedVideos = remember(selectedUris, allLocalVideos, historyVideos) {
            val lookup = (allLocalVideos + historyVideos).associateBy { it.uri }
            selectedUris.mapNotNull { lookup[it] }
        }
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBatchPlaylistDialog = false },
            title = { Text("Add ${selectedVideos.size} Videos to Playlist", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            placeholder = { Text(strings.playlistNameLabel) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (newName.isNotBlank()) {
                                    onCreatePlaylistWithVideos(newName.trim(), selectedVideos)
                                    showBatchPlaylistDialog = false
                                    selectedUris = emptySet()
                                }
                            },
                            enabled = newName.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White)
                        ) {
                            Text(strings.createLabel)
                        }
                    }
                    if (videoPlaylists.isNotEmpty()) {
                        videoPlaylists.forEach { pl ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAddSelectedToPlaylist(pl.id, selectedVideos)
                                        showBatchPlaylistDialog = false
                                        selectedUris = emptySet()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.PlaylistPlay, contentDescription = null, tint = CyberCyan)
                                    Text(pl.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text("${pl.videoUris.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBatchPlaylistDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Single Video Delete Dialog (Recent removes history only; Library moves to Trash or deletes permanently)
    val videoToDelete = pendingDeleteVideo
    if (videoToDelete != null) {
        if (activeTab == 3) {
            AlertDialog(
                onDismissRequest = { pendingDeleteVideo = null },
                title = { Text("Remove from Recent?", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = videoToDelete.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = CyberCyan
                        )
                        Text(
                            text = "This removes the video from your Recent history list only. The file stays safely on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingDeleteVideo = null
                            onRemoveFromRecent(videoToDelete)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White),
                        modifier = Modifier.testTag("confirm_recent_remove_btn")
                    ) {
                        Text("Remove", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteVideo = null }) {
                        Text(strings.cancel)
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { pendingDeleteVideo = null },
                title = { Text(strings.deleteVideoTitle, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = videoToDelete.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = CyberCyan
                        )
                        Text(
                            text = "Move to Trash File (recoverable for 30 days) or permanently remove from device storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!videoToDelete.isOnline) {
                            Button(
                                onClick = {
                                    pendingDeleteVideo = null
                                    onMoveVideoToTrash(videoToDelete)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NeonViolet,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("confirm_move_to_trash_btn")
                            ) {
                                Text(strings.moveToTrashLabel, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                pendingDeleteVideo = null
                                onDeleteOriginalVideo(videoToDelete)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_permanent_delete_btn")
                        ) {
                            Text(strings.deletePermanentlyButton, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { pendingDeleteVideo = null }) {
                        Text(strings.cancel)
                    }
                }
            )
        }
    }

    if (showClearRecentConfirm) {
        AlertDialog(
            onDismissRequest = { showClearRecentConfirm = false },
            title = { Text("Clear Recent Watch History?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "This will clear all items from your Recent tab only. Your local videos will remain safe on your phone.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearRecentConfirm = false
                        selectedUris = emptySet()
                        onClearAllRecent()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_clear_all_recent_btn")
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearRecentConfirm = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun MultiSelectActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(ActionChipShape)
            .background(accent.copy(alpha = 0.16f))
            .border(0.9.dp, accent.copy(alpha = 0.5f), ActionChipShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoGridCard(
    video: VideoRecordEntity,
    isCurrentlyPlaying: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onLongClick: () -> Unit,
    onPlay: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isSelected -> CyberCyan
        isCurrentlyPlaying -> NeonViolet
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }
    val formattedTitle = remember(video.title) {
        VideoTitleFormatter.parse(video.title).displayTitle
    }
    val formattedSize = remember(video.sizeBytes) {
        formatFileSize(video.sizeBytes)
    }
    Box(
        modifier = modifier
            .clip(GridCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(if (isSelected || isCurrentlyPlaying) 1.6.dp else 0.9.dp, borderColor, GridCardShape)
            .combinedClickable(onClick = onPlay, onLongClick = onLongClick)
            .testTag("video_grid_card_${video.uri}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 10f)
            ) {
                VideoThumbnailBox(
                    video = video,
                    modifier = Modifier.fillMaxSize(),
                    showPlayIcon = !isSelectionMode
                )
                if (isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) CyberCyan else Color.Black.copy(alpha = 0.6f))
                            .border(1.2.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Color.Black, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formattedTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formattedSize,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (!isSelectionMode) {
                    IconButton(
                        onClick = onOpenMoreMenu,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Video options", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DateGroupHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

private fun groupVideosByDate(videos: List<VideoRecordEntity>): VideoDateSections {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    val startOfToday = cal.timeInMillis
    val startOfYesterday = startOfToday - 24L * 60L * 60L * 1000L

    val today = ArrayList<VideoRecordEntity>()
    val yesterday = ArrayList<VideoRecordEntity>()
    val earlier = ArrayList<VideoRecordEntity>()

    for (v in videos) {
        when {
            v.addedAt >= startOfToday -> today.add(v)
            v.addedAt >= startOfYesterday -> yesterday.add(v)
            else -> earlier.add(v)
        }
    }
    return VideoDateSections(today = today, yesterday = yesterday, earlier = earlier)
}
