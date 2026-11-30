package com.example.ui.screens

import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Http
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DownloadedVideoEntity
import com.example.data.VideoRecordEntity
import com.example.data.VideoUrlNormalizer
import com.example.downloader.ActiveVideoDownload
import com.example.downloader.DownloadQualityOption
import com.example.downloader.DownloadQualityProbeResult
import com.example.downloader.DownloadStatus
import com.example.downloader.SocialVideoLinkResolver
import com.example.downloader.VideoDownloadManager
import com.example.downloader.VideoPlatform
import com.example.i18n.LocalAppStrings
import com.example.player.StreamingQualityCap
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.VideoListCard
import com.example.ui.components.VideoThumbnailBox
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald

/**
 * Unified Online Streaming & YouTube-Style Turbo 6x Downloads Screen:
 * - Paste any direct/stream URL to stream immediately or download via a YouTube-style confirmation sheet.
 * - Real device storage usage bar (StatFs free GB + total offline downloads size).
 * - YouTube-style 16:9 thumbnail download cards with live circular progress rings, turbo speed badges,
 *   real video thumbnails, downloaded checkmarks, and 3-dot overflow menus (Play, Move to Lock Folder, Delete).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlayerScreen(
    onlineHistory: List<VideoRecordEntity>,
    activeDownloads: List<ActiveVideoDownload> = emptyList(),
    downloadedVideos: List<DownloadedVideoEntity> = emptyList(),
    onBack: (() -> Unit)? = null,
    onPlayUrl: (url: String, title: String?, referer: String?) -> Unit,
    onDownloadUrl: ((url: String, title: String?, referer: String?, qualityLabel: String?, targetTranscodeHeight: Int?, isAudioOnly: Boolean) -> Unit)? = null,
    onProbeDownloadQualities: (suspend (url: String, referer: String?) -> DownloadQualityProbeResult)? = null,
    onPauseDownload: (String) -> Unit = {},
    onResumeDownload: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onDismissDownload: (String) -> Unit = {},
    onPlayDownloadedVideo: (DownloadedVideoEntity) -> Unit = {},
    onMoveDownloadedToVault: ((DownloadedVideoEntity) -> Unit)? = null,
    onDeleteDownloadedRecord: (DownloadedVideoEntity) -> Unit = {},
    onPlayRecord: (VideoRecordEntity) -> Unit,
    onToggleFavorite: (VideoRecordEntity) -> Unit,
    onDeleteRecord: (VideoRecordEntity) -> Unit,
    onDeleteMultipleRecords: (List<VideoRecordEntity>) -> Unit = { list -> list.forEach(onDeleteRecord) },
    streamingQualityCap: StreamingQualityCap = StreamingQualityCap.AUTO,
    onStreamingQualityCapChange: (StreamingQualityCap) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var urlText by remember { mutableStateOf("") }
    var titleText by remember { mutableStateOf("") }
    var refererText by remember { mutableStateOf("") }
    var showAdvancedHeaders by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showDownloadSheet by remember { mutableStateOf(false) }
    var sheetFileName by remember { mutableStateOf("") }
    var sheetTargetUrl by remember { mutableStateOf<String?>(null) }
    var sheetTargetReferer by remember { mutableStateOf<String?>(null) }
    var sheetTargetFormatHint by remember { mutableStateOf("MP4") }
    var sheetTargetTitleProvided by remember { mutableStateOf(false) }
    var isProbingQualities by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<DownloadQualityProbeResult?>(null) }
    var selectedQuality by remember { mutableStateOf<DownloadQualityOption?>(null) }
    var selectedOnlineUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isOnlineSelectionMode = selectedOnlineUris.isNotEmpty()

    BackHandler(enabled = isOnlineSelectionMode) {
        selectedOnlineUris = emptySet()
    }

    val normalizedPreview = remember(urlText) {
        VideoUrlNormalizer.extractAndNormalize(urlText)
    }
    val detectedPlatform = remember(urlText) {
        if (urlText.isBlank()) null else SocialVideoLinkResolver.detectPlatform(urlText)
    }

    LaunchedEffect(showDownloadSheet, sheetTargetUrl, sheetTargetReferer) {
        val targetUrl = sheetTargetUrl
        if (showDownloadSheet && targetUrl != null && onProbeDownloadQualities != null) {
            isProbingQualities = true
            probeResult = null
            selectedQuality = null
            val res = runCatching {
                onProbeDownloadQualities(targetUrl, sheetTargetReferer)
            }.getOrNull()
            probeResult = res
            selectedQuality = res?.options?.firstOrNull()
            if (!sheetTargetTitleProvided && !res?.title.isNullOrBlank()) {
                sheetFileName = res!!.title!!
            }
            isProbingQualities = false
        } else if (!showDownloadSheet) {
            isProbingQualities = false
            probeResult = null
            selectedQuality = null
        }
    }

    val storageStats = remember(downloadedVideos.size, activeDownloads.size) {
        readDeviceStorageStats()
    }
    val totalDownloadedBytes = remember(downloadedVideos) {
        downloadedVideos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("online_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.onlinePlayerTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Stream Online & Offline Downloads (6x Turbo)",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyberCyan
                    )
                }
            }
        }

        // Paste Link, Play & Download Card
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
                                colors = listOf(Color(0xFF151232), Color(0xFF0E1529), Color(0xFF0A0A14))
                            )
                        )
                        .padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Paste public video links from Facebook, TikTok, Instagram, X, Reddit, Vimeo, Drive or direct MP4/MKV/HLS",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyberCyan,
                            modifier = Modifier.weight(1f)
                        )
                        if (normalizedPreview != null && detectedPlatform != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(detectedPlatform.accentColorHex).copy(alpha = 0.88f)
                            ) {
                                val badgeLabel = if (detectedPlatform == VideoPlatform.DIRECT_VIDEO || detectedPlatform == VideoPlatform.WEB_LINK) {
                                    normalizedPreview.formatHint
                                } else {
                                    detectedPlatform.badge
                                }
                                Text(
                                    text = badgeLabel,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    // Popular Supported Platform Badges Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            VideoPlatform.FACEBOOK,
                            VideoPlatform.TIKTOK,
                            VideoPlatform.INSTAGRAM,
                            VideoPlatform.X_TWITTER,
                            VideoPlatform.REDDIT,
                            VideoPlatform.VIMEO,
                            VideoPlatform.YOUTUBE,
                            VideoPlatform.GOOGLE_DRIVE,
                            VideoPlatform.DIRECT_VIDEO
                        ).forEach { plat ->
                            val isActive = detectedPlatform == plat
                            val platColor = Color(plat.accentColorHex)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isActive) platColor.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.06f),
                                modifier = Modifier.border(
                                    width = if (isActive) 1.dp else 0.6.dp,
                                    color = if (isActive) platColor else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                            ) {
                                Text(
                                    text = plat.badge,
                                    color = if (isActive) Color.White else Color.White.copy(alpha = 0.78f),
                                    fontSize = 10.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = urlText,
                            onValueChange = {
                                urlText = it
                                validationError = null
                            },
                            label = { Text(strings.enterVideoUrl) },
                            leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                            trailingIcon = {
                                if (urlText.isNotEmpty()) {
                                    IconButton(onClick = { urlText = "" }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Clear URL")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyberCyan,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("online_url_input")
                        )

                        OutlinedButton(
                            onClick = {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotEmpty()) {
                                    val extracted = VideoUrlNormalizer.extractAndNormalize(pasted)
                                    urlText = extracted?.playableUrl ?: pasted
                                    validationError = null
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                            modifier = Modifier.testTag("online_paste_button")
                        ) {
                            Icon(
                                Icons.Outlined.ContentPaste,
                                contentDescription = strings.pasteLink,
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text(strings.optionalTitle) },
                        leadingIcon = { Icon(Icons.Outlined.Title, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonViolet,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("online_title_input")
                    )

                    // Optional Referer Header Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvancedHeaders = !showAdvancedHeaders }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.advancedHeaders,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (showAdvancedHeaders) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = CyberCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (showAdvancedHeaders) {
                        OutlinedTextField(
                            value = refererText,
                            onValueChange = { refererText = it },
                            label = { Text(strings.optionalReferer) },
                            leadingIcon = { Icon(Icons.Outlined.Http, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyberCyan,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("online_referer_input")
                        )
                    }

                    if (validationError != null) {
                        Text(
                            text = validationError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = AlertCrimson
                        )
                    }

                    val isYouTubeLink = detectedPlatform == VideoPlatform.YOUTUBE
                    val canDownloadPreview = remember(urlText, isYouTubeLink) {
                        !isYouTubeLink && VideoDownloadManager.checkDownloadEligibility(urlText).canDownload
                    }

                    if (isYouTubeLink && normalizedPreview != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFFF0000).copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.8.dp, Color(0xFFFF0000).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "YouTube restricts direct downloads under platform policy/DRM. Open directly in YouTube:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(normalizedPreview.playableUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF0000)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("Open YouTube", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Data-Saver Streaming Quality Selector (limits max stream resolution to save MB)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Stream Quality (Data Saver)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                text = streamingQualityCap.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = CyberCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StreamingQualityCap.entries.forEach { cap ->
                                val selected = streamingQualityCap == cap
                                FilterChip(
                                    selected = selected,
                                    onClick = { onStreamingQualityCapChange(cap) },
                                    label = {
                                        Text(
                                            text = cap.shortLabel,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonViolet.copy(alpha = 0.42f),
                                        selectedLabelColor = CyberCyan
                                    ),
                                    modifier = Modifier.testTag("online_quality_cap_${cap.name}")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val normalized = VideoUrlNormalizer.extractAndNormalize(urlText)
                                if (normalized == null) {
                                    validationError = strings.invalidUrlError
                                } else {
                                    onPlayUrl(
                                        normalized.playableUrl,
                                        titleText.trim().ifBlank { null },
                                        refererText.trim().ifBlank { null }
                                    )
                                }
                            },
                            shape = RoundedCornerShape(24.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NeonViolet,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("online_play_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.playStream, fontWeight = FontWeight.Bold)
                        }
                        if (onDownloadUrl != null && canDownloadPreview) {
                            Button(
                                onClick = {
                                    val normalized = VideoUrlNormalizer.extractAndNormalize(urlText)
                                    if (normalized != null) {
                                        sheetTargetUrl = normalized.playableUrl
                                        sheetTargetReferer = refererText.trim().ifBlank { null }
                                        sheetTargetFormatHint = normalized.formatHint
                                        sheetTargetTitleProvided = titleText.isNotBlank()
                                        sheetFileName = titleText.trim().ifBlank { normalized.suggestedTitle }
                                        showDownloadSheet = true
                                    }
                                },
                                shape = RoundedCornerShape(24.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color.Black
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("online_download_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = strings.downloadLabel)
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(strings.downloadLabel, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }
                        }
                    }
                }
            }
        }

        // YouTube-Style Downloads Section Header + Device Storage Bar
        if (activeDownloads.isNotEmpty() || downloadedVideos.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.DownloadDone, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Downloads",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "${downloadedVideos.size} saved",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Privacy reassurance note — downloads stay 100% on-device
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = SyncEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Private & on-device only — your downloads never leave your phone",
                            style = MaterialTheme.typography.labelSmall,
                            color = SyncEmerald.copy(alpha = 0.9f)
                        )
                    }

                    // YouTube-style storage usage strip
                    YouTubeStorageUsageBar(
                        downloadedBytes = totalDownloadedBytes,
                        freeBytes = storageStats.freeBytes,
                        totalBytes = storageStats.totalBytes
                    )
                }
            }
        }

        // Active YouTube-Style Download Cards (16:9 thumbnail + circular progress + live speed)
        if (activeDownloads.isNotEmpty()) {
            items(activeDownloads, key = { "dl_active_${it.id}" }) { dl ->
                YouTubeActiveDownloadRow(
                    download = dl,
                    onPause = { onPauseDownload(dl.id) },
                    onResume = { onResumeDownload(dl.id) },
                    onCancel = { onCancelDownload(dl.id) },
                    onDismiss = { onDismissDownload(dl.id) }
                )
            }
        }

        // Completed YouTube-Style Offline Video Cards (Real 16:9 thumbnail + checkmark + 3-dot menu)
        if (downloadedVideos.isNotEmpty()) {
            items(downloadedVideos, key = { "dl_done_${it.id}" }) { item ->
                YouTubeCompletedDownloadRow(
                    item = item,
                    onPlay = { onPlayDownloadedVideo(item) },
                    onMoveToVault = onMoveDownloadedToVault?.let { cb -> { cb(item) } },
                    onDelete = { onDeleteDownloadedRecord(item) }
                )
            }
        }

        // Recent Online Links
        item {
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(6.dp))
            if (isOnlineSelectionMode) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.2.dp, CyberCyan.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                        .testTag("online_multi_select_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { selectedOnlineUris = emptySet() },
                            modifier = Modifier.testTag("online_select_cancel_btn")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${selectedOnlineUris.size} selected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CyberCyan,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                val all = onlineHistory.map { it.uri }.toSet()
                                selectedOnlineUris = if (selectedOnlineUris.size == all.size) emptySet() else all
                            },
                            modifier = Modifier.testTag("online_select_all_btn")
                        ) {
                            Icon(Icons.Filled.SelectAll, contentDescription = "Select all", tint = CyberCyan)
                        }
                        Button(
                            onClick = {
                                val toRemove = onlineHistory.filter { it.uri in selectedOnlineUris }
                                selectedOnlineUris = emptySet()
                                if (toRemove.isNotEmpty()) onDeleteMultipleRecords(toRemove)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AlertCrimson, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("online_delete_selected_btn")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Remove", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.onlineHistory,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (onlineHistory.isNotEmpty()) {
                        Text(
                            text = "Hold item to multi-delete",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (onlineHistory.isEmpty()) {
            item {
                Text(
                    text = strings.noOnlineHistory,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(onlineHistory, key = { "online_${it.uri}" }) { item ->
                val canDownloadHistoryItem = remember(item.uri) {
                    SocialVideoLinkResolver.detectPlatform(item.uri) != VideoPlatform.YOUTUBE &&
                        VideoDownloadManager.checkDownloadEligibility(item.uri).canDownload
                }
                val toggleSelection = {
                    selectedOnlineUris = if (item.uri in selectedOnlineUris) {
                        selectedOnlineUris - item.uri
                    } else {
                        selectedOnlineUris + item.uri
                    }
                }
                VideoListCard(
                    video = item,
                    isSelectionMode = isOnlineSelectionMode,
                    isSelected = item.uri in selectedOnlineUris,
                    onLongClick = toggleSelection,
                    onPlay = {
                        if (isOnlineSelectionMode) toggleSelection() else onPlayRecord(item)
                    },
                    onToggleFavorite = { onToggleFavorite(item) },
                    onDownloadOnline = if (!isOnlineSelectionMode && onDownloadUrl != null && canDownloadHistoryItem) {
                        {
                            val norm = VideoUrlNormalizer.extractAndNormalize(item.uri)
                            sheetTargetUrl = norm?.playableUrl ?: item.uri
                            sheetTargetReferer = null
                            sheetTargetFormatHint = norm?.formatHint ?: "MP4"
                            sheetTargetTitleProvided = item.title.isNotBlank()
                            sheetFileName = item.title.ifBlank { norm?.suggestedTitle ?: "video" }
                            showDownloadSheet = true
                        }
                    } else null,
                    onDelete = { onDeleteRecord(item) }
                )
            }
        }
    }

    // YouTube-Style Download Confirmation & Quality Selection Bottom Sheet
    val activeSheetUrl = sheetTargetUrl
    if (showDownloadSheet && activeSheetUrl != null && onDownloadUrl != null) {
        ModalBottomSheet(
            onDismissRequest = { showDownloadSheet = false },
            containerColor = Color(0xFF141222),
            contentColor = Color.White
        ) {
            val qualityOptions = probeResult?.options.orEmpty()
            val probeError = probeResult?.errorReason
            val canStartDownload = !isProbingQualities && (probeError == null || qualityOptions.isNotEmpty())

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedQuality?.isAudioOnly == true) "Download Audio" else "Download Video",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CyberCyan.copy(alpha = 0.16f),
                        modifier = Modifier.border(0.8.dp, CyberCyan.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(14.dp))
                            val platformTag = probeResult?.platform?.badge
                                ?: SocialVideoLinkResolver.detectPlatform(activeSheetUrl).badge.ifBlank { sheetTargetFormatHint }
                            Text("6x Turbo • $platformTag", fontSize = 11.sp, color = CyberCyan, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                OutlinedTextField(
                    value = sheetFileName,
                    onValueChange = { sheetFileName = it },
                    label = { Text(if (selectedQuality?.isAudioOnly == true) "Audio file name" else "Video file name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Video Quality & Audio Selector Section
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HighQuality,
                                contentDescription = null,
                                tint = CyberCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Select Quality or Audio",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        if (!isProbingQualities && qualityOptions.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = NeonViolet.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "${qualityOptions.size} options",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    when {
                        isProbingQualities -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.05f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.8.dp, CyberCyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = CyberCyan,
                                        strokeWidth = 2.4.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "Detecting available qualities & file sizes...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "Checking HD, SD and original video streams",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                }
                            }
                        }

                        probeError != null && qualityOptions.isEmpty() -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AlertCrimson.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.9.dp, AlertCrimson.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = probeError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.92f)
                                    )
                                    val browserUrl = probeResult?.openInBrowserUrl
                                    if (!browserUrl.isNullOrBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl)).apply {
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                    )
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(strings.openInBrowserLabel, color = CyberCyan, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        qualityOptions.isNotEmpty() -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                qualityOptions.forEach { option ->
                                    val isSelected = selectedQuality?.id == option.id
                                    val borderColor = if (isSelected) CyberCyan else Color.White.copy(alpha = 0.14f)
                                    val containerColor = if (isSelected) {
                                        CyberCyan.copy(alpha = 0.14f)
                                    } else {
                                        Color.White.copy(alpha = 0.04f)
                                    }
                                    val badgeColor = when {
                                        option.isAudioOnly -> SyncEmerald
                                        option.resolutionHeight >= 1080 -> SyncEmerald
                                        option.resolutionHeight >= 720 -> CyberCyan
                                        option.isDirectServerVariant -> NeonViolet
                                        else -> ElectricBlue
                                    }
                                    val sizeLabel = if (option.fileSizeBytes > 0L) {
                                        formatFileSize(option.fileSizeBytes)
                                    } else if (option.bitrateKbps > 0) {
                                        "${option.bitrateKbps} kbps"
                                    } else {
                                        null
                                    }
                                    val modeDetail = when {
                                        option.isAudioOnly && option.isDirectServerVariant ->
                                            "Direct Audio • Saves to Music"
                                        option.isAudioOnly ->
                                            "Extract M4A Audio • Saves to Music"
                                        option.isDirectServerVariant ->
                                            "Direct 6x Turbo"
                                        else ->
                                            "Auto-resize to ${option.targetTranscodeHeight ?: option.resolutionHeight}p MP4"
                                    }
                                    val subtitleText = if (sizeLabel != null) {
                                        "$sizeLabel • $modeDetail"
                                    } else {
                                        modeDetail
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = containerColor,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .border(
                                                width = if (isSelected) 1.4.dp else 0.8.dp,
                                                color = borderColor,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .clickable { selectedQuality = option }
                                            .testTag("download_quality_option_${option.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isSelected) {
                                                    Icons.Filled.CheckCircle
                                                } else if (option.isAudioOnly) {
                                                    Icons.Filled.MusicNote
                                                } else {
                                                    Icons.Outlined.RadioButtonUnchecked
                                                },
                                                contentDescription = if (isSelected) "Selected" else "Not selected",
                                                tint = when {
                                                    isSelected -> CyberCyan
                                                    option.isAudioOnly -> SyncEmerald
                                                    else -> Color.White.copy(alpha = 0.45f)
                                                },
                                                modifier = Modifier.size(21.dp)
                                            )

                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = option.label,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    val badgeText = option.badge
                                                    if (!badgeText.isNullOrBlank()) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = badgeColor.copy(alpha = 0.24f)
                                                        ) {
                                                            Text(
                                                                text = badgeText,
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color.White,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = subtitleText,
                                                    fontSize = 11.5.sp,
                                                    color = if (isSelected) CyberCyan.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.66f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            if (option.fileSizeBytes > 0L) {
                                                Text(
                                                    text = formatFileSize(option.fileSizeBytes),
                                                    fontFamily = MonoFontFamily,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) CyberCyan else Color.White.copy(alpha = 0.78f)
                                                )
                                            } else if (option.isAudioOnly) {
                                                Text(
                                                    text = "M4A",
                                                    fontFamily = MonoFontFamily,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) CyberCyan else SyncEmerald
                                                )
                                            } else if (option.resolutionHeight > 0) {
                                                Text(
                                                    text = "${option.resolutionHeight}p",
                                                    fontFamily = MonoFontFamily,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (isSelected) CyberCyan else Color.White.copy(alpha = 0.72f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val activeSelection = selectedQuality
                val destinationText = if (activeSelection?.isAudioOnly == true) {
                    "Saves to Music/${VideoDownloadManager.AUDIO_DOWNLOADS_SUBFOLDER} • ${formatFileSize(storageStats.freeBytes)} free"
                } else {
                    "Saves to Movies/${VideoDownloadManager.DOWNLOADS_SUBFOLDER} • ${formatFileSize(storageStats.freeBytes)} free"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.SdStorage, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                    Text(
                        text = destinationText,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }

                val downloadButtonLabel = when {
                    isProbingQualities -> "Checking Qualities..."
                    activeSelection != null && activeSelection.fileSizeBytes > 0L ->
                        "Download ${activeSelection.label} (${formatFileSize(activeSelection.fileSizeBytes)})"
                    activeSelection != null -> "Download ${activeSelection.label}"
                    else -> "Download Now"
                }

                Button(
                    onClick = {
                        val chosen = selectedQuality
                        val resolvedUrl = chosen?.mediaUrl ?: activeSheetUrl
                        val resolvedReferer = chosen?.referer
                            ?: probeResult?.referer
                            ?: sheetTargetReferer
                        showDownloadSheet = false
                        onDownloadUrl(
                            resolvedUrl,
                            sheetFileName.trim().ifBlank { null },
                            resolvedReferer,
                            chosen?.label,
                            chosen?.targetTranscodeHeight,
                            chosen?.isAudioOnly == true
                        )
                    },
                    enabled = canStartDownload,
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        disabledContainerColor = Color.White.copy(alpha = 0.25f),
                        disabledContentColor = Color.White.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("confirm_youtube_download_btn")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = downloadButtonLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class DeviceStorageStats(
    val freeBytes: Long,
    val totalBytes: Long
)

private fun readDeviceStorageStats(): DeviceStorageStats {
    return runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        DeviceStorageStats(
            freeBytes = stat.availableBytes,
            totalBytes = stat.totalBytes.coerceAtLeast(1L)
        )
    }.getOrDefault(DeviceStorageStats(freeBytes = 0L, totalBytes = 1L))
}

@Composable
private fun YouTubeStorageUsageBar(
    downloadedBytes: Long,
    freeBytes: Long,
    totalBytes: Long
) {
    val usedFraction = ((totalBytes - freeBytes).coerceAtLeast(0L).toFloat() / totalBytes.coerceAtLeast(1L).toFloat())
        .coerceIn(0.02f, 1f)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF141322),
        modifier = Modifier
            .fillMaxWidth()
            .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Used by Downloads: ${formatFileSize(downloadedBytes)}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.86f)
                )
                Text(
                    text = "${formatFileSize(freeBytes)} free",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.5.sp,
                    color = CyberCyan,
                    fontWeight = FontWeight.SemiBold
                )
            }
            LinearProgressIndicator(
                progress = { usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape),
                color = CyberCyan,
                trackColor = Color.White.copy(alpha = 0.14f)
            )
        }
    }
}

@Composable
private fun YouTubeActiveDownloadRow(
    download: ActiveVideoDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = when (download.status) {
        DownloadStatus.COMPLETED -> SyncEmerald
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> AlertCrimson
        DownloadStatus.PAUSED -> Color(0xFFF59E0B)
        else -> CyberCyan
    }
    val pct = (download.progressFraction * 100f).toInt().coerceIn(0, 100)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF131222))
            .border(0.8.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 16:9 YouTube-style thumbnail placeholder with centered circular progress + speed pill
        Box(
            modifier = Modifier
                .width(136.dp)
                .height(76.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(listOf(Color(0xFF1A1635), Color(0xFF0E162B)))
                ),
            contentAlignment = Alignment.Center
        ) {
            if (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.QUEUED) {
                if (download.totalBytes > 0L) {
                    CircularProgressIndicator(
                        progress = { download.progressFraction },
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.18f),
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(38.dp)
                    )
                    Text(
                        text = "$pct%",
                        fontFamily = MonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                } else {
                    CircularProgressIndicator(
                        color = accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(32.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = when (download.status) {
                        DownloadStatus.COMPLETED -> Icons.Filled.CheckCircle
                        DownloadStatus.PAUSED -> Icons.Filled.Pause
                        else -> Icons.Filled.Download
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(30.dp)
                )
            }

            // Bottom-right live speed badge inside thumbnail
            if (download.status == DownloadStatus.DOWNLOADING) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                ) {
                    Text(
                        text = VideoDownloadManager.formatSpeed(download.speedBytesPerSec),
                        fontFamily = MonoFontFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberCyan,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }

        // Right metadata & inline controls
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = download.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            val downloadedLabel = formatFileSize(download.downloadedBytes)
            val totalLabel = if (download.totalBytes > 0L) formatFileSize(download.totalBytes) else "Unknown"
            val qualityPrefix = download.qualityLabel?.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
            val statusLine = when {
                !download.statusDetail.isNullOrBlank() && download.status == DownloadStatus.DOWNLOADING ->
                    download.statusDetail
                download.status == DownloadStatus.DOWNLOADING -> {
                    val turbo = if (download.activeThreads > 1) "${download.activeThreads}x Turbo • " else ""
                    "$qualityPrefix$turbo$downloadedLabel / $totalLabel"
                }
                download.status == DownloadStatus.PAUSED -> "${qualityPrefix}Paused • $downloadedLabel / $totalLabel"
                download.status == DownloadStatus.COMPLETED -> "${qualityPrefix}Downloaded • $downloadedLabel"
                download.status == DownloadStatus.FAILED -> download.errorMessage ?: "Download failed"
                download.status == DownloadStatus.CANCELLED -> "Cancelled"
                else -> "${qualityPrefix}Connecting..."
            }
            Text(
                text = statusLine,
                fontSize = 11.sp,
                fontFamily = MonoFontFamily,
                color = accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when (download.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        IconButton(onClick = onPause, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Pause, contentDescription = "Pause", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = AlertCrimson, modifier = Modifier.size(18.dp))
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        IconButton(onClick = onResume, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Resume", tint = CyberCyan, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                        }
                    }
                    else -> {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeCompletedDownloadRow(
    item: DownloadedVideoEntity,
    onPlay: () -> Unit,
    onMoveToVault: (() -> Unit)?,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF121120))
            .clickable(onClick = onPlay)
            .padding(8.dp)
            .testTag("yt_downloaded_row_${item.id}"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val isAudioItem = item.mimeType.startsWith("audio/") ||
            item.title.endsWith(".m4a", ignoreCase = true) ||
            item.title.endsWith(".mp3", ignoreCase = true)

        // Real 16:9 YouTube-style Video Thumbnail with bottom-right downloaded checkmark
        Box(
            modifier = Modifier
                .width(136.dp)
                .height(76.dp)
                .clip(RoundedCornerShape(10.dp))
        ) {
            if (isAudioItem) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(listOf(Color(0xFF14352A), Color(0xFF1A1635)))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = "Audio file",
                        tint = SyncEmerald,
                        modifier = Modifier.size(30.dp)
                    )
                }
            } else {
                VideoThumbnailBox(
                    video = VideoRecordEntity(
                        uri = item.localUri,
                        title = item.title,
                        folderName = "MS Player Downloads",
                        sizeBytes = item.sizeBytes,
                        mimeType = item.mimeType,
                        isOnline = false
                    ),
                    modifier = Modifier.fillMaxSize()
                )
            }
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.DownloadDone,
                    contentDescription = "Downloaded",
                    tint = if (isAudioItem) SyncEmerald else CyberCyan,
                    modifier = Modifier
                        .padding(3.dp)
                        .size(14.dp)
                )
            }
        }

        // Right: YouTube-style 2-line title + Offline ready & size subtitle
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )
            Text(
                text = if (isAudioItem) {
                    "Audio M4A ready • ${formatFileSize(item.sizeBytes)}"
                } else {
                    "Offline ready • ${formatFileSize(item.sizeBytes)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isAudioItem) SyncEmerald.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.66f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // YouTube-style 3-dot overflow menu
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier
                    .size(34.dp)
                    .testTag("yt_download_menu_${item.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options",
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(20.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                val cardStrings = LocalAppStrings.current
                DropdownMenuItem(
                    text = { Text(cardStrings.playVideoLabel) },
                    leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onPlay()
                    }
                )
                if (onMoveToVault != null) {
                    DropdownMenuItem(
                        text = { Text(cardStrings.vaultMoveToLockFolder) },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = CyberCyan) },
                        onClick = {
                            menuExpanded = false
                            onMoveToVault()
                        }
                    )
                }
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(cardStrings.removeFromListLabel, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                text = "Keeps video safely on your phone",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    leadingIcon = { Icon(Icons.Outlined.LinkOff, contentDescription = null, tint = CyberCyan) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}
