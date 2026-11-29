package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DownloadedVideoEntity
import com.example.downloader.ActiveVideoDownload
import com.example.downloader.DownloadStatus
import com.example.downloader.VideoDownloadManager
import com.example.i18n.LocalAppStrings
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald

@Composable
fun VideoDownloaderScreen(
    activeDownloads: List<ActiveVideoDownload>,
    downloadedVideos: List<DownloadedVideoEntity>,
    onBack: () -> Unit,
    onStartDownload: (url: String, title: String?) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDismissDownload: (String) -> Unit,
    onPlayDownloadedVideo: (DownloadedVideoEntity) -> Unit,
    onDeleteDownloadedVideo: (DownloadedVideoEntity) -> Unit
) {
    val strings = LocalAppStrings.current
    val clipboard = LocalClipboardManager.current
    var urlInput by remember { mutableStateOf("") }
    var titleInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var pendingDeleteDownload by remember { mutableStateOf<DownloadedVideoEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("downloader_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text(strings.moreDownloaderTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Saves directly to Movies/${VideoDownloadManager.DOWNLOADS_SUBFOLDER}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // URL Input Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, MsPrimaryGradient, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF151232), Color(0xFF0E1833), Color(0xFF0A0A14))
                            )
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Supports public Facebook, TikTok, Instagram, X, Reddit, Vimeo, Google Drive, Dropbox & direct MP4/MKV/WebM/MOV links. Does not bypass DRM or platform restrictions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyberCyan
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                errorMsg = null
                            },
                            label = { Text("Paste Social or Direct Video URL") },
                            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyberCyan,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("downloader_url_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotEmpty()) {
                                    urlInput = pasted
                                    errorMsg = null
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)
                        ) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = "Paste", tint = CyberCyan, modifier = Modifier.size(18.dp))
                        }
                    }

                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text(strings.optionalTitle) },
                        leadingIcon = { Icon(Icons.Outlined.Title, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorMsg != null) {
                        Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = AlertCrimson)
                    }

                    Button(
                        onClick = {
                            val check = VideoDownloadManager.checkDownloadEligibility(urlInput)
                            if (!check.canDownload) {
                                errorMsg = check.reason ?: "Unsupported URL"
                            } else {
                                onStartDownload(urlInput, titleInput.trim().ifBlank { null })
                                urlInput = ""
                                titleInput = ""
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonViolet, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("downloader_start_btn")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Download", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Active Downloads Queue
        if (activeDownloads.isNotEmpty()) {
            item {
                Text(
                    text = "Active & Recent Tasks (${activeDownloads.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = CyberCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            items(activeDownloads, key = { it.id }) { dl ->
                ActiveDownloadCard(
                    download = dl,
                    onPause = { onPauseDownload(dl.id) },
                    onResume = { onResumeDownload(dl.id) },
                    onCancel = { onCancelDownload(dl.id) },
                    onDismiss = { onDismissDownload(dl.id) }
                )
            }
        }

        // Completed Downloaded Files Manager
        item {
            Text(
                text = "Downloaded Videos (${downloadedVideos.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (downloadedVideos.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.DownloadDone,
                    title = "No Downloaded Videos Yet",
                    body = "Completed downloads are saved to Movies/${VideoDownloadManager.DOWNLOADS_SUBFOLDER} and appear here for instant offline playback."
                )
            }
        } else {
            items(downloadedVideos, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPlayDownloadedVideo(item) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SyncEmerald.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.DownloadDone, contentDescription = null, tint = SyncEmerald)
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
                        IconButton(onClick = { onPlayDownloadedVideo(item) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = CyberCyan)
                        }
                        IconButton(onClick = { pendingDeleteDownload = item }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete file", tint = AlertCrimson)
                        }
                    }
                }
            }
        }
    }

    val toDelete = pendingDeleteDownload
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteDownload = null },
            title = { Text(strings.deleteOriginalTitle, fontWeight = FontWeight.Bold) },
            text = { Text("Permanently delete \"${toDelete.title}\" from device storage?") },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteDownload = null
                        onDeleteDownloadedVideo(toDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White)
                ) {
                    Text(strings.deletePermanentlyButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteDownload = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun ActiveDownloadCard(
    download: ActiveVideoDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(download.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = buildString {
                        append(download.status.name)
                        if (download.status == DownloadStatus.DOWNLOADING && download.speedBytesPerSec > 0L) {
                            append(" • ${VideoDownloadManager.formatSpeed(download.speedBytesPerSec)}")
                        }
                        if (download.totalBytes > 0L) {
                            append(" • ${formatFileSize(download.downloadedBytes)} / ${formatFileSize(download.totalBytes)}")
                        } else if (download.downloadedBytes > 0L) {
                            append(" • ${formatFileSize(download.downloadedBytes)}")
                        }
                    }
                    Text(
                        text = meta,
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = when (download.status) {
                            DownloadStatus.COMPLETED -> SyncEmerald
                            DownloadStatus.FAILED -> AlertCrimson
                            else -> CyberCyan
                        }
                    )
                }

                when (download.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = CyberCyan)
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = AlertCrimson)
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Resume", tint = SyncEmerald)
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = AlertCrimson)
                        }
                    }
                    DownloadStatus.COMPLETED, DownloadStatus.CANCELLED -> {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }

            if (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.PAUSED) {
                LinearProgressIndicator(
                    progress = { download.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (download.status == DownloadStatus.PAUSED) Color(0xFFF59E0B) else CyberCyan
                )
            }

            if (download.errorMessage != null) {
                Text(download.errorMessage, style = MaterialTheme.typography.bodySmall, color = AlertCrimson)
            }
        }
    }
}
