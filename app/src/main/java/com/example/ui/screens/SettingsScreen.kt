package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.ai.AiSubtitleLanguage
import com.example.data.LocalVideoScanner
import com.example.data.UserPreferences
import com.example.i18n.AppLanguage
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.music.LocalMusicScanner
import com.example.notice.AppNoticeState
import com.example.sleepguard.SleepGuardState
import com.example.sleepguard.SleepGuardTimeFormatter
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.AppThemePreset
import com.example.ui.theme.BengaliFontFamily
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricPurple
import com.example.ui.theme.FULL_THEME_COLOR_PALETTE
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SyncEmerald
import com.example.ui.theme.ThemeColorMixer
import java.util.Locale

private val SUBTITLE_COLOR_SWATCHES = listOf(
    0xFFFFFFFFL to "White",
    0xFFFFD740L to "Gold",
    0xFF38BDF8L to "Cyan",
    0xFF4ADE80L to "Mint",
    0xFFD8B4FEL to "Violet"
)

private val SPEED_PRESETS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val SEEK_SECONDS_OPTIONS = listOf(5, 10, 15, 30)

private enum class SettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
) {
    APPEARANCE(
        title = "Appearance & Themes",
        subtitle = "All colors, multi-color mixer, gallery photo theme & cinema presets",
        icon = Icons.Filled.Palette,
        accent = ElectricPurple
    ),
    LANGUAGE(
        title = "Language",
        subtitle = "32 popular world languages (English, বাংলা, हिन्दी, Español, العربية & more)",
        icon = Icons.Filled.Language,
        accent = ElectricBlue
    ),
    PLAYER(
        title = "Player Settings",
        subtitle = "Playback speed, background audio, auto PiP & swipe gestures",
        icon = Icons.Filled.PlayCircle,
        accent = NeonViolet
    ),
    SUBTITLE_STYLE(
        title = "Subtitle Settings",
        subtitle = "Font size, color swatches, background opacity & vertical position",
        icon = Icons.Filled.ClosedCaption,
        accent = CyberCyan
    ),
    SECURITY_VAULT(
        title = "Security & Vault",
        subtitle = "Private Lock Folder encryption, Private Mode & watch privacy",
        icon = Icons.Filled.Shield,
        accent = Color(0xFFF43F5E)
    ),
    SLEEP_GUARD(
        title = "Sleep Guard",
        subtitle = "Smart Auto Pause duration, interval timer & lock protection",
        icon = Icons.Filled.Bedtime,
        accent = Color(0xFFA855F7)
    ),
    STORAGE_PERMISSIONS(
        title = "Storage & Permissions",
        subtitle = "Video, Audio, Camera, Wi-Fi Direct, Bluetooth & watch history",
        icon = Icons.Filled.Folder,
        accent = Color(0xFFF59E0B)
    );

    fun localizedTitle(strings: AppStrings): String = when (this) {
        APPEARANCE -> strings.settingsCatAppearance
        LANGUAGE -> strings.languageLabel
        PLAYER -> strings.settingsCatPlayer
        SUBTITLE_STYLE -> strings.settingsCatSubtitle
        SECURITY_VAULT -> strings.settingsCatSecurity
        SLEEP_GUARD -> strings.sleepGuardTitle
        STORAGE_PERMISSIONS -> strings.settingsCatStorage
    }

    fun localizedSubtitle(strings: AppStrings): String = when (this) {
        APPEARANCE -> strings.settingsCatAppearanceSub
        LANGUAGE -> strings.settingsCatLanguageSub
        PLAYER -> strings.settingsCatPlayerSub
        SUBTITLE_STYLE -> strings.settingsCatSubtitleSub
        SECURITY_VAULT -> strings.settingsCatSecuritySub
        SLEEP_GUARD -> strings.settingsCatSleepSub
        STORAGE_PERMISSIONS -> strings.settingsCatStorageSub
    }
}

/**
 * Cleanly Organized Settings Screen (Separate from More):
 * Each category opens a focused, uncluttered detail panel with proper BackHandler support.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    sleepGuardState: SleepGuardState,
    onBack: () -> Unit,
    onOpenSleepGuard: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenSupport: () -> Unit,
    onThemePresetChange: (AppThemePreset) -> Unit,
    onCustomThemeColorsChange: (List<Long>) -> Unit = {},
    onPickGalleryThemeBg: () -> Unit = {},
    onClearGalleryThemeBg: () -> Unit = {},
    onGalleryThemeBgDimChange: (Float) -> Unit = {},
    onDarkThemeChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onAiSubtitleLanguageChange: (AiSubtitleLanguage) -> Unit = {},
    onSubtitleFontSizeChange: (Float) -> Unit,
    onSubtitleTextColorChange: (Long) -> Unit,
    onSubtitleBgOpacityChange: (Float) -> Unit,
    onSubtitleBottomPaddingChange: (Float) -> Unit,
    onDefaultSpeedChange: (Float) -> Unit,
    onBackgroundPlayChange: (Boolean) -> Unit,
    onAutoPipChange: (Boolean) -> Unit,
    onBrightnessGestureChange: (Boolean) -> Unit,
    onVolumeGestureChange: (Boolean) -> Unit,
    onPinchZoomGestureChange: (Boolean) -> Unit,
    onTwoFingerSpeedGestureChange: (Boolean) -> Unit,
    onSwipeSeekGestureChange: (Boolean) -> Unit,
    onDoubleTapPlayPauseChange: (Boolean) -> Unit,
    onDoubleTapSeekChange: (Int) -> Unit,
    onPrivateModeChange: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    isAdminAuthenticated: Boolean = false,
    onOpenAdminFileShare: (() -> Unit)? = null,
    appNoticeState: AppNoticeState = AppNoticeState(),
    onCheckForUpdates: () -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var activeCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var languageSearchQuery by remember { mutableStateOf("") }

    BackHandler {
        if (activeCategory != null) {
            activeCategory = null
        } else {
            onBack()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with Back Arrow
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (activeCategory != null) activeCategory = null else onBack()
                    },
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text(
                        text = activeCategory?.localizedTitle(strings) ?: strings.settingsTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (activeCategory == null) {
                        Text(
                            text = strings.settingsCardSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (activeCategory == null) {
            // Independent Category Cards
            SettingsCategory.entries.forEach { category ->
                item(key = category.name) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { activeCategory = category }
                            .testTag("settings_cat_${category.name.lowercase(Locale.US)}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(category.accent.copy(alpha = 0.18f))
                                    .border(1.dp, category.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(category.icon, contentDescription = null, tint = category.accent, modifier = Modifier.size(22.dp))
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(category.localizedTitle(strings), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = category.localizedSubtitle(strings),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Admin-File Share — strictly hidden for normal users; visible ONLY after successful Admin Login
            if (isAdminAuthenticated && onOpenAdminFileShare != null) {
                item(key = "settings_admin_file_share") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, CyberCyan.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onOpenAdminFileShare)
                            .testTag("settings_admin_file_share_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CyberCyan.copy(alpha = 0.18f))
                                    .border(1.dp, CyberCyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.FolderShared, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(22.dp))
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Admin-File Share", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Manage Notice JSON, APK update links & admin file shares",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = CyberCyan
                            )
                        }
                    }
                }
            }

            // Check for Updates (Tied strictly to published Notice / Smart Delta Update)
            item(key = "settings_check_update") {
                val updateAvailable = appNoticeState.settingsUpdateAvailable
                val isChecking = appNoticeState.isCheckingSettingsUpdate
                val accentColor = if (updateAvailable) SyncEmerald else CyberCyan
                val subtitleText = when {
                    isChecking -> strings.checkingUpdateLabel
                    !appNoticeState.settingsUpdateCheckMessage.isNullOrBlank() -> appNoticeState.settingsUpdateCheckMessage
                    else -> "v${BuildConfig.VERSION_NAME} • ${strings.checkUpdateSubtitle}"
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (updateAvailable) 1.4.dp else 1.dp,
                            color = accentColor.copy(alpha = if (updateAvailable) 0.65f else 0.38f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = !isChecking, onClick = onCheckForUpdates)
                        .testTag("settings_check_update_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accentColor.copy(alpha = 0.16f))
                                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                    color = CyberCyan
                                )
                            } else {
                                Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = accentColor, modifier = Modifier.size(22.dp))
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.checkUpdateTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (updateAvailable) SyncEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accentColor.copy(alpha = 0.16f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                                Text(
                                    text = if (updateAvailable) strings.updateNowLabel else strings.checkNowButton,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                            }
                        }
                    }
                }
            }
        } else {
            when (activeCategory!!) {
                SettingsCategory.APPEARANCE -> {
                    // 1. Multi-Color Theme Mixer (Full-Spectrum Palette + Mix Multiple Colors Together)
                    item {
                        SettingsSectionCard(title = strings.colorMixerTitle) {
                            Text(
                                text = strings.colorMixerDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            // Live Blended Gradient Preview Bar
                            val mixedBrush = remember(prefs.customThemeColors) {
                                ThemeColorMixer.buildAccentBrush(
                                    argbs = prefs.customThemeColors,
                                    fallbackPrimary = NeonViolet,
                                    fallbackSecondary = CyberCyan
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(mixedBrush)
                                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (prefs.customThemeColors.isEmpty()) {
                                            "Active Preset: ${prefs.themePreset.displayName}"
                                        } else {
                                            "Mixed ${prefs.customThemeColors.size} color(s) active"
                                        },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.5.sp
                                    )
                                    if (prefs.customThemeColors.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color.Black.copy(alpha = 0.45f),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { onCustomThemeColorsChange(emptyList()) }
                                                .testTag("settings_clear_color_mix")
                                        ) {
                                            Text(
                                                text = strings.resetMixLabel,
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // All 20 Palette Swatches (Multi-select toggle)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FULL_THEME_COLOR_PALETTE.forEach { swatch ->
                                    val isSelected = swatch.argb in prefs.customThemeColors
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(swatch.color)
                                            .border(
                                                width = if (isSelected) 3.dp else 1.dp,
                                                color = if (isSelected) Color.White else Color.White.copy(alpha = 0.25f),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                val current = prefs.customThemeColors.toMutableList()
                                                if (isSelected) {
                                                    current.remove(swatch.argb)
                                                } else {
                                                    if (current.size >= 4) current.removeAt(0)
                                                    current.add(swatch.argb)
                                                }
                                                onCustomThemeColorsChange(current)
                                            }
                                            .testTag("theme_mix_swatch_${swatch.name.lowercase(Locale.US).replace(' ', '_')}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = swatch.name,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Gallery Photo Theme Background (Zero-Permission Android Photo Picker)
                    item {
                        SettingsSectionCard(title = strings.galleryThemeTitle) {
                            Text(
                                text = strings.galleryThemeDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onPickGalleryThemeBg,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_pick_gallery_theme")
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (prefs.galleryThemeBgPath.isNullOrBlank()) strings.pickFromGalleryLabel else strings.changePhotoLabel,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                                if (!prefs.galleryThemeBgPath.isNullOrBlank()) {
                                    OutlinedButton(
                                        onClick = onClearGalleryThemeBg,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                                        modifier = Modifier.testTag("settings_clear_gallery_theme")
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = strings.removeLabel, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(strings.removeLabel, fontSize = 12.sp)
                                    }
                                }
                            }
                            if (!prefs.galleryThemeBgPath.isNullOrBlank()) {
                                SliderSettingRow(
                                    label = strings.bgDimOverlayLabel,
                                    valueLabel = "${(prefs.galleryThemeBgDimAlpha * 100).toInt()}%",
                                    value = prefs.galleryThemeBgDimAlpha,
                                    range = 0.25f..0.88f,
                                    onValueChange = onGalleryThemeBgDimChange
                                )
                            }
                        }
                    }

                    // 3. Dark Mode & Signature Cinema Presets
                    item {
                        SettingsSectionCard(title = strings.darkModePresetsTitle) {
                            SettingsSwitchRow(
                                title = strings.darkThemeLabel,
                                checked = prefs.darkTheme,
                                onCheckedChange = onDarkThemeChange,
                                testTag = "settings_dark_theme"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            AppThemePreset.entries.forEach { preset ->
                                val selected = prefs.customThemeColors.isEmpty() && prefs.themePreset == preset
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) preset.previewPrimary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) preset.previewPrimary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            onCustomThemeColorsChange(emptyList())
                                            onThemePresetChange(preset)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(preset.previewPrimary)
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(preset.previewSecondary)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(preset.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (selected) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = preset.previewPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.LANGUAGE -> {
                    item {
                        SettingsSectionCard(title = "${strings.languageLabel} (${AppLanguage.entries.size} Languages)") {
                            Text(
                                text = "Choose from 32 most widely spoken world languages across MS Player.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = languageSearchQuery,
                                onValueChange = { languageSearchQuery = it },
                                singleLine = true,
                                placeholder = { Text("Search language (e.g., Bangla, Hindi, Arabic...)") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (languageSearchQuery.isNotBlank()) {
                                        IconButton(onClick = { languageSearchQuery = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Clear")
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_language_search")
                            )
                            val filteredLanguages = remember(languageSearchQuery) {
                                val q = languageSearchQuery.trim().lowercase(Locale.US)
                                if (q.isBlank()) AppLanguage.entries else AppLanguage.entries.filter {
                                    it.displayName.lowercase(Locale.US).contains(q) ||
                                        it.englishName.lowercase(Locale.US).contains(q) ||
                                        it.code.lowercase(Locale.US).contains(q)
                                }
                            }
                            filteredLanguages.forEach { lang ->
                                val selected = prefs.language == lang
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) NeonViolet.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) CyberCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onLanguageChange(lang) }
                                        .testTag("settings_lang_${lang.code}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = lang.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) CyberCyan else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (lang.displayName != lang.englishName) {
                                                Text(
                                                    text = lang.englishName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (selected) {
                                            Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = CyberCyan)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.PLAYER -> {
                    item {
                        SettingsSectionCard(title = strings.playbackSection) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(text = strings.defaultSpeedLabel, style = MaterialTheme.typography.titleSmall)
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SPEED_PRESETS.forEach { speed ->
                                        FilterChip(
                                            selected = kotlin.math.abs(prefs.defaultPlaybackSpeed - speed) < 0.01f,
                                            onClick = { onDefaultSpeedChange(speed) },
                                            label = { Text(String.format(Locale.US, "%.2gx", speed)) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = NeonViolet.copy(alpha = 0.28f),
                                                selectedLabelColor = CyberCyan
                                            )
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.backgroundPlayLabel,
                                checked = prefs.backgroundPlaybackEnabled,
                                onCheckedChange = onBackgroundPlayChange,
                                testTag = "settings_background_play"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.autoPipLabel,
                                checked = prefs.autoPipEnabled,
                                onCheckedChange = onAutoPipChange,
                                testTag = "settings_auto_pip"
                            )
                        }
                    }
                    item {
                        SettingsSectionCard(title = strings.gesturesSection) {
                            SettingsSwitchRow(
                                title = strings.pinchZoomTitle,
                                subtitle = strings.pinchZoomDesc,
                                checked = prefs.gesturePinchZoomEnabled,
                                onCheckedChange = onPinchZoomGestureChange,
                                testTag = "settings_gesture_pinch_zoom"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.holdSpeedTitle,
                                subtitle = strings.holdSpeedDesc,
                                checked = prefs.gestureTwoFingerSpeedEnabled,
                                onCheckedChange = onTwoFingerSpeedGestureChange,
                                testTag = "settings_gesture_two_finger_speed"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.swipeSeekTitle,
                                subtitle = strings.swipeSeekDesc,
                                checked = prefs.gestureSwipeSeekEnabled,
                                onCheckedChange = onSwipeSeekGestureChange,
                                testTag = "settings_gesture_swipe_seek"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.doubleTapPlayPauseTitle,
                                subtitle = strings.doubleTapPlayPauseDesc,
                                checked = prefs.gestureDoubleTapPlayPauseEnabled,
                                onCheckedChange = onDoubleTapPlayPauseChange,
                                testTag = "settings_gesture_double_tap_play_pause"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.brightnessGestureLabel,
                                subtitle = strings.brightnessGestureDesc,
                                checked = prefs.gestureBrightnessEnabled,
                                onCheckedChange = onBrightnessGestureChange,
                                testTag = "settings_gesture_brightness"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.volumeGestureLabel,
                                subtitle = strings.volumeGestureDesc,
                                checked = prefs.gestureVolumeEnabled,
                                onCheckedChange = onVolumeGestureChange,
                                testTag = "settings_gesture_volume"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(text = strings.doubleTapSeekLabel, style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SEEK_SECONDS_OPTIONS.forEach { sec ->
                                        FilterChip(
                                            selected = prefs.doubleTapSeekSeconds == sec,
                                            onClick = { onDoubleTapSeekChange(sec) },
                                            label = { Text("${sec}s") },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = NeonViolet.copy(alpha = 0.28f),
                                                selectedLabelColor = CyberCyan
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.SUBTITLE_STYLE -> {
                    item {
                        SettingsSectionCard(title = strings.subtitlePrefsSection) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF0A0A14))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(
                                            start = 12.dp,
                                            end = 12.dp,
                                            bottom = (prefs.subtitleBottomPaddingDp * 0.25f).coerceIn(6f, 32f).dp
                                        )
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = prefs.subtitleBgOpacity))
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = strings.subtitlePreviewSample,
                                        fontFamily = BengaliFontFamily,
                                        fontSize = prefs.subtitleFontSizeSp.sp,
                                        color = Color(prefs.subtitleTextColorArgb),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            SliderSettingRow(
                                label = strings.fontSizeLabel,
                                valueLabel = "${prefs.subtitleFontSizeSp.toInt()} sp",
                                value = prefs.subtitleFontSizeSp,
                                range = 14f..34f,
                                onValueChange = onSubtitleFontSizeChange
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(text = strings.textColorLabel, style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SUBTITLE_COLOR_SWATCHES.forEach { (argb, name) ->
                                        val selected = prefs.subtitleTextColorArgb == argb
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(Color(argb))
                                                .border(
                                                    width = if (selected) 3.dp else 1.dp,
                                                    color = if (selected) NeonViolet else MaterialTheme.colorScheme.outline,
                                                    shape = CircleShape
                                                )
                                                .clickable { onSubtitleTextColorChange(argb) }
                                                .testTag("sub_color_$name")
                                        )
                                    }
                                }
                            }

                            SliderSettingRow(
                                label = strings.bgOpacityLabel,
                                valueLabel = "${(prefs.subtitleBgOpacity * 100).toInt()}%",
                                value = prefs.subtitleBgOpacity,
                                range = 0f..1f,
                                onValueChange = onSubtitleBgOpacityChange
                            )

                            SliderSettingRow(
                                label = strings.bottomPositionLabel,
                                valueLabel = "${prefs.subtitleBottomPaddingDp.toInt()} dp",
                                value = prefs.subtitleBottomPaddingDp,
                                range = 12f..120f,
                                onValueChange = onSubtitleBottomPaddingChange
                            )
                        }
                    }
                    item {
                        SettingsSectionCard(title = "${strings.aiSubtitleTitle} — Default Language (${AiSubtitleLanguage.entries.size} Languages)") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Translates any video or external subtitle into 59+ world languages.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val currentAiLang = AiSubtitleLanguage.fromCode(prefs.aiSubtitleLanguageCode)
                            var aiLangQuery by remember { mutableStateOf("") }
                            var showAllAiLangs by remember { mutableStateOf(false) }

                            OutlinedTextField(
                                value = aiLangQuery,
                                onValueChange = { aiLangQuery = it },
                                singleLine = true,
                                placeholder = {
                                    Text("Search any language (Bangla, Hindi, Japanese, Korean, Arabic...)", fontSize = 12.sp)
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Search, contentDescription = "Search language", modifier = Modifier.size(18.dp))
                                },
                                trailingIcon = {
                                    if (aiLangQuery.isNotEmpty()) {
                                        IconButton(onClick = { aiLangQuery = "" }) {
                                            Icon(Icons.Filled.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_ai_sub_lang_search")
                            )

                            val visibleAiLangs = remember(aiLangQuery, showAllAiLangs, currentAiLang) {
                                val q = aiLangQuery.trim()
                                when {
                                    q.isNotEmpty() -> AiSubtitleLanguage.entries.filter { it.matchesQuery(q) }
                                    showAllAiLangs -> AiSubtitleLanguage.entries
                                    else -> buildList {
                                        if (!currentAiLang.isPopular) add(currentAiLang)
                                        addAll(AiSubtitleLanguage.popularEntries)
                                    }
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                visibleAiLangs.forEach { lang ->
                                    FilterChip(
                                        selected = currentAiLang == lang,
                                        onClick = { onAiSubtitleLanguageChange(lang) },
                                        label = { Text(lang.displayLabel, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = NeonViolet.copy(alpha = 0.3f),
                                            selectedLabelColor = CyberCyan
                                        ),
                                        modifier = Modifier.testTag("settings_ai_sub_lang_${lang.code}")
                                    )
                                }
                                if (aiLangQuery.isBlank()) {
                                    FilterChip(
                                        selected = showAllAiLangs,
                                        onClick = { showAllAiLangs = !showAllAiLangs },
                                        label = {
                                            Text(
                                                text = if (showAllAiLangs) "Show Popular" else "+ All ${AiSubtitleLanguage.entries.size} Languages",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = CyberCyan
                                            )
                                        },
                                        modifier = Modifier.testTag("settings_ai_sub_lang_toggle_all")
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsCategory.SECURITY_VAULT -> {
                    item {
                        SettingsSectionCard(title = strings.privateLockPrivacyTitle) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.Shield, contentDescription = null, tint = ElectricPurple, modifier = Modifier.size(24.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.vaultTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = strings.vaultEncryptionDesc,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = onOpenVault,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                    modifier = Modifier.testTag("settings_open_vault")
                                ) {
                                    Text(strings.openAction, fontSize = 12.sp)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsSwitchRow(
                                title = strings.privateModeLabel,
                                subtitle = strings.privateModeDesc,
                                checked = prefs.privateModeNoHistory,
                                onCheckedChange = onPrivateModeChange,
                                testTag = "settings_private_mode"
                            )
                        }
                    }
                }

                SettingsCategory.SLEEP_GUARD -> {
                    item {
                        SettingsSectionCard(title = strings.sleepGuardTitle) {
                            Text(
                                text = if (sleepGuardState.isEnabled) {
                                    "Active (${SleepGuardTimeFormatter.formatHms(sleepGuardState.activeRemainingMs)}) • Auto-pause every ${sleepGuardState.intervalMinutes} min"
                                } else {
                                    strings.sleepGuardSubtitle
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (sleepGuardState.isEnabled) SyncEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onOpenSleepGuard,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_open_sleep_guard")
                            ) {
                                Icon(Icons.Filled.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (sleepGuardState.isEnabled) strings.manageSleepGuardButton else strings.configureSleepGuardButton)
                            }
                        }
                    }
                }

                SettingsCategory.STORAGE_PERMISSIONS -> {
                    item {
                        val videoGranted = LocalVideoScanner.hasVideoStoragePermission(context)
                        val audioGranted = LocalMusicScanner.hasAudioPermission(context)
                        val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        val wifiDirectPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Manifest.permission.NEARBY_WIFI_DEVICES
                        } else {
                            Manifest.permission.ACCESS_FINE_LOCATION
                        }
                        val wifiDirectGranted = ContextCompat.checkSelfPermission(context, wifiDirectPerm) == PackageManager.PERMISSION_GRANTED
                        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                        } else true

                        SettingsSectionCard(title = strings.permissionStatusTitle) {
                            PermissionStatusRow(strings.permVideoStorage, videoGranted, strings.grantedLabel, strings.notGrantedLabel)
                            PermissionStatusRow(strings.permMusicAudio, audioGranted, strings.grantedLabel, strings.notGrantedLabel)
                            PermissionStatusRow(strings.permCameraQr, cameraGranted, strings.grantedLabel, strings.notGrantedLabel)
                            PermissionStatusRow(strings.permWifiNearby, wifiDirectGranted, strings.grantedLabel, strings.notGrantedLabel)
                            PermissionStatusRow(strings.permBluetooth, btGranted, strings.grantedLabel, strings.notGrantedLabel)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Button(
                                onClick = {
                                    runCatching {
                                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        }
                                        context.startActivity(intent)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(strings.manageAppPermissionsButton)
                            }
                        }
                    }
                    item {
                        SettingsSectionCard(title = strings.libraryDataCacheTitle) {
                            OutlinedButton(
                                onClick = onClearHistory,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertCrimson),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_clear_history")
                            ) {
                                Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(strings.clearHistoryLabel)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    granted: Boolean,
    grantedText: String,
    notGrantedText: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = if (granted) grantedText else notGrantedText,
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) SyncEmerald else Color(0xFFF59E0B),
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = CyberCyan,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = NeonViolet
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = valueLabel,
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
                color = CyberCyan
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = CyberCyan,
                activeTrackColor = NeonViolet
            )
        )
    }
}
