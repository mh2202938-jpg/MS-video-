package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.MusicPlaylistEntity
import com.example.data.PlaylistTrackEntity
import com.example.i18n.LocalAppStrings
import androidx.compose.ui.text.AnnotatedString
import com.example.music.AiLyricsSyncState
import com.example.music.AudioPlayerTheme
import com.example.music.AudioTrack
import com.example.music.AudioVocalProfile
import com.example.music.LrcLyricsEngine
import com.example.music.LyricLine
import com.example.music.MusicPlaybackState
import com.example.music.MusicPlayerManager
import com.example.music.MusicRepeatMode
import com.example.music.ParsedLyrics
import com.example.subtitle.SubtitleSyncEngine
import com.example.ui.components.AudioNowPlayingVisual
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MusicScreen(
    tracks: List<AudioTrack>,
    playlists: List<MusicPlaylistEntity>,
    playlistTracks: List<PlaylistTrackEntity>,
    playbackState: MusicPlaybackState,
    currentTrackLyrics: ParsedLyrics?,
    aiLyricsSyncState: AiLyricsSyncState = AiLyricsSyncState(),
    currentTrackVocalProfile: AudioVocalProfile? = null,
    hasAudioPermission: Boolean,
    isScanningAudio: Boolean,
    onOpenGlobalSearch: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onPlayQueue: (List<AudioTrack>, Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onPreviousTrack: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onStartAudioSleepTimer: (Int) -> Unit = {},
    onStartAudioSleepEndOfTrack: () -> Unit = {},
    onCancelAudioSleepTimer: () -> Unit = {},
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTrackToPlaylist: (playlistId: String, audioUri: String) -> Unit,
    onRemoveTrackFromPlaylist: (playlistId: String, audioUri: String) -> Unit,
    onDeleteAudioTrack: (AudioTrack) -> Unit,
    onPickLrcFile: () -> Unit,
    onPasteLyricsText: (String) -> Unit,
    onAiSyncLyrics: () -> Unit = {},
    onAiAnchorLyricLine: (Int) -> Unit = {},
    onStampLyricLine: (lineIndex: Int, positionMs: Long) -> Unit,
    onSaveLyricsLines: (List<LyricLine>) -> Unit,
    onShiftLyricsTiming: (Long) -> Unit,
    onSetLyricsStartSecond: (Int) -> Unit = {},
    onExportLrcFile: () -> Unit,
    audioPlayerTheme: AudioPlayerTheme = AudioPlayerTheme.SPINNING_VINYL,
    onSelectAudioPlayerTheme: (AudioPlayerTheme) -> Unit = {},
    onClearLyrics: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Songs, 1 = Playlists
    var selectedPlaylist by remember { mutableStateOf<MusicPlaylistEntity?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var trackForPlaylistPicker by remember { mutableStateOf<AudioTrack?>(null) }
    var pendingDeleteTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var showNowPlayingSheet by remember { mutableStateOf(false) }
    var nowPlayingFullScreen by remember { mutableStateOf(false) }
    var showAudioSleepSheet by remember { mutableStateOf(false) }
    var showLyricsInNowPlaying by remember { mutableStateOf(false) }
    var showLyricsEditorDialog by remember { mutableStateOf(false) }
    var showPasteLyricsDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedPlaylist != null) {
        selectedPlaylist = null
    }

    val tracksByUri = remember(tracks) { tracks.associateBy { it.uri } }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Top Header
            if (selectedPlaylist != null) {
                val activePl = selectedPlaylist!!
                val plTrackUris = remember(playlistTracks, activePl.id) {
                    playlistTracks.filter { it.playlistId == activePl.id }.map { it.audioUri }
                }
                val resolvedPlTracks = remember(plTrackUris, tracksByUri) {
                    plTrackUris.mapNotNull { tracksByUri[it] }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedPlaylist = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to playlists")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activePl.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${resolvedPlTracks.size} track(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (resolvedPlTracks.isNotEmpty()) {
                        Button(
                            onClick = { onPlayQueue(resolvedPlTracks, 0) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.playAllLabel, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (resolvedPlTracks.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        title = strings.playlistEmptyTitle,
                        body = "Tap the menu on any song in the Songs tab to add tracks to this playlist."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = if (playbackState.currentTrack != null) 88.dp else 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(resolvedPlTracks, key = { _, t -> "${activePl.id}_${t.uri}" }) { idx, track ->
                            AudioTrackCard(
                                track = track,
                                isPlaying = playbackState.currentTrack?.uri == track.uri && playbackState.isPlaying,
                                isCurrent = playbackState.currentTrack?.uri == track.uri,
                                onPlay = { onPlayQueue(resolvedPlTracks, idx) },
                                onAddToPlaylist = null,
                                onRemoveFromPlaylist = { onRemoveTrackFromPlaylist(activePl.id, track.uri) },
                                onDelete = { pendingDeleteTrack = track }
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(NeonViolet.copy(alpha = 0.22f))
                                .border(1.dp, MsPrimaryGradient, RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = CyberCyan)
                        }
                        Column {
                            Text(
                                text = strings.navMusic,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${tracks.size} ${strings.songsTabLabel} • ${playlists.size} ${strings.playlistsTabLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isScanningAudio) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(18.dp)
                                    .padding(end = 6.dp),
                                strokeWidth = 2.dp,
                                color = CyberCyan
                            )
                        }
                        // Audio Sleep Mode quick button / live countdown pill
                        if (playbackState.sleepTimerActive) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = NeonViolet.copy(alpha = 0.28f),
                                modifier = Modifier
                                    .border(1.dp, CyberCyan.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showAudioSleepSheet = true }
                                    .testTag("music_sleep_mode_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Bedtime, contentDescription = strings.audioSleepTitle, tint = CyberCyan, modifier = Modifier.size(15.dp))
                                    Text(
                                        text = if (playbackState.sleepTimerEndOfTrack) "End" else SubtitleSyncEngine.formatTimestamp(playbackState.sleepTimerRemainingMs),
                                        fontFamily = MonoFontFamily,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        } else {
                            IconButton(
                                onClick = { showAudioSleepSheet = true },
                                modifier = Modifier.testTag("music_sleep_mode_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bedtime,
                                    contentDescription = strings.audioSleepTitle,
                                    tint = CyberCyan
                                )
                            }
                        }
                        IconButton(
                            onClick = onOpenGlobalSearch,
                            modifier = Modifier.testTag("music_global_search_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = strings.globalSearchTitle,
                                tint = CyberCyan
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Songs / Playlists Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            leadingIcon = { Icon(Icons.Outlined.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("${strings.songsTabLabel} (${tracks.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("music_tab_songs")
                        )
                        FilterChip(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("${strings.playlistsTabLabel} (${playlists.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("music_tab_playlists")
                        )
                    }

                    if (selectedTab == 1) {
                        Button(
                            onClick = { showCreatePlaylistDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                            modifier = Modifier.testTag("create_playlist_btn")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(strings.newBadge, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (!hasAudioPermission) {
                    EmptyStateCard(
                        icon = Icons.Outlined.LibraryMusic,
                        title = "Allow Audio Access",
                        body = "Grant audio permission so MS Player can display and play all music and audio files stored on your device.",
                        actionLabel = "Allow Audio Access",
                        onAction = onRequestAudioPermission
                    )
                } else if (selectedTab == 0) {
                    if (tracks.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Outlined.LibraryMusic,
                            title = "No Audio Files Found",
                            body = "Audio files (MP3, M4A, FLAC, WAV, OGG) stored on your phone will automatically appear here."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = if (playbackState.currentTrack != null) 88.dp else 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(tracks, key = { _, t -> t.uri }) { idx, track ->
                                AudioTrackCard(
                                    track = track,
                                    isPlaying = playbackState.currentTrack?.uri == track.uri && playbackState.isPlaying,
                                    isCurrent = playbackState.currentTrack?.uri == track.uri,
                                    onPlay = { onPlayQueue(tracks, idx) },
                                    onAddToPlaylist = { trackForPlaylistPicker = track },
                                    onRemoveFromPlaylist = null,
                                    onDelete = { pendingDeleteTrack = track }
                                )
                            }
                        }
                    }
                } else {
                    if (playlists.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                            title = strings.noPlaylistsYetTitle,
                            body = "Create custom music playlists to organize your favorite tracks.",
                            actionLabel = strings.newPlaylistLabel,
                            onAction = { showCreatePlaylistDialog = true }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = if (playbackState.currentTrack != null) 88.dp else 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(playlists, key = { it.id }) { pl ->
                                val count = remember(playlistTracks, pl.id) {
                                    playlistTracks.count { it.playlistId == pl.id }
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { selectedPlaylist = pl }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(NeonViolet.copy(alpha = 0.22f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, tint = CyberCyan)
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "$count track(s)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete playlist",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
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

        // Sticky Mini Audio Player Bar with real Album Artwork
        val currentTrack = playbackState.currentTrack
        if (currentTrack != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .border(1.2.dp, MsPrimaryGradient, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { showNowPlayingSheet = true }
                    .testTag("music_mini_player")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AlbumArtThumbnail(
                        track = currentTrack,
                        size = 42.dp,
                        cornerRadius = 10.dp,
                        isPlaying = playbackState.isPlaying,
                        isHighlighted = true
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentTrack.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentTrack.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            showLyricsInNowPlaying = true
                            showNowPlayingSheet = true
                        },
                        modifier = Modifier.testTag("mini_player_lyrics_btn")
                    ) {
                        Icon(
                            Icons.Filled.Lyrics,
                            contentDescription = "Lyrics",
                            tint = if (currentTrackLyrics != null && !currentTrackLyrics.isEmpty) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onTogglePlayPause) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Play or pause music",
                            tint = CyberCyan
                        )
                    }
                    IconButton(onClick = onNextTrack) {
                        Icon(Icons.Filled.SkipNext, contentDescription = "Next track")
                    }
                }
            }
        }
    }

    // Compact-by-Default Now Playing Audio Panel (Tap header/expand for Full Screen, X to close!)
    if (showNowPlayingSheet && playbackState.currentTrack != null) {
        val track = playbackState.currentTrack
        Dialog(
            onDismissRequest = { showNowPlayingSheet = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable { showNowPlayingSheet = false },
                contentAlignment = if (nowPlayingFullScreen) Alignment.Center else Alignment.BottomCenter
            ) {
                Surface(
                    shape = if (nowPlayingFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = if (nowPlayingFullScreen) {
                        Modifier
                            .fillMaxSize()
                            .clickable(enabled = false) {}
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = if (showLyricsInNowPlaying) 580.dp else 490.dp)
                            .border(1.dp, NeonViolet.copy(alpha = 0.45f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .clickable(enabled = false) {}
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (nowPlayingFullScreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier.navigationBarsPadding())
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Top Compact Bar: Switcher (Player / Lyrics), Sleep Mode, Fullscreen toggle, and Close (X)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { nowPlayingFullScreen = !nowPlayingFullScreen },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = !showLyricsInNowPlaying,
                                onClick = { showLyricsInNowPlaying = false },
                                leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("Player", fontSize = 11.5.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonViolet.copy(alpha = 0.28f),
                                    selectedLabelColor = CyberCyan,
                                    selectedLeadingIconColor = CyberCyan
                                ),
                                modifier = Modifier.testTag("now_playing_artwork_tab")
                            )
                            FilterChip(
                                selected = showLyricsInNowPlaying,
                                onClick = { showLyricsInNowPlaying = true },
                                leadingIcon = { Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = {
                                    val count = currentTrackLyrics?.lines?.size ?: 0
                                    Text(if (count > 0) "Lyrics ($count)" else "Lyrics", fontSize = 11.5.sp)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeonViolet.copy(alpha = 0.28f),
                                    selectedLabelColor = CyberCyan,
                                    selectedLeadingIconColor = CyberCyan
                                ),
                                modifier = Modifier.testTag("now_playing_lyrics_tab")
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { showAudioSleepSheet = true },
                                modifier = Modifier.size(34.dp).testTag("now_playing_sleep_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bedtime,
                                    contentDescription = strings.audioSleepTitle,
                                    tint = if (playbackState.sleepTimerActive) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { nowPlayingFullScreen = !nowPlayingFullScreen },
                                modifier = Modifier.size(34.dp).testTag("now_playing_fullscreen_toggle")
                            ) {
                                Icon(
                                    imageVector = if (nowPlayingFullScreen) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                                    contentDescription = if (nowPlayingFullScreen) "Compact view" else "Full screen",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { showNowPlayingSheet = false },
                                modifier = Modifier.size(34.dp).testTag("now_playing_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (!showLyricsInNowPlaying) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(if (nowPlayingFullScreen) 28.dp else 20.dp))
                                    .clickable { nowPlayingFullScreen = !nowPlayingFullScreen }
                                    .testTag("audio_now_playing_visual_box")
                            ) {
                                AudioNowPlayingVisual(
                                    track = track,
                                    theme = audioPlayerTheme,
                                    isPlaying = playbackState.isPlaying,
                                    size = if (nowPlayingFullScreen) 216.dp else 134.dp
                                )
                            }
                            Text(
                                text = track.title,
                                style = if (nowPlayingFullScreen) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${track.artist} • ${track.album}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Selectable Audio Player Themes (Spinning Disc, Spinning Song Art, Neon Pulse, Galaxy Orbit, Classic)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .testTag("audio_theme_selector_row"),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AudioPlayerTheme.entries.forEach { themeOption ->
                                    val selected = audioPlayerTheme == themeOption
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onSelectAudioPlayerTheme(themeOption) },
                                        label = {
                                            Text(
                                                text = themeOption.label,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = NeonViolet.copy(alpha = 0.3f),
                                            selectedLabelColor = CyberCyan
                                        ),
                                        modifier = Modifier.testTag("audio_theme_chip_${themeOption.name.lowercase()}")
                                    )
                                }
                            }
                            if (playbackState.sleepTimerActive) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = NeonViolet.copy(alpha = 0.2f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showAudioSleepSheet = true }
                                ) {
                                    Text(
                                        text = if (playbackState.sleepTimerEndOfTrack) {
                                            "Sleep Mode: Stops after this track"
                                        } else {
                                            "Sleep Mode: ${SubtitleSyncEngine.formatTimestamp(playbackState.sleepTimerRemainingMs)} left"
                                        },
                                        fontSize = 11.sp,
                                        color = CyberCyan,
                                        fontFamily = MonoFontFamily,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        } else {
                            SynchronizedLyricsPanel(
                                track = track,
                                lyrics = currentTrackLyrics,
                                positionMs = playbackState.positionMs,
                                expandedHeight = nowPlayingFullScreen,
                                onSeekTo = onSeekTo,
                                onPickLrcFile = onPickLrcFile,
                                onOpenPasteDialog = { showPasteLyricsDialog = true },
                                onClearLyrics = onClearLyrics
                            )
                        }

                        val totalMs = playbackState.durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(1L)
                        val posMs = playbackState.positionMs.coerceIn(0L, totalMs)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Slider(
                                value = posMs.toFloat(),
                                onValueChange = { onSeekTo(it.toLong()) },
                                valueRange = 0f..totalMs.toFloat(),
                                colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = SubtitleSyncEngine.formatTimestamp(posMs),
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = SubtitleSyncEngine.formatTimestamp(totalMs),
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onToggleShuffle) {
                                Icon(
                                    imageVector = Icons.Filled.Shuffle,
                                    contentDescription = "Shuffle",
                                    tint = if (playbackState.shuffleEnabled) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = onPreviousTrack) {
                                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(30.dp))
                            }
                            Surface(
                                shape = CircleShape,
                                color = NeonViolet,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onTogglePlayPause)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = "Play or Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            IconButton(onClick = onNextTrack) {
                                Icon(Icons.Filled.SkipNext, contentDescription = "Next", modifier = Modifier.size(30.dp))
                            }
                            IconButton(onClick = onCycleRepeat) {
                                Icon(
                                    imageVector = if (playbackState.repeatMode == MusicRepeatMode.ONE) {
                                        Icons.Filled.RepeatOne
                                    } else {
                                        Icons.Filled.Repeat
                                    },
                                    contentDescription = "Repeat mode",
                                    tint = if (playbackState.repeatMode != MusicRepeatMode.OFF) {
                                        CyberCyan
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Compact-by-Default Audio Sleep Mode Dialog (Tap-to-Fullscreen + X close button)
    if (showAudioSleepSheet) {
        AudioSleepModeDialog(
            playbackState = playbackState,
            onDismiss = { showAudioSleepSheet = false },
            onSelectMinutes = { mins ->
                onStartAudioSleepTimer(mins)
                showAudioSleepSheet = false
            },
            onSelectEndOfTrack = {
                onStartAudioSleepEndOfTrack()
                showAudioSleepSheet = false
            },
            onCancelTimer = {
                onCancelAudioSleepTimer()
            }
        )
    }

    // Paste Plain or .LRC Lyrics Dialog (Auto-Syncs with Song Duration)
    if (showPasteLyricsDialog && playbackState.currentTrack != null) {
        PasteLyricsDialog(
            trackTitle = playbackState.currentTrack.title,
            initialText = currentTrackLyrics?.lines?.joinToString("\n") { it.text }.orEmpty(),
            onDismiss = { showPasteLyricsDialog = false },
            onConfirmPaste = { rawText ->
                onPasteLyricsText(rawText)
                showPasteLyricsDialog = false
            }
        )
    }

    // Manual Lyrics & Timestamp Editor Dialog
    if (showLyricsEditorDialog && playbackState.currentTrack != null) {
        LyricsEditorDialog(
            trackTitle = playbackState.currentTrack.title,
            initialLines = currentTrackLyrics?.lines ?: emptyList(),
            currentPositionMs = playbackState.positionMs,
            onDismiss = { showLyricsEditorDialog = false },
            onSave = { updatedLines ->
                onSaveLyricsLines(updatedLines)
                showLyricsEditorDialog = false
            }
        )
    }

    // Create Playlist Dialog
    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text(strings.newPlaylistLabel, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text(strings.playlistNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylist(newPlaylistName.trim())
                            newPlaylistName = ""
                            showCreatePlaylistDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                ) {
                    Text(strings.createLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Add Track to Playlist Picker Dialog
    val trackToAdd = trackForPlaylistPicker
    if (trackToAdd != null) {
        AlertDialog(
            onDismissRequest = { trackForPlaylistPicker = null },
            title = { Text(strings.addToPlaylistLabel, fontWeight = FontWeight.Bold) },
            text = {
                if (playlists.isEmpty()) {
                    Text(strings.noPlaylistsYetTitle)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        playlists.forEach { pl ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAddTrackToPlaylist(pl.id, trackToAdd.uri)
                                        trackForPlaylistPicker = null
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = CyberCyan)
                                    Text(pl.name, style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    trackForPlaylistPicker = null
                    showCreatePlaylistDialog = true
                }) {
                    Text(strings.newPlaylistLabel, color = CyberCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { trackForPlaylistPicker = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    // Real Permanent Storage Delete Confirmation for Audio Files
    val audioToDelete = pendingDeleteTrack
    if (audioToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteTrack = null },
            title = { Text(strings.deleteOriginalTitle, fontWeight = FontWeight.Bold) },
            text = {
                Text("This will permanently delete \"${audioToDelete.title}\" from your device storage. This action cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteTrack = null
                        onDeleteAudioTrack(audioToDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White)
                ) {
                    Text(strings.deletePermanentlyButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTrack = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun SynchronizedLyricsPanel(
    track: AudioTrack,
    lyrics: ParsedLyrics?,
    positionMs: Long,
    expandedHeight: Boolean = false,
    onSeekTo: (Long) -> Unit,
    onPickLrcFile: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onClearLyrics: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lines = lyrics?.lines.orEmpty()
    val offsetMs = lyrics?.offsetMs ?: 0L
    val isRealTimedLrc = remember(lyrics, lines) {
        val label = lyrics?.sourceLabel.orEmpty()
        lines.size > 1 &&
            lines.distinctBy { it.timestampMs }.size > 1 &&
            (label.contains("LRC", ignoreCase = true) || label.contains("Timed", ignoreCase = true))
    }
    val activeIdx by remember(lines, positionMs, offsetMs, isRealTimedLrc) {
        derivedStateOf {
            if (isRealTimedLrc) LrcLyricsEngine.findActiveLineIndex(lines, positionMs, offsetMs) else -1
        }
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val viewportHeightDp = if (expandedHeight) 320.dp else 195.dp
    val centerOffsetPx = with(density) { (viewportHeightDp * 0.3f).roundToPx() }
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(activeIdx, isRealTimedLrc, isUserDragging) {
        if (isRealTimedLrc && !isUserDragging && activeIdx in lines.indices) {
            runCatching { listState.animateScrollToItem(activeIdx, -centerOffsetPx) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("music_synchronized_lyrics_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Simple, Reliable Lyrics Notes & Copy Action Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpenPasteDialog,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("lyrics_paste_btn")
            ) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (lines.isEmpty()) "Paste Lyrics" else "Edit", fontSize = 11.5.sp, maxLines = 1, fontWeight = FontWeight.Bold)
            }
            if (lines.isNotEmpty()) {
                Button(
                    onClick = {
                        val plainLyrics = lines.joinToString("\n") { it.text }
                        clipboard.setText(AnnotatedString(plainLyrics))
                        Toast.makeText(context, "Lyrics copied", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyberCyan, contentColor = Color.Black),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("lyrics_copy_all_btn")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy", fontSize = 11.5.sp, maxLines = 1, fontWeight = FontWeight.ExtraBold)
                }
            }
            OutlinedButton(
                onClick = onPickLrcFile,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                modifier = Modifier.testTag("lyrics_load_lrc_btn")
            ) {
                Icon(Icons.Outlined.FileOpen, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text(".LRC", fontSize = 11.sp, maxLines = 1)
            }
            if (lines.isNotEmpty()) {
                IconButton(
                    onClick = onClearLyrics,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("lyrics_clear_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Clear lyrics",
                        tint = AlertCrimson,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Scrollable Clean Lyrics Box (Saved Notes + optional passive timed .LRC highlighting)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0E0B1A),
            modifier = Modifier
                .fillMaxWidth()
                .height(viewportHeightDp)
                .border(1.dp, NeonViolet.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
        ) {
            if (lines.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Lyrics, contentDescription = null, tint = NeonViolet, modifier = Modifier.size(34.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Save Lyrics for This Song",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Copy & paste song lyrics here to keep them saved with this audio, or open a timed .LRC file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onOpenPasteDialog,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                        modifier = Modifier.testTag("lyrics_empty_paste_btn")
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste & Save Lyrics", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(lines, key = { idx, _ -> "${track.uri}_$idx" }) { idx, line ->
                        val isActive = isRealTimedLrc && idx == activeIdx
                        val effectiveMs = (line.timestampMs + offsetMs).coerceAtLeast(0L)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isActive) NeonViolet.copy(alpha = 0.34f) else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isActive) {
                                        Modifier.border(0.9.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clip(RoundedCornerShape(10.dp))
                                .then(
                                    if (isRealTimedLrc) {
                                        Modifier.clickable { onSeekTo(effectiveMs) }
                                    } else {
                                        Modifier
                                    }
                                )
                                .testTag("lyric_line_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isRealTimedLrc) {
                                    Text(
                                        text = LrcLyricsEngine.formatLrcTimestamp(effectiveMs),
                                        fontFamily = MonoFontFamily,
                                        fontSize = 10.sp,
                                        color = if (isActive) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                Text(
                                    text = line.text,
                                    style = if (isActive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isActive) Color.White else Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasteLyricsDialog(
    trackTitle: String,
    initialText: String,
    onDismiss: () -> Unit,
    onConfirmPaste: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var lyricsText by remember(initialText) { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Paste Song Lyrics", fontWeight = FontWeight.Bold)
                Text(
                    text = trackTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Plain lyrics or [mm:ss] .LRC supported",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyberCyan
                    )
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) {
                                lyricsText = clip
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("lyrics_paste_clipboard_btn")
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clipboard", fontSize = 11.5.sp)
                    }
                }
                OutlinedTextField(
                    value = lyricsText,
                    onValueChange = { lyricsText = it },
                    placeholder = { Text("Paste full song lyrics here, one line per verse...") },
                    singleLine = false,
                    minLines = 7,
                    maxLines = 13,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyrics_paste_multiline_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (lyricsText.isNotBlank()) {
                        onConfirmPaste(lyricsText)
                    }
                },
                enabled = lyricsText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                modifier = Modifier.testTag("lyrics_paste_save_btn")
            ) {
                Text("Save Lyrics", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun LyricsEditorDialog(
    trackTitle: String,
    initialLines: List<LyricLine>,
    currentPositionMs: Long,
    onDismiss: () -> Unit,
    onSave: (List<LyricLine>) -> Unit
) {
    val editableLines = remember(initialLines) {
        mutableStateListOf<LyricLine>().apply { addAll(initialLines) }
    }
    var newLineText by remember { mutableStateOf("") }
    var editingIndex by remember { mutableIntStateOf(-1) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Edit Synchronized Lyrics", fontWeight = FontWeight.Bold)
                Text(
                    text = trackTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Add / Update line at current playback timestamp
                OutlinedTextField(
                    value = newLineText,
                    onValueChange = { newLineText = it },
                    label = {
                        Text(
                            if (editingIndex >= 0) "Update lyric text"
                            else "New line at ${LrcLyricsEngine.formatLrcTimestamp(currentPositionMs)}"
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lyrics_editor_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val clean = newLineText.trim()
                            if (clean.isNotEmpty()) {
                                if (editingIndex in editableLines.indices) {
                                    val old = editableLines[editingIndex]
                                    editableLines[editingIndex] = old.copy(text = clean)
                                    editingIndex = -1
                                } else {
                                    editableLines.add(LyricLine(currentPositionMs, clean))
                                    editableLines.sortBy { it.timestampMs }
                                }
                                newLineText = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("lyrics_editor_add_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (editingIndex >= 0) "Update" else "Add at Current Time", fontSize = 12.sp)
                    }
                    if (editingIndex >= 0) {
                        TextButton(onClick = {
                            editingIndex = -1
                            newLineText = ""
                        }) {
                            Text("Cancel Edit", fontSize = 12.sp)
                        }
                    }
                }

                // Editable Line List
                if (editableLines.isEmpty()) {
                    Text(
                        text = "Play the song and add lines at the exact timestamp they are sung.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(editableLines) { idx, item ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = LrcLyricsEngine.formatLrcTimestamp(item.timestampMs),
                                        fontFamily = MonoFontFamily,
                                        fontSize = 10.5.sp,
                                        color = CyberCyan
                                    )
                                    Text(
                                        text = item.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                editingIndex = idx
                                                newLineText = item.text
                                            }
                                    )
                                    IconButton(
                                        onClick = {
                                            editableLines[idx] = item.copy(timestampMs = currentPositionMs)
                                            editableLines.sortBy { it.timestampMs }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Filled.Schedule, contentDescription = "Stamp current time", tint = CyberCyan, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            if (editingIndex == idx) {
                                                editingIndex = -1
                                                newLineText = ""
                                            }
                                            editableLines.removeAt(idx)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete line", tint = AlertCrimson, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(editableLines.sortedBy { it.timestampMs }) },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("lyrics_editor_save_btn")
            ) {
                Text("Save Lyrics")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun AlbumArtThumbnail(
    track: AudioTrack,
    size: Dp,
    cornerRadius: Dp,
    isPlaying: Boolean,
    isHighlighted: Boolean,
    maxBitmapSizePx: Int = 256
) {
    val context = LocalContext.current
    val artworkBitmap by produceState<Bitmap?>(initialValue = null, key1 = track.uri, key2 = track.albumArtUri) {
        value = withContext(Dispatchers.IO) {
            MusicPlayerManager.loadAlbumArtBitmap(context, track, maxSizePx = maxBitmapSizePx)
        }
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    listOf(NeonViolet.copy(alpha = 0.34f), ElectricPurple.copy(alpha = 0.22f), CyberCyan.copy(alpha = 0.22f))
                )
            )
            .border(
                width = if (isHighlighted) 1.5.dp else 1.dp,
                brush = if (isHighlighted) MsPrimaryGradient else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f))),
                shape = RoundedCornerShape(cornerRadius)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (artworkBitmap != null) {
            Image(
                bitmap = artworkBitmap!!.asImageBitmap(),
                contentDescription = "${track.title} album artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(14.dp))
                }
            }
        } else {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                contentDescription = null,
                tint = if (isHighlighted) CyberCyan else Color.White,
                modifier = Modifier.size(size * 0.48f)
            )
        }
    }
}

@Composable
private fun AudioTrackCard(
    track: AudioTrack,
    isPlaying: Boolean,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onAddToPlaylist: (() -> Unit)?,
    onRemoveFromPlaylist: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isCurrent) NeonViolet.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isCurrent) NeonViolet.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onPlay)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AlbumArtThumbnail(
                track = track,
                size = 50.dp,
                cornerRadius = 12.dp,
                isPlaying = isPlaying,
                isHighlighted = isCurrent,
                maxBitmapSizePx = 192
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) CyberCyan else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sizeStr = remember(track.sizeBytes) { formatFileSize(track.sizeBytes) }
                Text(
                    text = buildList {
                        add(track.artist)
                        if (track.durationMs > 0L) add(SubtitleSyncEngine.formatTimestamp(track.durationMs))
                        if (sizeStr.isNotEmpty()) add(sizeStr)
                    }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Track options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (onAddToPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(strings.addToPlaylistLabel) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = CyberCyan) },
                            onClick = {
                                menuExpanded = false
                                onAddToPlaylist()
                            }
                        )
                    }
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text(strings.removeFromPlaylistLabel) },
                            onClick = {
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(strings.deleteFileLabel, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AudioSleepModeDialog(
    playbackState: MusicPlaybackState,
    onDismiss: () -> Unit,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit
) {
    val strings = LocalAppStrings.current
    var isFullScreen by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isFullScreen) 0.9f else 0.56f)),
            contentAlignment = if (isFullScreen) Alignment.Center else Alignment.BottomCenter
        ) {
            Surface(
                shape = if (isFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .then(
                        if (isFullScreen) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                        }
                    )
                    .border(
                        1.dp,
                        NeonViolet.copy(alpha = 0.5f),
                        if (isFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(22.dp)
                    )
                    .testTag("audio_sleep_mode_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isFullScreen = !isFullScreen },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Bedtime, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(20.dp))
                            Text(
                                text = strings.audioSleepTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(
                            onClick = { isFullScreen = !isFullScreen },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (isFullScreen) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                                contentDescription = if (isFullScreen) "Compact view" else "Full screen",
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("audio_sleep_close_x")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                        }
                    }

                    if (playbackState.sleepTimerActive) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NeonViolet.copy(alpha = 0.22f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, CyberCyan.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (playbackState.sleepTimerEndOfTrack) {
                                        "Active: Stop after current song"
                                    } else {
                                        "Active: ${SubtitleSyncEngine.formatTimestamp(playbackState.sleepTimerRemainingMs)} remaining"
                                    },
                                    color = CyberCyan,
                                    fontFamily = MonoFontFamily,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = onCancelTimer) {
                                    Text("Turn Off", color = AlertCrimson, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Automatically pause music after your selected time:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(5, 10, 15, 20, 30, 45, 60, 90).forEach { mins ->
                            FilterChip(
                                selected = false,
                                onClick = { onSelectMinutes(mins) },
                                label = { Text("${mins}m", fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.testTag("audio_sleep_${mins}m")
                            )
                        }
                    }

                    Button(
                        onClick = onSelectEndOfTrack,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("audio_sleep_end_of_track")
                    ) {
                        Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop at End of Current Track", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
