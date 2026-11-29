package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.i18n.LocalAppStrings
import com.example.ui.components.MsBrandWordmark
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AppThemePreset
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.FULL_THEME_COLOR_PALETTE
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.ui.theme.ThemeColorMixer

/**
 * Clean, Well-Organized More Screen with Separate Feature Cards:
 * 1. Video Lock / Private Vault
 * 2. Themes
 * 3. Online Streaming
 * 4. Video Downloader
 * 5. Settings
 * 6. Help & Feedback
 * 7. About
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoreScreen(
    currentTheme: AppThemePreset,
    customThemeColors: List<Long> = emptyList(),
    hasGalleryThemeBg: Boolean = false,
    vaultVideoCount: Int,
    trashedVideoCount: Int = 0,
    onOpenGlobalSearch: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenTrashBin: () -> Unit = {},
    onSelectTheme: (AppThemePreset) -> Unit,
    onCustomThemeColorsChange: (List<Long>) -> Unit = {},
    onPickGalleryThemeBg: () -> Unit = {},
    onClearGalleryThemeBg: () -> Unit = {},
    onOpenFileTransfer: () -> Unit,
    onOpenVideoEditor: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSupport: () -> Unit,
    isCastingToTv: Boolean = false,
    onOpenCastToTv: () -> Unit = {},
    onOpenShareApp: () -> Unit = {},
    onOpenCinemaClubGift: () -> Unit = {},
    onRequestExitApp: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    var showThemesSheet by remember { mutableStateOf(false) }
    var themesFullScreen by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MsBrandWordmark(tagline = strings.tagline)
                IconButton(
                    onClick = onOpenGlobalSearch,
                    modifier = Modifier.testTag("more_global_search_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = strings.globalSearchTitle,
                        tint = CyberCyan
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = strings.moreTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
        }

        // 0b. Cast to TV (Smart TV DLNA, TV Browser QR & Wireless Display)
        item {
            MoreFeatureCard(
                icon = if (isCastingToTv) Icons.Filled.CastConnected else Icons.Filled.Cast,
                accentColor = CyberCyan,
                title = strings.castToTvTitle,
                subtitle = if (isCastingToTv) strings.castActiveSubtitle else strings.castToTvSubtitle,
                testTag = "more_card_cast_to_tv",
                onClick = onOpenCastToTv
            )
        }

        // 0c. Share MS Player App (Send APK / Invite Friend via Message / Zero-MB Wi-Fi QR)
        item {
            MoreFeatureCard(
                icon = Icons.Filled.Share,
                accentColor = SyncEmerald,
                title = strings.shareAppTitle,
                subtitle = strings.shareAppCardSubtitle,
                testTag = "more_card_share_app",
                onClick = onOpenShareApp
            )
        }

        // 1. Video Lock / Private Vault
        item {
            MoreFeatureCard(
                icon = Icons.Filled.Lock,
                accentColor = NeonViolet,
                title = strings.vaultTitle,
                subtitle = if (vaultVideoCount > 0) {
                    "$vaultVideoCount ${strings.videosCount} • AES-256-GCM"
                } else {
                    strings.moreVaultSubtitle
                },
                testTag = "more_card_vault",
                onClick = onOpenVault
            )
        }

        // 1b. Trash File (30-Day Recoverable Recycle Bin)
        item {
            MoreFeatureCard(
                icon = Icons.Outlined.DeleteOutline,
                accentColor = AlertCrimson,
                title = strings.trashBinTitle,
                subtitle = if (trashedVideoCount > 0) {
                    "$trashedVideoCount ${strings.videosCount} • ${strings.trashBinSubtitle}"
                } else {
                    strings.trashBinSubtitle
                },
                testTag = "more_card_trash",
                onClick = onOpenTrashBin
            )
        }

        // 2. Themes (All Colors, Multi-Color Mixer & Gallery Photo Theme)
        item {
            val activeThemeDesc = buildString {
                if (customThemeColors.isNotEmpty()) {
                    append("${customThemeColors.size} colors")
                } else {
                    append(currentTheme.displayName)
                }
                if (hasGalleryThemeBg) append(" • Gallery")
            }
            MoreFeatureCard(
                icon = Icons.Filled.Palette,
                accentColor = ElectricPurple,
                title = strings.moreThemesTitle,
                subtitle = "$activeThemeDesc • ${strings.themesCardSubtitle}",
                testTag = "more_card_themes",
                onClick = {
                    themesFullScreen = false
                    showThemesSheet = true
                }
            )
        }

        // 3. High-Speed Offline File Transfer (SHAREit-style)
        item {
            MoreFeatureCard(
                icon = Icons.Filled.SwapHoriz,
                accentColor = ElectricBlue,
                title = strings.fileTransferTitle,
                subtitle = strings.fileTransferSubtitle,
                testTag = "more_card_transfer",
                onClick = onOpenFileTransfer
            )
        }

        // 4. Video Editor (Trim, Crop, Rotate, Aspect Ratio, Brightness/Contrast, Keep/Mute Audio)
        item {
            MoreFeatureCard(
                icon = Icons.Filled.ContentCut,
                accentColor = ElectricPurple,
                title = strings.videoEditorTitle,
                subtitle = strings.videoEditorSubtitle,
                testTag = "more_card_video_editor",
                onClick = onOpenVideoEditor
            )
        }

        // 6. Settings (Separate categorized hub)
        item {
            MoreFeatureCard(
                icon = Icons.Filled.Settings,
                accentColor = SyncEmerald,
                title = strings.navSettings,
                subtitle = strings.settingsCardSubtitle,
                testTag = "more_card_settings",
                onClick = onOpenSettings
            )
        }

        // 7. Support & Developer
        item {
            MoreFeatureCard(
                icon = Icons.Filled.SupportAgent,
                accentColor = Color(0xFFF59E0B),
                title = strings.supportTitle,
                subtitle = strings.developerCreditLabel,
                testTag = "more_card_support",
                onClick = onOpenSupport
            )
        }

        // 8. About
        item {
            MoreFeatureCard(
                icon = Icons.Filled.Info,
                accentColor = Color(0xFF94A3B8),
                title = strings.moreAboutTitle,
                subtitle = "${strings.appName} – ${strings.tagline}",
                testTag = "more_card_about",
                onClick = { showAboutDialog = true }
            )
        }

        // 9. Exit MS Player (with confirmation dialog)
        item {
            MoreFeatureCard(
                icon = Icons.AutoMirrored.Filled.ExitToApp,
                accentColor = AlertCrimson,
                title = strings.exitYesButton,
                subtitle = strings.exitConfirmTitle,
                testTag = "more_card_exit_app",
                onClick = onRequestExitApp
            )
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    // Compact Expandable Themes Selector Dialog (Presets + All Colors Multi-Color Mixer + Gallery Photo)
    if (showThemesSheet) {
        Dialog(
            onDismissRequest = {
                showThemesSheet = false
                themesFullScreen = false
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (themesFullScreen) 0.92f else 0.56f)),
                contentAlignment = if (themesFullScreen) Alignment.Center else Alignment.BottomCenter
            ) {
                Surface(
                    shape = if (themesFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .then(
                            if (themesFullScreen) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 14.dp)
                                    .height(440.dp)
                            }
                        )
                        .border(1.dp, NeonViolet.copy(alpha = 0.45f), if (themesFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { themesFullScreen = !themesFullScreen },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = strings.moreThemesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { themesFullScreen = !themesFullScreen },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (themesFullScreen) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                                    contentDescription = if (themesFullScreen) "Compact" else "Full screen",
                                    tint = CyberCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    showThemesSheet = false
                                    themesFullScreen = false
                                },
                                modifier = Modifier
                                    .size(36.dp)
                                    .testTag("more_themes_close_x")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = strings.closeButton, modifier = Modifier.size(20.dp))
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Multi-Color Mixer
                            Text(strings.colorMixerTitle, style = MaterialTheme.typography.labelLarge, color = CyberCyan)
                            val mixBrush = remember(customThemeColors) {
                                ThemeColorMixer.buildAccentBrush(customThemeColors, NeonViolet, CyberCyan)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(mixBrush)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (customThemeColors.isEmpty()) strings.themesCardSubtitle else "${customThemeColors.size}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (customThemeColors.isNotEmpty()) {
                                        Text(
                                            text = strings.reset,
                                            color = Color.White,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.4f))
                                                .clickable { onCustomThemeColorsChange(emptyList()) }
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                FULL_THEME_COLOR_PALETTE.forEach { swatch ->
                                    val selected = swatch.argb in customThemeColors
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(swatch.color)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val list = customThemeColors.toMutableList()
                                                if (selected) list.remove(swatch.argb) else {
                                                    if (list.size >= 4) list.removeAt(0)
                                                    list.add(swatch.argb)
                                                }
                                                onCustomThemeColorsChange(list)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (selected) {
                                            Icon(Icons.Filled.Check, contentDescription = swatch.name, tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }

                            // Gallery Photo Theme Picker
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onPickGalleryThemeBg,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("more_pick_gallery_theme")
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (hasGalleryThemeBg) strings.changePhotoLabel else strings.galleryThemeTitle, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                if (hasGalleryThemeBg) {
                                    OutlinedButton(
                                        onClick = onClearGalleryThemeBg,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson)
                                    ) {
                                        Text(strings.removeLabel, fontSize = 12.sp)
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text(strings.signaturePresetsTitle, style = MaterialTheme.typography.labelLarge, color = CyberCyan)

                            AppThemePreset.entries.forEach { preset ->
                                val selected = customThemeColors.isEmpty() && preset == currentTheme
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) preset.previewPrimary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) preset.previewPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            onCustomThemeColorsChange(emptyList())
                                            onSelectTheme(preset)
                                        }
                                        .testTag("theme_preset_${preset.code}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(preset.previewSurface)
                                                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(preset.previewPrimary)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(preset.previewSecondary)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(preset.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = preset.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (selected) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = "Active", tint = preset.previewPrimary)
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }

    // Comprehensive Scrollable About MS Player Dialog
    if (showAboutDialog) {
        Dialog(
            onDismissRequest = { showAboutDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 28.dp)
                    .border(1.2.dp, NeonViolet.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
                    .testTag("more_about_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "About MS Player",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "MS Player – Play Smart, Watch Better.",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyberCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(
                            onClick = { showAboutDialog = false },
                            modifier = Modifier.testTag("about_dialog_close_x")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close")
                        }
                    }

                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} • Optimized for Budget & Flagship Android Phones (32-bit & 64-bit)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "MS Player is an all-in-one, high-performance media hub crafted to play every video and song smoothly with smart AI subtitles, cinema-grade audio boost, privacy protection, and zero clutter.",
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp
                        )

                        HelpTipRow(
                            title = "1. Smooth 4K, 10-bit HEVC & Universal Playback",
                            body = "Dual-engine playback combining Hardware (HW/HW+) acceleration with built-in LibVLC/FFmpeg Software (SW) decoding. Automatically switches on heavy 10-bit HEVC, 4K, MKV, MP4, WebM, AVI, HLS & DASH videos with zero black screen or stuttering."
                        )
                        HelpTipRow(
                            title = "2. Smart Bangla & 59+ Language AI Subtitles",
                            body = "AI Sub automatically reads embedded or external subtitles and translates them live into clean, natural spoken Bangla (চলিত ভাষা) and 59+ world languages directly on your phone. Live Voice AI Translate is Coming Soon."
                        )
                        HelpTipRow(
                            title = "3. Extra 200% Sound Booster",
                            body = "Quiet movie dialogue or low phone speakers? Swipe right-side volume past 100% or open the Three-Dot (⋮) player menu to boost volume cleanly up to 200%."
                        )
                        HelpTipRow(
                            title = "4. Pro Cinema Gestures & Auto-Rotate",
                            body = "Auto-rotates smoothly when you tilt your phone. Swipe left for brightness, right for volume & sound boost, swipe horizontally to seek, double-tap for ±10s or play/pause, long-press and slide for 2.0x–4.0x speed, and pinch to zoom up to 4.0x."
                        )
                        HelpTipRow(
                            title = "5. Universal Word-Tap Subtitle Sync",
                            body = "Out-of-sync subtitle? Tap any spoken word right on screen or inside the full-script sync overlay to lock subtitle timing accurately and save offsets per video."
                        )
                        HelpTipRow(
                            title = "6. Floating Pop-up (PiP) & Background Audio",
                            body = "Keep watching in a floating Picture-in-Picture window while multitasking, or switch any video into screen-off Audio Mode to listen like a podcast and save battery."
                        )
                        HelpTipRow(
                            title = "7. Smart Music Player with Synced .LRC Lyrics & Sleep Timer",
                            body = "Full local audio library, custom playlists, live synchronized .LRC lyrics with custom start-second timing, and a dedicated Audio Sleep Timer."
                        )
                        HelpTipRow(
                            title = "8. Sleep Guard Auto-Pause & Screen Lock",
                            body = "Fall asleep watching without draining battery. Sleep Guard auto-pauses playback on your chosen interval, dims the display, and can lock your phone screen safely."
                        )
                        HelpTipRow(
                            title = "9. AES-256-GCM Private Lock Folder (Vault)",
                            body = "Protect private videos with real on-device AES-256 encryption locked by PIN, Pattern, Password, or Fingerprint — hidden completely from galleries, recent apps, and watch history."
                        )
                        HelpTipRow(
                            title = "10. Offline File Transfer, Video Editor & 4K Downloader",
                            body = "Share videos and songs offline at high speed via QR pairing (SHA-256 verified), trim/crop/rotate/color-grade clips in the built-in Video Editor, and stream 4K links or download with live notification progress."
                        )
                        HelpTipRow(
                            title = "11. Multi-Color Theme Mixer, Gallery Themes & 32 Languages",
                            body = "Mix up to 4 custom colors into a live gradient theme, set any photo from your gallery as your app background, and use MS Player in 32 world languages including Bangla and English."
                        )
                        HelpTipRow(
                            title = "12. Privacy-First & Lightweight",
                            body = "No tracking, no forced sign-up, zero hidden uploads. Your media, subtitles, lyrics, and private vault stay 100% on your device."
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = { showAboutDialog = false },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                            modifier = Modifier.testTag("about_dialog_ok_btn")
                        ) {
                            Text(strings.closeButton, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private val MoreCardShape = RoundedCornerShape(18.dp)
private val MoreIconBoxShape = RoundedCornerShape(13.dp)

@Composable
private fun MoreFeatureCard(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MoreCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), MoreCardShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(MoreIconBoxShape)
                    .background(accentColor.copy(alpha = 0.18f))
                    .border(1.dp, accentColor.copy(alpha = 0.45f), MoreIconBoxShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HelpTipRow(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = CyberCyan, fontWeight = FontWeight.Bold)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
