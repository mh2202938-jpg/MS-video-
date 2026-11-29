package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.subtitle.CalibrationResult
import com.example.subtitle.SubtitleCue
import com.example.subtitle.SubtitleSyncEngine
import com.example.subtitle.UniversalSubtitleParser
import com.example.ui.theme.BengaliFontFamily
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald

/**
 * CloudStream-Style Universal Smart Subtitle Sync Overlay:
 * - Shows BOTH past/current cues (bright bold white) AND upcoming/future cues right below
 *   in muted gray so when subtitles lag behind audio, the user sees what is coming next and
 *   can tap any upcoming/current/past line or word to instantly sync the entire track!
 * - Video continues playing live underneath without restarting.
 * - Minimal CloudStream-inspired right/bottom control pane: Subtitle Delay title, live delay
 *   status, `< − [ 0 ] + >` stepper, and Apply (white) / Reset / Cancel buttons.
 * - Zero Audio Sync clutter, zero Subtitle Download clutter.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitleSyncOverlay(
    subtitleTitle: String,
    cues: List<SubtitleCue>,
    playbackPositionMs: Long,
    isPlaying: Boolean,
    currentOffsetMs: Long,
    initialOffsetMs: Long,
    canUndo: Boolean,
    calibrationSampleCount: Int,
    language: AppLanguage,
    onTogglePlayPause: () -> Unit,
    onTapSyncTargetMs: (Long, String) -> CalibrationResult,
    onSetOffsetMs: (Long) -> Unit,
    onAdjustOffsetMs: (Long) -> Unit,
    onUndoOffset: () -> Unit,
    onPickSubtitleFile: () -> Unit,
    onApplyAndClose: () -> Unit,
    onResetOffset: () -> Unit,
    onCancelAndClose: (Long) -> Unit
) {
    val strings = LocalAppStrings.current
    val isBengali = language == AppLanguage.BENGALI
    val listState = rememberLazyListState()
    var autoFollow by remember { mutableStateOf(true) }
    var isFullScreen by remember { mutableStateOf(false) }
    var hasInitialJumped by remember { mutableStateOf(false) }
    var selectedCueIndex by remember { mutableStateOf<Int?>(null) }
    var selectedSummary by remember { mutableStateOf<String?>(null) }
    var msInputText by remember(currentOffsetMs) { mutableStateOf(currentOffsetMs.toString()) }

    // Active cue index: last cue whose shifted start timestamp <= playbackPositionMs
    // Everything <= activeCueIndex renders in crisp bold white (past & current);
    // everything > activeCueIndex renders in muted gray (upcoming preview!).
    val activeCueIndex = remember(cues, playbackPositionMs, currentOffsetMs) {
        if (cues.isEmpty()) -1
        else {
            var lastPassed = -1
            for (i in cues.indices) {
                if (cues[i].shiftedStartMs(currentOffsetMs) <= playbackPositionMs) {
                    lastPassed = i
                } else {
                    break
                }
            }
            if (lastPassed >= 0) lastPassed
            else SubtitleSyncEngine.findNearestCueIndex(cues, playbackPositionMs, currentOffsetMs)
        }
    }

    // ONLY pause auto-follow when the USER physically drags the list (never on programmatic scroll!)
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            autoFollow = false
        }
    }

    LaunchedEffect(activeCueIndex, autoFollow, cues.size) {
        if (autoFollow && activeCueIndex >= 0 && cues.isNotEmpty()) {
            val targetIdx = (activeCueIndex - 1).coerceAtLeast(0)
            if (!hasInitialJumped) {
                hasInitialJumped = true
                runCatching { listState.scrollToItem(targetIdx) }
            } else {
                runCatching { listState.animateScrollToItem(targetIdx) }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isFullScreen) Color(0xF0000000) else Color(0x88000000))
            .testTag("subtitle_sync_overlay"),
        contentAlignment = if (isFullScreen) Alignment.Center else Alignment.BottomCenter
    ) {
        Surface(
            shape = if (isFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            color = Color(0xF20B0B16),
            modifier = if (isFullScreen) {
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            } else {
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.62f)
                    .navigationBarsPadding()
                    .border(
                        width = 1.dp,
                        color = NeonViolet.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                    )
            }
        ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact header: title, live timestamp, Play/Pause, Expand/Collapse, and Close (X)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isFullScreen = !isFullScreen }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = subtitleTitle.ifBlank { strings.subtitleTrack },
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 6.dp)
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.White.copy(alpha = 0.08f)
                ) {
                    Text(
                        text = if (cues.isNotEmpty()) {
                            "${SubtitleSyncEngine.formatTimestamp(playbackPositionMs)} • ${cues.size}"
                        } else {
                            SubtitleSyncEngine.formatTimestamp(playbackPositionMs)
                        },
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = CyberCyan,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .testTag("sync_overlay_play_pause")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { isFullScreen = !isFullScreen },
                    modifier = Modifier.size(36.dp).testTag("sync_overlay_fullscreen_toggle")
                ) {
                    Icon(
                        imageVector = if (isFullScreen) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                        contentDescription = if (isFullScreen) "Compact view" else "Full screen",
                        tint = CyberCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { onCancelAndClose(initialOffsetMs) },
                    modifier = Modifier.size(36.dp).testTag("sync_overlay_back")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = strings.cancel,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (cues.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = strings.noSubtitleLoadedForSync,
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onPickSubtitleFile,
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.FileOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.loadExternalSubtitle, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val isWide = maxWidth >= 520.dp

                    // LEFT / TOP PANE: CloudStream Live Lyrics-Style Script (White = past/current, Gray = upcoming)
                    val cueListPane: @Composable (Modifier) -> Unit = { paneMod ->
                        Box(modifier = paneMod) {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(
                                    items = cues,
                                    key = { idx, cue -> "${idx}_${cue.startMs}" }
                                ) { idx, cue ->
                                    val isPassedOrCurrent = idx <= activeCueIndex
                                    val isCurrent = idx == activeCueIndex
                                    val isTapped = idx == selectedCueIndex

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                when {
                                                    isTapped -> SyncEmerald.copy(alpha = 0.16f)
                                                    isCurrent -> Color.White.copy(alpha = 0.06f)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .clickable {
                                                val cal = onTapSyncTargetMs(cue.startMs, cue.cleanText.take(24))
                                                selectedCueIndex = idx
                                                autoFollow = true
                                                selectedSummary = formatCalibrationBanner(strings.syncSuccessLabel, cal)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                            .testTag("sync_cue_row_$idx")
                                    ) {
                                        val cueIsRtl = UniversalSubtitleParser.isRtlSubtitleText(cue.cleanText)
                                        val cueFontFamily = if (UniversalSubtitleParser.containsBengaliScript(cue.cleanText)) {
                                            BengaliFontFamily
                                        } else {
                                            FontFamily.SansSerif
                                        }
                                        CompositionLocalProvider(
                                            LocalLayoutDirection provides if (cueIsRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = cue.cleanText,
                                                    fontFamily = cueFontFamily,
                                                    fontSize = if (isPassedOrCurrent) 18.sp else 17.sp,
                                                    fontWeight = if (isPassedOrCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                                    color = when {
                                                        isTapped -> SyncEmerald
                                                        isPassedOrCurrent -> Color.White
                                                        else -> Color(0xFF777780) // Muted gray upcoming lines
                                                    },
                                                    lineHeight = 25.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (isTapped) {
                                                    Icon(
                                                        imageVector = Icons.Filled.CheckCircle,
                                                        contentDescription = "Synced",
                                                        tint = SyncEmerald,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }

                                            // Universal word-level tap refinement chips shown on the tapped line
                                            if (isTapped && cue.words.size > 1) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    cue.words.forEach { word ->
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = Color.White.copy(alpha = 0.12f),
                                                            modifier = Modifier
                                                                .border(
                                                                    0.8.dp,
                                                                    CyberCyan.copy(alpha = 0.65f),
                                                                    RoundedCornerShape(8.dp)
                                                                )
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable {
                                                                    val cal = onTapSyncTargetMs(word.estimatedTimeMs, word.text)
                                                                    selectedCueIndex = idx
                                                                    autoFollow = true
                                                                    selectedSummary = formatCalibrationBanner(
                                                                        "\"${word.text}\" • ${strings.syncSuccessLabel}",
                                                                        cal
                                                                    )
                                                                }
                                                                .testTag("sync_word_${idx}_${word.wordIndex}")
                                                        ) {
                                                            Text(
                                                                text = word.text,
                                                                fontFamily = cueFontFamily,
                                                                fontSize = 12.sp,
                                                                color = Color.White,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (!autoFollow) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = NeonViolet,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { autoFollow = true }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.MyLocation,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = strings.followVideo,
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // RIGHT / BOTTOM PANE: Exact CloudStream-Style Minimal Delay Controls
                    val controlPane: @Composable (Modifier) -> Unit = { paneMod ->
                        Column(
                            modifier = paneMod
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Spacer(modifier = Modifier.weight(1f, fill = isWide))

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Centered Title
                                Text(
                                    text = if (isBengali) "সাবটাইটেল বিলম্ব" else "Subtitle Delay",
                                    fontFamily = BengaliFontFamily,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )

                                // Centered Delay Status Subtitle
                                Text(
                                    text = selectedSummary ?: buildDelayStatusText(currentOffsetMs, language),
                                    fontFamily = BengaliFontFamily,
                                    color = if (selectedSummary != null) SyncEmerald else Color(0xFFB4B4BE),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (calibrationSampleCount >= 2) {
                                    Text(
                                        text = "${calibrationSampleCount}x calibrated",
                                        color = CyberCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // CloudStream Exact Stepper Row:  <   −   [  0  ]   +   >
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    StepperIconWithHint(
                                        icon = Icons.Filled.ChevronLeft,
                                        contentDescription = "-500ms",
                                        hint = "-0.5s",
                                        tag = "sync_minus_500_btn",
                                        onClick = {
                                            selectedSummary = null
                                            onAdjustOffsetMs(-500L)
                                        }
                                    )
                                    StepperIconWithHint(
                                        icon = Icons.Filled.Remove,
                                        contentDescription = "-100ms",
                                        hint = "-0.1s",
                                        tag = "sync_minus_100_btn",
                                        onClick = {
                                            selectedSummary = null
                                            onAdjustOffsetMs(-100L)
                                        }
                                    )

                                    // Clean Underlined Numeric Input matching CloudStream screenshot
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(126.dp)
                                            .padding(horizontal = 8.dp)
                                    ) {
                                        BasicTextField(
                                            value = msInputText,
                                            onValueChange = { raw ->
                                                val filtered = raw.filterIndexed { i, ch ->
                                                    ch.isDigit() || (ch == '-' && i == 0)
                                                }
                                                msInputText = filtered
                                                filtered.toLongOrNull()?.let { parsed ->
                                                    selectedSummary = null
                                                    onSetOffsetMs(parsed)
                                                }
                                            },
                                            singleLine = true,
                                            cursorBrush = SolidColor(Color.White),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = TextStyle(
                                                fontFamily = MonoFontFamily,
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = Color.White,
                                                textAlign = TextAlign.Center
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 6.dp)
                                                .testTag("sync_ms_input")
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(1.2.dp)
                                                .background(Color.White.copy(alpha = 0.65f))
                                        )
                                        Text(
                                            text = "ms",
                                            color = Color(0xFF8A8A96),
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                    }

                                    StepperIconWithHint(
                                        icon = Icons.Filled.Add,
                                        contentDescription = "+100ms",
                                        hint = "+0.1s",
                                        tag = "sync_plus_100_btn",
                                        onClick = {
                                            selectedSummary = null
                                            onAdjustOffsetMs(100L)
                                        }
                                    )
                                    StepperIconWithHint(
                                        icon = Icons.Filled.ChevronRight,
                                        contentDescription = "+500ms",
                                        hint = "+0.5s",
                                        tag = "sync_plus_500_btn",
                                        onClick = {
                                            selectedSummary = null
                                            onAdjustOffsetMs(500L)
                                        }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.weight(1f, fill = isWide))
                            Spacer(modifier = Modifier.height(14.dp))

                            // Bottom 3-Button Bar matching CloudStream screenshot:
                            // [ Apply (White) ] [ Reset (Dark) ] [ Cancel (Dark) ]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (canUndo) {
                                    IconButton(
                                        onClick = {
                                            selectedSummary = null
                                            onUndoOffset()
                                        },
                                        modifier = Modifier.testTag("sync_undo_button")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = strings.undo,
                                            tint = Color.White.copy(alpha = 0.85f)
                                        )
                                    }
                                }

                                // Apply (Solid White Pill) — commits any typed offset first, then persists & closes
                                Button(
                                    onClick = {
                                        msInputText.trim().toLongOrNull()?.let { typedMs ->
                                            if (typedMs != currentOffsetMs) {
                                                onSetOffsetMs(typedMs)
                                            }
                                        }
                                        onApplyAndClose()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color.Black
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .testTag("sync_apply_button")
                                ) {
                                    Text(
                                        text = if (isBengali) "প্রয়োগ করুন" else "Apply",
                                        fontFamily = BengaliFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1
                                    )
                                }

                                // Reset (Dark Pill)
                                Button(
                                    onClick = {
                                        selectedSummary = null
                                        selectedCueIndex = null
                                        onResetOffset()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1A1A22),
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                    modifier = Modifier
                                        .weight(0.85f)
                                        .testTag("sync_reset_button")
                                ) {
                                    Text(
                                        text = if (isBengali) "রিসেট" else "Reset",
                                        fontFamily = BengaliFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1
                                    )
                                }

                                // Cancel (Dark Pill)
                                Button(
                                    onClick = { onCancelAndClose(initialOffsetMs) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1A1A22),
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .testTag("sync_cancel_button")
                                ) {
                                    Text(
                                        text = if (isBengali) "বাতিল করুন" else "Cancel",
                                        fontFamily = BengaliFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (isWide) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            cueListPane(Modifier.weight(0.52f).fillMaxHeight())
                            controlPane(Modifier.weight(0.48f).fillMaxHeight())
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            cueListPane(Modifier.weight(0.56f).fillMaxWidth())
                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                            controlPane(Modifier.weight(0.44f).fillMaxWidth())
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun StepperIconWithHint(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    hint: String,
    tag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(44.dp)
                .testTag(tag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = hint,
            fontFamily = MonoFontFamily,
            fontSize = 9.5.sp,
            color = Color(0xFF7B7B86)
        )
    }
}

private fun formatCalibrationBanner(prefix: String, result: CalibrationResult): String {
    val ms = SubtitleSyncEngine.formatOffsetMs(result.appliedOffsetMs)
    val sec = SubtitleSyncEngine.formatOffsetSeconds(result.appliedOffsetMs)
    return if (result.refinedFromHistory) {
        "$prefix $ms ($sec) • ${result.sampleCount}x"
    } else {
        "$prefix $ms ($sec)"
    }
}

private fun buildDelayStatusText(offsetMs: Long, language: AppLanguage): String {
    val secStr = SubtitleSyncEngine.formatOffsetSeconds(offsetMs)
    val msStr = SubtitleSyncEngine.formatOffsetMs(offsetMs)
    return if (language == AppLanguage.BENGALI) {
        when {
            offsetMs == 0L -> "সাবটাইটেলে কোনো বিলম্ব নেই"
            offsetMs > 0L -> "সাবটাইটেল $secStr ($msStr) দেরিতে"
            else -> "সাবটাইটেল $secStr ($msStr) আগে"
        }
    } else {
        when {
            offsetMs == 0L -> "No subtitle delay"
            offsetMs > 0L -> "Subtitle delayed by $secStr ($msStr)"
            else -> "Subtitle advanced by $secStr ($msStr)"
        }
    }
}
