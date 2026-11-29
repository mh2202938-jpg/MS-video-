package com.example.ui.screens

import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.VideoRecordEntity
import com.example.editor.CropRectNormalized
import com.example.editor.EditorAspectRatio
import com.example.editor.VideoEditSpec
import com.example.editor.VideoEditorValidator
import com.example.editor.VideoExportState
import com.example.i18n.LocalAppStrings
import com.example.subtitle.SubtitleSyncEngine
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MsPrimaryGradient
import com.example.ui.components.VideoThumbnailImage
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFileSize
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import kotlinx.coroutines.delay
import java.util.Locale

private enum class EditorToolTab(val label: String) {
    TRIM("Trim"),
    CROP("Crop"),
    ROTATE("Rotate & Ratio"),
    COLOR("Color & Audio")
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun VideoEditorScreen(
    localVideos: List<VideoRecordEntity>,
    initialVideo: VideoRecordEntity?,
    exportState: VideoExportState,
    onBack: () -> Unit,
    onStartExport: (VideoEditSpec) -> Unit,
    onCancelExport: () -> Unit,
    onResetExportState: () -> Unit,
    onPlayExportedVideo: (uri: String, title: String) -> Unit
) {
    val context = LocalContext.current
    var selectedVideo by remember(initialVideo?.uri) { mutableStateOf(initialVideo) }

    BackHandler {
        if (exportState is VideoExportState.Exporting) {
            onCancelExport()
        } else if (selectedVideo != null && initialVideo == null) {
            onResetExportState()
            selectedVideo = null
        } else {
            onResetExportState()
            onBack()
        }
    }

    val activeVideo = selectedVideo
    if (activeVideo == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("editor_picker_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    val strings = LocalAppStrings.current
                    Text(strings.videoEditorTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = strings.videoEditorSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (localVideos.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.ContentCut,
                    title = "No Local Videos Found",
                    body = "Videos stored on your device will appear here so you can trim, crop, rotate, adjust brightness/contrast, and export safely."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(localVideos, key = { it.uri }) { video ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    onResetExportState()
                                    selectedVideo = video
                                }
                                .testTag("editor_pick_${video.title.hashCode()}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoThumbnailImage(
                                    uri = video.uri,
                                    isOnline = false,
                                    modifier = Modifier
                                        .width(96.dp)
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = video.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatDuration(video.durationMs)} • ${formatFileSize(video.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Filled.ContentCut, contentDescription = null, tint = CyberCyan)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // Active Editor State for selected video
    var actualDurationMs by remember(activeVideo.uri) { mutableLongStateOf(activeVideo.durationMs.coerceAtLeast(1000L)) }
    var trimStartMs by remember(activeVideo.uri) { mutableLongStateOf(0L) }
    var trimEndMs by remember(activeVideo.uri) { mutableLongStateOf(activeVideo.durationMs.coerceAtLeast(1000L)) }
    var rotationDegrees by remember(activeVideo.uri) { mutableIntStateOf(0) }
    var aspectRatio by remember(activeVideo.uri) { mutableStateOf(EditorAspectRatio.ORIGINAL) }
    var cropLeft by remember(activeVideo.uri) { mutableFloatStateOf(0f) }
    var cropRight by remember(activeVideo.uri) { mutableFloatStateOf(1f) }
    var cropTop by remember(activeVideo.uri) { mutableFloatStateOf(0f) }
    var cropBottom by remember(activeVideo.uri) { mutableFloatStateOf(1f) }
    var brightness by remember(activeVideo.uri) { mutableFloatStateOf(0f) } // -0.6..0.6
    var contrast by remember(activeVideo.uri) { mutableFloatStateOf(0f) }   // -0.6..0.6
    var muteAudio by remember(activeVideo.uri) { mutableStateOf(false) }
    var outputFileName by remember(activeVideo.uri) {
        mutableStateOf(
            activeVideo.title.substringBeforeLast('.') + "_edited"
        )
    }
    var activeToolTab by remember { mutableStateOf(EditorToolTab.TRIM) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewPosMs by remember { mutableLongStateOf(0L) }

    // Dedicated Preview ExoPlayer for live editing
    val previewPlayer = remember(activeVideo.uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(activeVideo.uri)))
            prepare()
            playWhenReady = false
        }
    }

    DisposableEffect(previewPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPreviewPlaying = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = previewPlayer.duration
                    if (dur != C.TIME_UNSET && dur > 0L) {
                        val wasDefault = trimEndMs == actualDurationMs || trimEndMs > dur
                        actualDurationMs = dur
                        if (wasDefault) {
                            trimEndMs = dur
                        }
                    }
                }
            }
        }
        previewPlayer.addListener(listener)
        onDispose {
            previewPlayer.removeListener(listener)
            previewPlayer.release()
        }
    }

    LaunchedEffect(muteAudio) {
        previewPlayer.volume = if (muteAudio) 0f else 1f
    }

    // Loop preview within [trimStartMs, trimEndMs]
    LaunchedEffect(previewPlayer, trimStartMs, trimEndMs) {
        while (true) {
            val pos = previewPlayer.currentPosition.coerceAtLeast(0L)
            previewPosMs = pos
            if (previewPlayer.isPlaying && trimEndMs > trimStartMs + 200L && pos >= trimEndMs) {
                previewPlayer.seekTo(trimStartMs)
            }
            delay(120L)
        }
    }

    val isExporting = exportState is VideoExportState.Exporting

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (isExporting) {
                        onCancelExport()
                    } else if (initialVideo == null) {
                        onResetExportState()
                        selectedVideo = null
                    } else {
                        onResetExportState()
                        onBack()
                    }
                },
                modifier = Modifier.testTag("editor_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Video Editor", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = activeVideo.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = {
                    previewPlayer.pause()
                    onStartExport(
                        VideoEditSpec(
                            sourceUri = activeVideo.uri,
                            sourceTitle = activeVideo.title,
                            sourceDurationMs = actualDurationMs,
                            sourceSizeBytes = activeVideo.sizeBytes,
                            trimStartMs = trimStartMs,
                            trimEndMs = trimEndMs,
                            rotationDegrees = rotationDegrees,
                            aspectRatio = aspectRatio,
                            crop = CropRectNormalized(cropLeft, cropRight, cropTop, cropBottom),
                            brightness = brightness,
                            contrast = contrast,
                            muteAudio = muteAudio,
                            outputFileName = outputFileName
                        )
                    )
                },
                enabled = !isExporting,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                modifier = Modifier.testTag("editor_export_button")
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Live Video Preview Box (shows rotation, aspect ratio, crop frame, brightness tint)
        val previewRatio = aspectRatio.ratio ?: (16f / 9f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(previewRatio.coerceIn(0.65f, 1.9f))
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .border(1.dp, NeonViolet.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = previewPlayer
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player != previewPlayer) view.player = previewPlayer
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = rotationDegrees.toFloat()
                    }
            )

            // Real-time visual approximation overlay for brightness preview
            if (brightness > 0.02f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = (brightness * 0.45f).coerceIn(0f, 0.45f)))
                )
            } else if (brightness < -0.02f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = (-brightness * 0.65f).coerceIn(0f, 0.65f)))
                )
            }

            // Live Crop Guide Frame Overlay
            val hasCrop = cropLeft > 0.01f || cropRight < 0.99f || cropTop > 0.01f || cropBottom < 0.99f
            if (hasCrop || activeToolTab == EditorToolTab.CROP) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val l = size.width * cropLeft
                    val r = size.width * cropRight
                    val t = size.height * cropTop
                    val b = size.height * cropBottom
                    val dim = Color.Black.copy(alpha = 0.52f)
                    drawRect(dim, topLeft = Offset.Zero, size = Size(size.width, t))
                    drawRect(dim, topLeft = Offset(0f, b), size = Size(size.width, size.height - b))
                    drawRect(dim, topLeft = Offset(0f, t), size = Size(l, b - t))
                    drawRect(dim, topLeft = Offset(r, t), size = Size(size.width - r, b - t))
                    drawRect(
                        color = CyberCyan,
                        topLeft = Offset(l, t),
                        size = Size((r - l).coerceAtLeast(2f), (b - t).coerceAtLeast(2f)),
                        style = Stroke(width = 3f)
                    )
                }
            }

            // Play / Pause Preview Floating Button
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(1.5.dp, CyberCyan.copy(alpha = 0.8f), CircleShape)
                    .clickable {
                        if (previewPlayer.isPlaying) {
                            previewPlayer.pause()
                        } else {
                            if (previewPlayer.currentPosition < trimStartMs || previewPlayer.currentPosition >= trimEndMs) {
                                previewPlayer.seekTo(trimStartMs)
                            }
                            previewPlayer.play()
                        }
                    }
                    .testTag("editor_preview_play_pause"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPreviewPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Preview play or pause",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }

            // Live Time Badge
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
            ) {
                Text(
                    text = "${SubtitleSyncEngine.formatTimestamp(previewPosMs)} / ${SubtitleSyncEngine.formatTimestamp(actualDurationMs)}",
                    fontFamily = MonoFontFamily,
                    fontSize = 11.sp,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Export Progress / Completion / Error Status Card
        when (exportState) {
            is VideoExportState.Exporting -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MsPrimaryGradient, RoundedCornerShape(16.dp))
                        .testTag("editor_exporting_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(exportState.stage, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("${exportState.progressPercent}%", fontFamily = MonoFontFamily, color = CyberCyan, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { exportState.progressPercent / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = CyberCyan,
                            trackColor = Color.White.copy(alpha = 0.16f)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            OutlinedButton(
                                onClick = onCancelExport,
                                modifier = Modifier.testTag("editor_cancel_export_btn")
                            ) {
                                Text("Cancel Export", color = AlertCrimson)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            is VideoExportState.Completed -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SyncEmerald.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SyncEmerald.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .testTag("editor_completed_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SyncEmerald)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Video Exported Safely", fontWeight = FontWeight.Bold, color = Color.White)
                                Text(
                                    text = "Saved to Movies/${VideoEditorValidator.EDITED_VIDEOS_SUBFOLDER}/${exportState.outputDisplayName} (${formatFileSize(exportState.sizeBytes)}). Original video untouched.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onPlayExportedVideo(exportState.outputUri, exportState.outputDisplayName)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play Edited Video")
                            }
                            OutlinedButton(onClick = onResetExportState) {
                                Text("Keep Editing")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            is VideoExportState.Error -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AlertCrimson.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AlertCrimson.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = AlertCrimson)
                        Text(exportState.message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            is VideoExportState.Cancelled -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Export cancelled. Original video was not modified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            VideoExportState.Idle -> Unit
        }

        // Tool Tabs
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            EditorToolTab.entries.forEach { tab ->
                val icon = when (tab) {
                    EditorToolTab.TRIM -> Icons.Filled.ContentCut
                    EditorToolTab.CROP -> Icons.Filled.Crop
                    EditorToolTab.ROTATE -> Icons.Filled.RotateRight
                    EditorToolTab.COLOR -> Icons.Filled.Tune
                }
                FilterChip(
                    selected = activeToolTab == tab,
                    onClick = { activeToolTab = tab },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(tab.label, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NeonViolet.copy(alpha = 0.3f),
                        selectedLabelColor = CyberCyan,
                        selectedLeadingIconColor = CyberCyan
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Active Tool Controls Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeToolTab) {
                    EditorToolTab.TRIM -> {
                        val clipDurationMs = (trimEndMs - trimStartMs).coerceAtLeast(0L)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Trim Range", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Clip: ${SubtitleSyncEngine.formatTimestamp(clipDurationMs)}",
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                color = CyberCyan
                            )
                        }
                        val safeMax = actualDurationMs.coerceAtLeast(1000L).toFloat()
                        RangeSlider(
                            value = trimStartMs.toFloat().coerceIn(0f, safeMax)..trimEndMs.toFloat().coerceIn(0f, safeMax),
                            onValueChange = { range ->
                                val s = range.start.toLong().coerceAtLeast(0L)
                                val e = range.endInclusive.toLong().coerceAtLeast(s + VideoEditorValidator.MIN_TRIM_DURATION_MS)
                                    .coerceAtMost(actualDurationMs)
                                trimStartMs = s.coerceAtMost((e - VideoEditorValidator.MIN_TRIM_DURATION_MS).coerceAtLeast(0L))
                                trimEndMs = e
                                previewPlayer.seekTo(trimStartMs)
                            },
                            valueRange = 0f..safeMax,
                            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Start: ${SubtitleSyncEngine.formatTimestamp(trimStartMs)}", fontFamily = MonoFontFamily, fontSize = 11.5.sp)
                            Text("End: ${SubtitleSyncEngine.formatTimestamp(trimEndMs)}", fontFamily = MonoFontFamily, fontSize = 11.5.sp)
                        }
                    }

                    EditorToolTab.CROP -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Crop Frame", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedButton(
                                onClick = {
                                    cropLeft = 0f; cropRight = 1f; cropTop = 0f; cropBottom = 1f
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Reset Crop", fontSize = 11.sp)
                            }
                        }
                        Text("Horizontal (${(cropLeft * 100).toInt()}% – ${(cropRight * 100).toInt()}%)", fontSize = 12.sp)
                        RangeSlider(
                            value = cropLeft..cropRight,
                            onValueChange = { r ->
                                cropLeft = r.start.coerceIn(0f, 0.45f)
                                cropRight = r.endInclusive.coerceIn(0.55f, 1f)
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                        )
                        Text("Vertical (${(cropTop * 100).toInt()}% – ${(cropBottom * 100).toInt()}%)", fontSize = 12.sp)
                        RangeSlider(
                            value = cropTop..cropBottom,
                            onValueChange = { r ->
                                cropTop = r.start.coerceIn(0f, 0.45f)
                                cropBottom = r.endInclusive.coerceIn(0.55f, 1f)
                            },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                        )
                    }

                    EditorToolTab.ROTATE -> {
                        Text("Rotation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0, 90, 180, 270).forEach { deg ->
                                FilterChip(
                                    selected = rotationDegrees == deg,
                                    onClick = { rotationDegrees = deg },
                                    label = { Text("${deg}°") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonViolet.copy(alpha = 0.3f),
                                        selectedLabelColor = CyberCyan
                                    )
                                )
                            }
                        }

                        Text("Aspect Ratio", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EditorAspectRatio.entries.forEach { ratio ->
                                FilterChip(
                                    selected = aspectRatio == ratio,
                                    onClick = { aspectRatio = ratio },
                                    leadingIcon = { Icon(Icons.Filled.AspectRatio, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text(ratio.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NeonViolet.copy(alpha = 0.3f),
                                        selectedLabelColor = CyberCyan,
                                        selectedLeadingIconColor = CyberCyan
                                    )
                                )
                            }
                        }
                    }

                    EditorToolTab.COLOR -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Brightness (${String.format(Locale.US, "%+.0f%%", brightness * 100f)})", fontSize = 13.sp)
                            if (brightness != 0f || contrast != 0f) {
                                OutlinedButton(
                                    onClick = { brightness = 0f; contrast = 0f },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text("Reset", fontSize = 11.sp)
                                }
                            }
                        }
                        Slider(
                            value = brightness,
                            onValueChange = { brightness = it },
                            valueRange = -0.6f..0.6f,
                            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                        )

                        Text("Contrast (${String.format(Locale.US, "%+.0f%%", contrast * 100f)})", fontSize = 13.sp)
                        Slider(
                            value = contrast,
                            onValueChange = { contrast = it },
                            valueRange = -0.6f..0.6f,
                            colors = SliderDefaults.colors(thumbColor = CyberCyan, activeTrackColor = NeonViolet)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (muteAudio) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = if (muteAudio) AlertCrimson else CyberCyan
                                )
                                Column {
                                    Text("Mute Exported Audio", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (muteAudio) "Audio track will be removed" else "Original audio track kept",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(checked = muteAudio, onCheckedChange = { muteAudio = it })
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Output Filename Card (Always saves a NEW file into Movies/MS Player Edited — never overwrites original)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Output File Name", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = outputFileName,
                    onValueChange = { outputFileName = it },
                    label = { Text("Saved as new .mp4 in Movies/MS Player Edited") },
                    singleLine = true,
                    enabled = !isExporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_filename_input")
                )
                Text(
                    text = "Safe export: your original video file is never overwritten or deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
