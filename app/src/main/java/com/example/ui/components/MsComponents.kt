package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.VideoRecordEntity
import com.example.data.VideoTitleFormatter
import com.example.i18n.LocalAppStrings
import com.example.subtitle.SubtitleSyncEngine
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import java.util.Locale

val MsPrimaryGradient = Brush.horizontalGradient(
    colors = listOf(NeonViolet, ElectricPurple, CyberCyan)
)

private val ThumbShape = RoundedCornerShape(12.dp)
private val CardShape = RoundedCornerShape(16.dp)
private val BadgeShape = RoundedCornerShape(5.dp)
private val NewBadgeShape = RoundedCornerShape(6.dp)

private val ThumbFallbackBrush = Brush.linearGradient(
    colors = listOf(Color(0xFF1F123A), Color(0xFF111833), Color(0xFF090914))
)
private val ThumbFallbackOnlineBrush = Brush.linearGradient(
    colors = listOf(Color(0xFF0E1C3F), Color(0xFF22134A), Color(0xFF0A0A16))
)
private val ThumbScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.55f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.74f)
)

@Composable
fun MsBrandWordmark(
    tagline: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(11.dp))
                .border(1.2.dp, MsPrimaryGradient, RoundedCornerShape(11.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.ms_player_logo),
                contentDescription = "MS Player Logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.ExtraBold)) {
                        append("MS ")
                    }
                    withStyle(SpanStyle(brush = MsPrimaryGradient, fontWeight = FontWeight.Bold)) {
                        append("Player")
                    }
                },
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = tagline,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * OOM-safe, 5,000-video-ready thumbnail composable backed by singleton VideoThumbnailCache.
 * Cancels off-screen thumbnail decode automatically when scrolled out of the LazyColumn viewport.
 */
@Composable
fun VideoThumbnailBox(
    video: VideoRecordEntity,
    modifier: Modifier = Modifier,
    showPlayIcon: Boolean = false
) {
    val context = LocalContext.current
    val formatBadge = remember(video.title, video.uri, video.mimeType) {
        extractFormatBadge(video.title, video.uri, video.mimeType)
    }
    val progress = remember(video.lastPositionMs, video.durationMs) {
        if (video.durationMs > 0L) (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
        else 0f
    }

    val thumbnailBitmap by produceState(
        initialValue = if (video.isOnline) null else VideoThumbnailCache.getCached(video.uri),
        key1 = video.uri,
        key2 = video.isOnline
    ) {
        if (!video.isOnline && value == null) {
            value = VideoThumbnailCache.loadThumbnail(context, video.uri)
        }
    }

    Box(
        modifier = modifier
            .clip(ThumbShape)
            .border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), ThumbShape)
    ) {
        val bmp = thumbnailBitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            ThumbnailFallbackArt(isOnline = video.isOnline)
        }

        // Bottom dark scrim for duration pill readability
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ThumbScrimBrush)
        )

        if (showPlayIcon) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f))
                    .border(1.dp, NeonViolet.copy(alpha = 0.75f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Format badge top-left
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
                .clip(BadgeShape)
                .background(if (video.isOnline) ElectricBlue.copy(alpha = 0.85f) else NeonViolet.copy(alpha = 0.82f))
        ) {
            Text(
                text = formatBadge,
                color = Color.White,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }

        // Prominent Episode badge top-right (e.g. "EP 1102" or "S02 E09")
        val thumbMeta = remember(video.title) { VideoTitleFormatter.parse(video.title) }
        if (thumbMeta.episodeBadge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .clip(BadgeShape)
                    .background(Color(0xDD0B1224))
                    .border(0.8.dp, CyberCyan.copy(alpha = 0.85f), BadgeShape)
            ) {
                Text(
                    text = thumbMeta.episodeBadge,
                    color = CyberCyan,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }

        // Duration pill bottom-left (crisp VISHO / PLAYit look)
        if (video.durationMs > 0L) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
                    .clip(BadgeShape)
                    .background(Color.Black.copy(alpha = 0.76f))
            ) {
                Text(
                    text = SubtitleSyncEngine.formatTimestamp(video.durationMs),
                    color = Color.White,
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                )
            }
        }

        // Playback resume bar along bottom edge
        if (progress > 0.01f) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp),
                color = CyberCyan,
                trackColor = Color.White.copy(alpha = 0.22f)
            )
        }
    }
}

@Composable
private fun ThumbnailFallbackArt(isOnline: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isOnline) ThumbFallbackOnlineBrush else ThumbFallbackBrush),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isOnline) Icons.Outlined.Language else Icons.Outlined.Movie,
            contentDescription = null,
            tint = CyberCyan.copy(alpha = 0.55f),
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
fun VideoThumbnailImage(
    uri: String,
    isOnline: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val thumbnailBitmap by produceState(
        initialValue = if (isOnline) null else VideoThumbnailCache.getCached(uri),
        key1 = uri,
        key2 = isOnline
    ) {
        if (!isOnline && value == null) {
            value = VideoThumbnailCache.loadThumbnail(context, uri)
        }
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumbnailBitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            ThumbnailFallbackArt(isOnline = isOnline)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListCard(
    video: VideoRecordEntity,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null,
    onEditVideo: (() -> Unit)? = null,
    onDownloadOnline: (() -> Unit)? = null,
    onOpenMoreMenu: (() -> Unit)? = null,
    isCurrentlyPlaying: Boolean = false,
    showNewTag: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val cardBgColor = when {
        isSelected -> CyberCyan.copy(alpha = 0.16f)
        isCurrentlyPlaying -> NeonViolet.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val cardBorderColor = when {
        isSelected -> CyberCyan
        isCurrentlyPlaying -> NeonViolet.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(cardBgColor)
            .border(
                width = if (isSelected) 1.6.dp else 1.dp,
                color = cardBorderColor,
                shape = CardShape
            )
            .combinedClickable(
                onClick = onPlay,
                onLongClick = onLongClick
            )
            .testTag("video_card_${video.uri.hashCode()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) CyberCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(24.dp)
                )
            }
            VideoThumbnailBox(
                video = video,
                showPlayIcon = false,
                modifier = Modifier
                    .width(134.dp)
                    .aspectRatio(16f / 9f)
            )

            Spacer(modifier = Modifier.width(12.dp))

            val titleMeta = remember(video.title) { VideoTitleFormatter.parse(video.title) }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = titleMeta.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrentlyPlaying) CyberCyan else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (showNewTag && video.lastPlayedAt == 0L) {
                        Box(
                            modifier = Modifier
                                .clip(NewBadgeShape)
                                .background(NeonViolet.copy(alpha = 0.22f))
                                .border(0.8.dp, NeonViolet, NewBadgeShape)
                        ) {
                            Text(
                                text = strings.newBadge,
                                color = CyberCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }

                    val sizeText = remember(video.sizeBytes) { formatFileSize(video.sizeBytes) }
                    val subtitleText = buildList {
                        titleMeta.qualityBadge?.let { add(it) }
                        if (sizeText.isNotEmpty()) add(sizeText)
                        if (video.folderName.isNotBlank()) add(video.folderName)
                    }.joinToString(" • ")

                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (video.lastPositionMs > 1000L) {
                    Text(
                        text = "${strings.resumePlayback}: ${SubtitleSyncEngine.formatTimestamp(video.lastPositionMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyberCyan,
                        fontFamily = MonoFontFamily,
                        maxLines = 1
                    )
                }
            }

            var menuExpanded by remember { mutableStateOf(false) }
            val hasOverflowActions = onOpenMoreMenu != null ||
                (onDownloadOnline != null && video.isOnline) ||
                (onMoveToVault != null && !video.isOnline) ||
                (onEditVideo != null && !video.isOnline) ||
                onDelete != null

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite_toggle_${video.uri.hashCode()}")
                ) {
                    Icon(
                        imageVector = if (video.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Toggle favorite",
                        tint = if (video.isFavorite) ElectricPurple else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (hasOverflowActions) {
                    Box {
                        IconButton(
                            onClick = {
                                if (onOpenMoreMenu != null) {
                                    onOpenMoreMenu()
                                } else {
                                    menuExpanded = true
                                }
                            },
                            modifier = Modifier.testTag("video_more_${video.uri.hashCode()}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "More options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (onEditVideo != null && !video.isOnline) {
                                DropdownMenuItem(
                                    text = { Text(strings.editVideoAction) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCut,
                                            contentDescription = null,
                                            tint = NeonViolet
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onEditVideo()
                                    }
                                )
                            }
                            if (onMoveToVault != null && !video.isOnline) {
                                DropdownMenuItem(
                                    text = { Text(strings.vaultMoveToLockFolder) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Lock,
                                            contentDescription = null,
                                            tint = CyberCyan
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onMoveToVault()
                                    }
                                )
                            }
                            if (onDownloadOnline != null && video.isOnline) {
                                DropdownMenuItem(
                                    text = { Text(strings.downloadQualityAction) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.Download,
                                            contentDescription = null,
                                            tint = CyberCyan
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDownloadOnline()
                                    }
                                )
                            }
                            if (onDelete != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (video.isOnline) strings.removeLinkAction else strings.deletePermanentlyButton,
                                            color = if (video.isOnline) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (video.isOnline) Icons.Outlined.LinkOff else Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = if (video.isOnline) CyberCyan else MaterialTheme.colorScheme.error
                                        )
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
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(NeonViolet.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    .border(1.dp, NeonViolet.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CyberCyan,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NeonViolet,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

fun extractFormatBadge(title: String, uri: String, mimeType: String): String {
    val combined = "$title $uri".lowercase(Locale.ROOT)
    return when {
        combined.contains(".m3u8") || mimeType.contains("mpegurl", true) -> "HLS"
        combined.contains(".mpd") || mimeType.contains("dash", true) -> "DASH"
        combined.contains(".mkv") || mimeType.contains("matroska", true) -> "MKV"
        combined.contains(".avi") -> "AVI"
        combined.contains(".mov") -> "MOV"
        combined.contains(".webm") -> "WEBM"
        combined.contains(".mp4") || mimeType.contains("mp4", true) -> "MP4"
        else -> "VIDEO"
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

fun formatDuration(ms: Long): String = SubtitleSyncEngine.formatTimestamp(ms.coerceAtLeast(0L))

