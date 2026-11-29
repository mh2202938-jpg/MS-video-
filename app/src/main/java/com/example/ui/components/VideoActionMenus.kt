package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.TrashedVideoItem
import com.example.data.VideoPlaylist
import com.example.data.VideoRecordEntity
import com.example.editor.SpaceSaverPreset
import com.example.editor.UtilityTaskState
import com.example.editor.VideoMediaInfo
import com.example.editor.VideoUtilityEngine
import com.example.subtitle.SubtitleSyncEngine
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NewBadgeRed = Color(0xFFEF4444)

/**
 * Full Video Three-Dot (⋮) Bottom Sheet with all 12 requested actions + Edit Video.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoThreeDotMenuSheet(
    video: VideoRecordEntity,
    onDismiss: () -> Unit,
    onConvertToMp3: () -> Unit,
    onBackgroundPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFileTransfer: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onMoveToPrivacyFolder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onSaveMoreSpace: () -> Unit,
    onFileInfo: () -> Unit,
    onMutePlay: () -> Unit,
    onShare: () -> Unit,
    onEditVideo: () -> Unit,
    onCastToTv: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF1F1F24),
        contentColor = Color.White,
        modifier = Modifier.testTag("video_three_dot_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp)
        ) {
            // Video Header Preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                VideoThumbnailBox(
                    video = video,
                    modifier = Modifier
                        .width(84.dp)
                        .aspectRatio(16f / 9f)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = video.title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildList {
                            val sz = formatFileSize(video.sizeBytes)
                            if (sz.isNotBlank()) add(sz)
                            if (video.durationMs > 0L) add(SubtitleSyncEngine.formatTimestamp(video.durationMs))
                            if (video.folderName.isNotBlank()) add(video.folderName)
                        }.joinToString(" • "),
                        color = Color.White.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = Color.White.copy(alpha = 0.1f)
            )

            // 1. Convert to mp3
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Filled.Headphones,
                    label = "Convert to mp3",
                    testTag = "menu_convert_mp3",
                    onClick = { onDismiss(); onConvertToMp3() }
                )
            }
            // 2. Background play
            VideoMenuActionRow(
                icon = Icons.Filled.MusicNote,
                label = "Background play",
                testTag = "menu_background_play",
                onClick = { onDismiss(); onBackgroundPlay() }
            )
            // 2b. Cast to TV NEW
            if (onCastToTv != null) {
                VideoMenuActionRow(
                    icon = Icons.Filled.Cast,
                    iconTint = CyberCyan,
                    label = "Cast to TV",
                    showNewBadge = true,
                    testTag = "menu_cast_to_tv",
                    onClick = { onDismiss(); onCastToTv() }
                )
            }
            // 3. Favorite
            VideoMenuActionRow(
                icon = if (video.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                iconTint = if (video.isFavorite) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.78f),
                label = if (video.isFavorite) "Remove from Favorite" else "Favorite",
                testTag = "menu_favorite",
                onClick = { onDismiss(); onToggleFavorite() }
            )
            // 4. File Transfer NEW
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Filled.SwapHoriz,
                    label = "File Transfer",
                    showNewBadge = true,
                    testTag = "menu_file_transfer",
                    onClick = { onDismiss(); onFileTransfer() }
                )
            }
            // 5. Add to playlist
            VideoMenuActionRow(
                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                label = "Add to playlist",
                testTag = "menu_add_playlist",
                onClick = { onDismiss(); onAddToPlaylist() }
            )
            // 6. Move into Privacy Folder NEW
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Outlined.Lock,
                    label = "Move into Privacy Folder",
                    showNewBadge = true,
                    testTag = "menu_privacy_folder",
                    onClick = { onDismiss(); onMoveToPrivacyFolder() }
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 18.dp),
                color = Color.White.copy(alpha = 0.08f)
            )

            // 7. Rename
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Outlined.Edit,
                    label = "Rename",
                    testTag = "menu_rename",
                    onClick = { onDismiss(); onRename() }
                )
            }
            // 8. Delete (Trash File or Permanent)
            VideoMenuActionRow(
                icon = Icons.Outlined.DeleteOutline,
                iconTint = AlertCrimson,
                label = "Delete",
                testTag = "menu_delete",
                onClick = { onDismiss(); onDelete() }
            )
            // 9. Save More Space NEW
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Outlined.CleaningServices,
                    label = "Save More Space",
                    showNewBadge = true,
                    testTag = "menu_save_space",
                    onClick = { onDismiss(); onSaveMoreSpace() }
                )
            }
            // 10. File info
            VideoMenuActionRow(
                icon = Icons.Outlined.Info,
                label = "File info",
                testTag = "menu_file_info",
                onClick = { onDismiss(); onFileInfo() }
            )
            // 11. Mute play
            VideoMenuActionRow(
                icon = Icons.AutoMirrored.Filled.VolumeOff,
                label = "Mute play",
                testTag = "menu_mute_play",
                onClick = { onDismiss(); onMutePlay() }
            )
            // 12. Share
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Outlined.Share,
                    label = "Share",
                    testTag = "menu_share",
                    onClick = { onDismiss(); onShare() }
                )
            }
            // Bonus: Edit Video (preserves built-in Video Editor shortcut)
            if (!video.isOnline) {
                VideoMenuActionRow(
                    icon = Icons.Filled.ContentCut,
                    iconTint = CyberCyan,
                    label = "Edit Video",
                    testTag = "menu_edit_video",
                    onClick = { onDismiss(); onEditVideo() }
                )
            }
        }
    }
}

@Composable
private fun VideoMenuActionRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = Color.White.copy(alpha = 0.78f),
    showNewBadge: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = iconTint,
            modifier = Modifier.size(23.dp)
        )
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
        if (showNewBadge) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = NewBadgeRed
            ) {
                Text(
                    text = "NEW",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                )
            }
        }
    }
}

/**
 * Rename Video Dialog.
 */
@Composable
fun RenameVideoDialog(
    video: VideoRecordEntity,
    onDismiss: () -> Unit,
    onConfirmRename: (String) -> Unit
) {
    var nameInput by remember(video.uri) {
        mutableStateOf(video.title.substringBeforeLast('.').ifBlank { video.title })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename Video", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter a new name for this video file:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text("File name") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_video_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (nameInput.trim().isNotEmpty()) {
                        onConfirmRename(nameInput.trim())
                        onDismiss()
                    }
                },
                enabled = nameInput.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("confirm_rename_btn")
            ) {
                Text("Rename", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Real File Info Metadata Dialog (reads MediaStore + MediaMetadataRetriever).
 */
@Composable
fun VideoFileInfoDialog(
    video: VideoRecordEntity,
    onInspectInfo: suspend (VideoRecordEntity) -> VideoMediaInfo,
    onDismiss: () -> Unit
) {
    val info by produceState<VideoMediaInfo?>(initialValue = null, key1 = video.uri) {
        value = onInspectInfo(video)
    }
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File Info", fontWeight = FontWeight.Bold) },
        text = {
            val data = info
            if (data == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(color = CyberCyan, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Reading media metadata...", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FileInfoRow("File Name", data.fileName)
                    FileInfoRow("Location", data.locationPath)
                    FileInfoRow("Dimensions", data.resolutionLabel)
                    FileInfoRow("File Size", formatFileSize(data.sizeBytes).ifBlank { "Unknown" })
                    FileInfoRow(
                        "Duration",
                        if (data.durationMs > 0L) SubtitleSyncEngine.formatTimestamp(data.durationMs) else "Unknown"
                    )
                    FileInfoRow("Format / MIME", data.mimeType)
                    if (data.bitrateKbps > 0) {
                        FileInfoRow("Bitrate", "${data.bitrateKbps} kbps")
                    }
                    if (!data.frameRate.isNullOrBlank()) {
                        FileInfoRow("Frame Rate", data.frameRate)
                    }
                    if (data.dateAddedMs > 0L) {
                        FileInfoRow("Date Added", dateFormatter.format(Date(data.dateAddedMs)))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("file_info_close_btn")
            ) {
                Text("Close", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun FileInfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CyberCyan,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        HorizontalDivider(
            modifier = Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    }
}

/**
 * Save More Space (Real Media3 Video Compression) Preset Picker Dialog.
 */
@Composable
fun SaveMoreSpaceDialog(
    video: VideoRecordEntity,
    onDismiss: () -> Unit,
    onStartCompress: (SpaceSaverPreset) -> Unit
) {
    var selectedPreset by remember { mutableStateOf(SpaceSaverPreset.BALANCED_720P) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.CleaningServices, contentDescription = null, tint = CyberCyan)
                Text("Save More Space", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${video.title} (${formatFileSize(video.sizeBytes).ifBlank { "Video" }})",
                    style = MaterialTheme.typography.titleSmall,
                    color = CyberCyan,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Shrink this video cleanly into Movies/${VideoUtilityEngine.COMPRESSED_VIDEO_SUBFOLDER} to free up storage space.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SpaceSaverPreset.entries.forEach { preset ->
                    val isSelected = preset == selectedPreset
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) NeonViolet.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (isSelected) CyberCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                RoundedCornerShape(12.dp)
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedPreset = preset }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = isSelected, onClick = { selectedPreset = preset })
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(preset.estimatedSaving, style = MaterialTheme.typography.bodySmall, color = SyncEmerald)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onStartCompress(selectedPreset)
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("start_save_space_btn")
            ) {
                Text("Compress Now", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Add to Video Playlist Dialog (pick existing playlist or create new one).
 */
@Composable
fun AddToVideoPlaylistDialog(
    video: VideoRecordEntity,
    playlists: List<VideoPlaylist>,
    onDismiss: () -> Unit,
    onCreatePlaylist: (name: String, initialVideoUri: String) -> Unit,
    onAddToExisting: (playlistId: String, videoUri: String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to Playlist", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = CyberCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        placeholder = { Text("New playlist name") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_video_playlist_input")
                    )
                    Button(
                        onClick = {
                            if (newName.trim().isNotEmpty()) {
                                onCreatePlaylist(newName.trim(), video.uri)
                                onDismiss()
                            }
                        },
                        enabled = newName.trim().isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                        modifier = Modifier.testTag("create_video_playlist_btn")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Create", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                if (playlists.isEmpty()) {
                    Text(
                        text = "No video playlists yet. Create one above to add this video.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        playlists.forEach { pl ->
                            val alreadyIn = video.uri in pl.videoUris
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAddToExisting(pl.id, video.uri)
                                        onDismiss()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.PlaylistPlay, contentDescription = null, tint = CyberCyan)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${pl.videoUris.size} video(s)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (alreadyIn) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = "Added", tint = SyncEmerald, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Full-featured Trash File / Recycle Bin Dialog (30-day recovery, Restore, Permanent Delete, Empty Trash).
 */
@Composable
fun TrashBinDialog(
    trashedVideos: List<TrashedVideoItem>,
    onDismiss: () -> Unit,
    onRestore: (TrashedVideoItem) -> Unit,
    onDeletePermanently: (String) -> Unit,
    onEmptyTrash: () -> Unit
) {
    var confirmEmpty by remember { mutableStateOf(false) }
    val totalBytes = remember(trashedVideos) { trashedVideos.sumOf { it.sizeBytes } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 24.dp)
                .heightIn(max = 580.dp)
                .border(1.2.dp, CyberCyan.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .testTag("trash_bin_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AlertCrimson.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = AlertCrimson)
                        }
                        Column {
                            Text("Trash File", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (trashedVideos.isEmpty()) "Empty • Auto-clears after 30 days"
                                else "${trashedVideos.size} file(s) • ${formatFileSize(totalBytes)} • 30-day recovery",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("trash_bin_close_btn")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Trash")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (trashedVideos.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text("Trash File is Empty", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Deleted videos moved to Trash stay safe here for 30 days so you can restore them anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(trashedVideos, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = item.originalTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatFileSize(item.sizeBytes)} • ${item.daysRemaining()}d left",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyberCyan
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRestore(item) },
                                        modifier = Modifier.testTag("trash_restore_${item.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.RestoreFromTrash,
                                            contentDescription = "Restore video",
                                            tint = SyncEmerald
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeletePermanently(item.id) },
                                        modifier = Modifier.testTag("trash_delete_perm_${item.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteForever,
                                            contentDescription = "Delete permanently",
                                            tint = AlertCrimson
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { confirmEmpty = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                            modifier = Modifier.testTag("trash_empty_all_btn")
                        ) {
                            Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Empty Trash", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                        ) {
                            Text("Done", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            title = { Text("Empty Trash Permanently?", fontWeight = FontWeight.Bold) },
            text = { Text("Permanently remove all ${trashedVideos.size} video(s) from Trash File? This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmEmpty = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson)
                ) {
                    Text("Empty Trash", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Global Progress / Completion Dialog for Convert to MP3 and Save More Space tasks.
 */
@Composable
fun UtilityTaskProgressOverlay(
    state: UtilityTaskState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onMoveSourceToTrash: (VideoRecordEntity) -> Unit
) {
    if (state is UtilityTaskState.Idle) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF141326),
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .border(1.2.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                .testTag("utility_task_progress_dialog")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state) {
                    is UtilityTaskState.Running -> {
                        Icon(
                            imageVector = if (state.taskKind == VideoUtilityEngine.KIND_MP3) {
                                Icons.Filled.Headphones
                            } else {
                                Icons.Outlined.CleaningServices
                            },
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(state.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = state.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(CircleShape),
                            color = CyberCyan,
                            trackColor = Color.White.copy(alpha = 0.16f)
                        )
                        Text("${state.progressPercent}%", color = CyberCyan, fontWeight = FontWeight.Bold)
                        OutlinedButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson)
                        ) {
                            Text("Cancel")
                        }
                    }

                    is UtilityTaskState.Completed -> {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SyncEmerald, modifier = Modifier.size(38.dp))
                        Text(state.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        if (state.taskKind == VideoUtilityEngine.KIND_COMPRESS && state.sourceVideo != null && state.savedBytes > 0L) {
                            OutlinedButton(
                                onClick = {
                                    val src = state.sourceVideo
                                    onDismiss()
                                    onMoveSourceToTrash(src)
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyberCyan),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Move Original to Trash", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Done", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }

                    is UtilityTaskState.Error -> {
                        Text("Operation Failed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AlertCrimson)
                        Text(state.message, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                        ) {
                            Text("Close", color = Color.White)
                        }
                    }

                    UtilityTaskState.Idle -> Unit
                }
            }
        }
    }
}
