package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DownloadedVideoEntity
import com.example.data.VideoRecordEntity
import com.example.i18n.LocalAppStrings
import com.example.music.AudioTrack
import com.example.subtitle.SubtitleSyncEngine
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.VideoListCard
import com.example.ui.components.formatFileSize
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.NeonViolet
import com.example.viewmodel.FolderSummary

/**
 * Global Search Screen — Searches across:
 * - Local Video files (title & folder)
 * - Music / Audio files (title, artist, album, folder)
 * - Downloaded files (title & storage path)
 * - Folders (drill-down to videos in matched folder)
 */
@Composable
fun GlobalSearchScreen(
    localVideos: List<VideoRecordEntity>,
    folders: List<FolderSummary>,
    audioTracks: List<AudioTrack>,
    downloadedVideos: List<DownloadedVideoEntity>,
    onBack: () -> Unit,
    onPlayVideo: (VideoRecordEntity) -> Unit,
    onToggleFavoriteVideo: (VideoRecordEntity) -> Unit,
    onPlayAudioTrack: (List<AudioTrack>, Int) -> Unit,
    onPlayDownloadedVideo: (DownloadedVideoEntity) -> Unit,
    onSubmitAdminTrigger: ((String) -> Boolean)? = null
) {
    val strings = LocalAppStrings.current
    var query by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BackHandler {
        if (selectedFolder != null) {
            selectedFolder = null
        } else {
            onBack()
        }
    }

    val normalized = query.trim()

    val matchedFolders = remember(folders, normalized) {
        if (normalized.isEmpty()) emptyList()
        else folders.filter { it.folderName.contains(normalized, ignoreCase = true) }
    }
    val matchedVideos = remember(localVideos, normalized) {
        if (normalized.isEmpty()) emptyList()
        else localVideos.filter {
            it.title.contains(normalized, ignoreCase = true) ||
                it.folderName.contains(normalized, ignoreCase = true)
        }
    }
    val matchedAudio = remember(audioTracks, normalized) {
        if (normalized.isEmpty()) emptyList()
        else audioTracks.filter {
            it.title.contains(normalized, ignoreCase = true) ||
                it.artist.contains(normalized, ignoreCase = true) ||
                it.album.contains(normalized, ignoreCase = true) ||
                it.folderName.contains(normalized, ignoreCase = true)
        }
    }
    val matchedDownloads = remember(downloadedVideos, normalized) {
        if (normalized.isEmpty()) emptyList()
        else downloadedVideos.filter {
            it.title.contains(normalized, ignoreCase = true) ||
                it.localPath.contains(normalized, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        if (selectedFolder != null) {
            val folderVideos = remember(localVideos, selectedFolder) {
                localVideos.filter { it.folderName == selectedFolder }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = { selectedFolder = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to search")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(selectedFolder!!, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${folderVideos.size} ${strings.videosCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(folderVideos, key = { it.uri }) { video ->
                    VideoListCard(
                        video = video,
                        onPlay = { onPlayVideo(video) },
                        onToggleFavorite = { onToggleFavoriteVideo(video) }
                    )
                }
            }
            return
        }

        // Top Search Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("global_search_back")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }

            val keyboardController = LocalSoftwareKeyboardController.current
            val submitSearchAction = {
                keyboardController?.hide()
                val triggered = onSubmitAdminTrigger?.invoke(query) == true
                if (triggered) {
                    query = ""
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.globalSearchPlaceholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = CyberCyan) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { submitSearchAction() },
                    onDone = { submitSearchAction() },
                    onGo = { submitSearchAction() },
                    onSend = { submitSearchAction() },
                    onNext = { submitSearchAction() }
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyberCyan,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type == KeyEventType.KeyUp &&
                            (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                        ) {
                            submitSearchAction()
                            true
                        } else {
                            false
                        }
                    }
                    .testTag("global_search_input")
            )

            FilledTonalIconButton(
                onClick = submitSearchAction,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = NeonViolet.copy(alpha = 0.25f),
                    contentColor = CyberCyan
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("global_search_submit_btn")
            ) {
                Icon(Icons.Outlined.Search, contentDescription = "Search")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (normalized.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Outlined.Search,
                title = strings.globalSearchTitle,
                body = "Search instantly across ${localVideos.size} videos, ${audioTracks.size} music tracks, ${downloadedVideos.size} downloads, and ${folders.size} folders."
            )
        } else if (matchedFolders.isEmpty() && matchedVideos.isEmpty() && matchedAudio.isEmpty() && matchedDownloads.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Outlined.Search,
                title = "No Matches Found",
                body = "Nothing matched \"$normalized\" across videos, music, downloads, or folders."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (matchedFolders.isNotEmpty()) {
                    item(key = "hdr_folders") {
                        SearchSectionHeader("Folders", matchedFolders.size)
                    }
                    items(matchedFolders, key = { "folder_${it.folderName}" }) { folder ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedFolder = folder.folderName }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(NeonViolet.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Folder, contentDescription = null, tint = CyberCyan)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(folder.folderName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${folder.videoCount} ${strings.videosCount}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (matchedVideos.isNotEmpty()) {
                    item(key = "hdr_videos") {
                        SearchSectionHeader("Videos", matchedVideos.size)
                    }
                    items(matchedVideos, key = { "vid_${it.uri}" }) { video ->
                        VideoListCard(
                            video = video,
                            onPlay = { onPlayVideo(video) },
                            onToggleFavorite = { onToggleFavoriteVideo(video) }
                        )
                    }
                }

                if (matchedAudio.isNotEmpty()) {
                    item(key = "hdr_music") {
                        SearchSectionHeader("Music", matchedAudio.size)
                    }
                    items(matchedAudio, key = { "aud_${it.uri}" }) { track ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val idx = matchedAudio.indexOfFirst { it.uri == track.uri }.coerceAtLeast(0)
                                    onPlayAudioTrack(matchedAudio, idx)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ElectricPurple.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = ElectricPurple)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${track.artist} • ${SubtitleSyncEngine.formatTimestamp(track.durationMs)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (matchedDownloads.isNotEmpty()) {
                    item(key = "hdr_downloads") {
                        SearchSectionHeader("Downloads", matchedDownloads.size)
                    }
                    items(matchedDownloads, key = { "dl_${it.id}" }) { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPlayDownloadedVideo(item) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(ElectricBlue.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.DownloadDone, contentDescription = null, tint = CyberCyan)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${formatFileSize(item.sizeBytes)} • ${item.localPath}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun SearchSectionHeader(title: String, count: Int) {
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
            color = CyberCyan,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
