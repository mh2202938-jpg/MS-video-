package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.i18n.AppLanguage
import com.example.music.AudioPlayerTheme
import com.example.music.VideoDisplayMode
import com.example.ui.theme.AppThemePreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.msPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ms_player_prefs"
)

data class UserPreferences(
    val darkTheme: Boolean = true,
    val themePreset: AppThemePreset = AppThemePreset.OBSIDIAN_VIOLET,
    val customThemeColors: List<Long> = emptyList(),
    val galleryThemeBgPath: String? = null,
    val galleryThemeBgDimAlpha: Float = 0.62f,
    val aiSubtitleLanguageCode: String = "bn",
    val language: AppLanguage = AppLanguage.ENGLISH,
    val defaultPlaybackSpeed: Float = 1.0f,
    val subtitleFontSizeSp: Float = 20f,
    val subtitleTextColorArgb: Long = 0xFFFFFFFFL,
    val subtitleBgOpacity: Float = 0.72f,
    val subtitleBottomPaddingDp: Float = 36f,
    val gestureBrightnessEnabled: Boolean = true,
    val gestureVolumeEnabled: Boolean = true,
    val gesturePinchZoomEnabled: Boolean = true,
    val gestureTwoFingerSpeedEnabled: Boolean = true,
    val gestureSwipeSeekEnabled: Boolean = true,
    val gestureDoubleTapPlayPauseEnabled: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
    val backgroundPlaybackEnabled: Boolean = false,
    val autoPipEnabled: Boolean = true,
    val privateModeNoHistory: Boolean = false,
    val speechLanguageTag: String = "bn-BD",
    val speechPreferOffline: Boolean = false,
    val hasCompletedPermissionIntro: Boolean = false,
    val hasRequestedMediaPermissions: Boolean = false,
    val mediaPermissionDenialCount: Int = 0,
    val hasSeenPlayerTutorial: Boolean = false,
    val hasLoadedPrefs: Boolean = false,
    val audioPlayerTheme: AudioPlayerTheme = AudioPlayerTheme.SPINNING_VINYL,
    val videoDisplayMode: VideoDisplayMode = VideoDisplayMode.LIST,
    val videoSortOptionCode: String = "RECENT",
    val videoHomeTab: Int = 0,
    val streamingQualityCapName: String = "AUTO"
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val CUSTOM_THEME_COLORS = stringPreferencesKey("custom_theme_colors")
        val GALLERY_THEME_BG_PATH = stringPreferencesKey("gallery_theme_bg_path")
        val GALLERY_THEME_BG_DIM = floatPreferencesKey("gallery_theme_bg_dim")
        val AI_SUBTITLE_LANG = stringPreferencesKey("ai_subtitle_lang")
        val LANGUAGE = stringPreferencesKey("app_language")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val SUB_FONT_SIZE = floatPreferencesKey("sub_font_size")
        val SUB_TEXT_COLOR = longPreferencesKey("sub_text_color")
        val SUB_BG_OPACITY = floatPreferencesKey("sub_bg_opacity")
        val SUB_BOTTOM_PADDING = floatPreferencesKey("sub_bottom_padding")
        val GESTURE_BRIGHTNESS = booleanPreferencesKey("gesture_brightness")
        val GESTURE_VOLUME = booleanPreferencesKey("gesture_volume")
        val GESTURE_PINCH_ZOOM = booleanPreferencesKey("gesture_pinch_zoom")
        val GESTURE_TWO_FINGER_SPEED = booleanPreferencesKey("gesture_two_finger_speed")
        val GESTURE_SWIPE_SEEK = booleanPreferencesKey("gesture_swipe_seek")
        val GESTURE_DOUBLE_TAP_PLAY_PAUSE = booleanPreferencesKey("gesture_double_tap_play_pause")
        val DOUBLE_TAP_SEEK = intPreferencesKey("double_tap_seek")
        val BACKGROUND_PLAY = booleanPreferencesKey("background_play")
        val AUTO_PIP = booleanPreferencesKey("auto_pip")
        val PRIVATE_MODE = booleanPreferencesKey("private_mode")
        val SPEECH_LANG = stringPreferencesKey("speech_lang")
        val SPEECH_OFFLINE = booleanPreferencesKey("speech_offline")
        val PERMISSION_INTRO_DONE = booleanPreferencesKey("permission_intro_done")
        val MEDIA_PERMS_REQUESTED = booleanPreferencesKey("media_perms_requested")
        val MEDIA_PERMS_DENIAL_COUNT = intPreferencesKey("media_perms_denial_count")
        val PLAYER_TUTORIAL_SEEN = booleanPreferencesKey("player_tutorial_seen")
        val AUDIO_PLAYER_THEME = stringPreferencesKey("audio_player_theme")
        val VIDEO_DISPLAY_MODE = stringPreferencesKey("video_display_mode")
        val VIDEO_SORT_OPTION = stringPreferencesKey("video_sort_option")
        val VIDEO_HOME_TAB = intPreferencesKey("video_home_tab")
        val STREAMING_QUALITY_CAP = stringPreferencesKey("streaming_quality_cap")
    }

    private val syncPrefs by lazy {
        context.applicationContext.getSharedPreferences("ms_player_sync_flags", Context.MODE_PRIVATE)
    }

    fun hasSeenPlayerTutorialSync(): Boolean =
        syncPrefs.getBoolean("player_tutorial_seen", false)

    fun getSavedVideoSortOptionCodeSync(): String =
        syncPrefs.getString("video_sort_option", "RECENT") ?: "RECENT"

    fun saveVideoSortOptionSync(code: String) {
        syncPrefs.edit().putString("video_sort_option", code).apply()
    }

    fun getSavedVideoDisplayModeSync(): VideoDisplayMode =
        VideoDisplayMode.fromCode(syncPrefs.getString("video_display_mode", null))

    fun saveVideoDisplayModeSync(mode: VideoDisplayMode) {
        syncPrefs.edit().putString("video_display_mode", mode.code).apply()
    }

    fun getSavedVideoHomeTabSync(): Int =
        syncPrefs.getInt("video_home_tab", 0).coerceIn(0, 3)

    fun saveVideoHomeTabSync(tab: Int) {
        syncPrefs.edit().putInt("video_home_tab", tab.coerceIn(0, 3)).apply()
    }

    fun initialPreferencesSnapshot(): UserPreferences {
        val savedDark = syncPrefs.getBoolean("dark_theme", true)
        val presetCode = syncPrefs.getString("theme_preset", null)
        val preset = if (presetCode != null) {
            AppThemePreset.fromCode(presetCode)
        } else {
            if (savedDark) AppThemePreset.OBSIDIAN_VIOLET else AppThemePreset.DAYLIGHT_CLEAN
        }
        val lang = AppLanguage.fromCode(syncPrefs.getString("app_language", AppLanguage.ENGLISH.code) ?: AppLanguage.ENGLISH.code)
        return UserPreferences(
            darkTheme = preset.isDark,
            themePreset = preset,
            language = lang,
            hasSeenPlayerTutorial = hasSeenPlayerTutorialSync(),
            videoDisplayMode = getSavedVideoDisplayModeSync(),
            videoSortOptionCode = getSavedVideoSortOptionCodeSync(),
            videoHomeTab = getSavedVideoHomeTabSync()
        )
    }

    val preferencesFlow: Flow<UserPreferences> = context.msPreferencesDataStore.data.map { prefs ->
        val langCode = prefs[Keys.LANGUAGE] ?: syncPrefs.getString("app_language", null) ?: AppLanguage.ENGLISH.code
        val lang = AppLanguage.fromCode(langCode)
        val savedDark = prefs[Keys.DARK_THEME] ?: syncPrefs.getBoolean("dark_theme", true)
        val presetCode = prefs[Keys.THEME_PRESET] ?: syncPrefs.getString("theme_preset", null)
        val preset = if (presetCode != null) {
            AppThemePreset.fromCode(presetCode)
        } else {
            if (savedDark) AppThemePreset.OBSIDIAN_VIOLET else AppThemePreset.DAYLIGHT_CLEAN
        }
        val mixedColors = prefs[Keys.CUSTOM_THEME_COLORS]
            .orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .take(3)
        UserPreferences(
            darkTheme = if (mixedColors.isNotEmpty()) savedDark else preset.isDark,
            themePreset = preset,
            customThemeColors = mixedColors,
            galleryThemeBgPath = prefs[Keys.GALLERY_THEME_BG_PATH]?.takeIf { it.isNotBlank() },
            galleryThemeBgDimAlpha = (prefs[Keys.GALLERY_THEME_BG_DIM] ?: 0.62f).coerceIn(0.2f, 0.9f),
            aiSubtitleLanguageCode = prefs[Keys.AI_SUBTITLE_LANG] ?: "bn",
            language = lang,
            defaultPlaybackSpeed = (prefs[Keys.DEFAULT_SPEED] ?: 1.0f).coerceIn(0.25f, 4.0f),
            subtitleFontSizeSp = (prefs[Keys.SUB_FONT_SIZE] ?: 20f).coerceIn(14f, 36f),
            subtitleTextColorArgb = prefs[Keys.SUB_TEXT_COLOR] ?: 0xFFFFFFFFL,
            subtitleBgOpacity = (prefs[Keys.SUB_BG_OPACITY] ?: 0.72f).coerceIn(0f, 1f),
            subtitleBottomPaddingDp = (prefs[Keys.SUB_BOTTOM_PADDING] ?: 36f).coerceIn(8f, 140f),
            gestureBrightnessEnabled = prefs[Keys.GESTURE_BRIGHTNESS] ?: true,
            gestureVolumeEnabled = prefs[Keys.GESTURE_VOLUME] ?: true,
            gesturePinchZoomEnabled = prefs[Keys.GESTURE_PINCH_ZOOM] ?: true,
            gestureTwoFingerSpeedEnabled = prefs[Keys.GESTURE_TWO_FINGER_SPEED] ?: true,
            gestureSwipeSeekEnabled = prefs[Keys.GESTURE_SWIPE_SEEK] ?: true,
            gestureDoubleTapPlayPauseEnabled = prefs[Keys.GESTURE_DOUBLE_TAP_PLAY_PAUSE] ?: true,
            doubleTapSeekSeconds = (prefs[Keys.DOUBLE_TAP_SEEK] ?: 10).coerceIn(5, 30),
            backgroundPlaybackEnabled = prefs[Keys.BACKGROUND_PLAY] ?: false,
            autoPipEnabled = prefs[Keys.AUTO_PIP] ?: true,
            privateModeNoHistory = prefs[Keys.PRIVATE_MODE] ?: false,
            speechLanguageTag = prefs[Keys.SPEECH_LANG] ?: "bn-BD",
            speechPreferOffline = prefs[Keys.SPEECH_OFFLINE] ?: false,
            hasCompletedPermissionIntro = prefs[Keys.PERMISSION_INTRO_DONE] ?: false,
            hasRequestedMediaPermissions = prefs[Keys.MEDIA_PERMS_REQUESTED] ?: false,
            mediaPermissionDenialCount = (prefs[Keys.MEDIA_PERMS_DENIAL_COUNT] ?: 0).coerceAtLeast(0),
            hasSeenPlayerTutorial = (prefs[Keys.PLAYER_TUTORIAL_SEEN] ?: false) || hasSeenPlayerTutorialSync(),
            hasLoadedPrefs = true,
            audioPlayerTheme = AudioPlayerTheme.fromCode(prefs[Keys.AUDIO_PLAYER_THEME]),
            videoDisplayMode = VideoDisplayMode.fromCode(
                prefs[Keys.VIDEO_DISPLAY_MODE] ?: syncPrefs.getString("video_display_mode", null)
            ),
            videoSortOptionCode = prefs[Keys.VIDEO_SORT_OPTION] ?: getSavedVideoSortOptionCodeSync(),
            videoHomeTab = (prefs[Keys.VIDEO_HOME_TAB] ?: getSavedVideoHomeTabSync()).coerceIn(0, 3),
            streamingQualityCapName = prefs[Keys.STREAMING_QUALITY_CAP]
                ?: syncPrefs.getString("streaming_quality_cap", "AUTO")
                ?: "AUTO"
        )
    }

    data class RestoredSessionSnapshot(
        val route: String,
        val playbackUri: String?,
        val playbackTitle: String,
        val playbackFolder: String,
        val playbackSizeBytes: Long,
        val playbackMimeType: String,
        val playbackIsOnline: Boolean,
        val playbackReferer: String?,
        val playbackPositionMs: Long,
        val playbackAudioOnly: Boolean
    )

    fun saveLastSafeRouteSync(route: String) {
        if (route == "vault") return
        syncPrefs.edit().putString("session_last_route", route).apply()
    }

    fun getLastSafeRouteSync(): String? =
        syncPrefs.getString("session_last_route", null)?.takeIf { it.isNotBlank() && it != "vault" }

    fun saveActivePlaybackSessionSync(
        uri: String,
        title: String,
        folderName: String,
        sizeBytes: Long,
        mimeType: String,
        isOnline: Boolean,
        customReferer: String?,
        positionMs: Long,
        isAudioOnly: Boolean,
        isVault: Boolean
    ) {
        if (isVault || uri.startsWith("msvault://")) return
        syncPrefs.edit()
            .putString("session_pb_uri", uri)
            .putString("session_pb_title", title)
            .putString("session_pb_folder", folderName)
            .putLong("session_pb_size", sizeBytes)
            .putString("session_pb_mime", mimeType)
            .putBoolean("session_pb_online", isOnline)
            .putString("session_pb_referer", customReferer ?: "")
            .putLong("session_pb_pos", positionMs.coerceAtLeast(0L))
            .putBoolean("session_pb_audio_only", isAudioOnly)
            .apply()
    }

    fun clearActivePlaybackSessionSync() {
        syncPrefs.edit()
            .remove("session_pb_uri")
            .remove("session_pb_pos")
            .apply()
    }

    fun getRestoredSessionSnapshotSync(): RestoredSessionSnapshot? {
        val route = getLastSafeRouteSync() ?: return null
        val pbUri = syncPrefs.getString("session_pb_uri", null)?.takeIf { it.isNotBlank() }
        return RestoredSessionSnapshot(
            route = route,
            playbackUri = pbUri,
            playbackTitle = syncPrefs.getString("session_pb_title", "") ?: "",
            playbackFolder = syncPrefs.getString("session_pb_folder", "") ?: "",
            playbackSizeBytes = syncPrefs.getLong("session_pb_size", 0L),
            playbackMimeType = syncPrefs.getString("session_pb_mime", "video/mp4") ?: "video/mp4",
            playbackIsOnline = syncPrefs.getBoolean("session_pb_online", false),
            playbackReferer = syncPrefs.getString("session_pb_referer", null)?.takeIf { it.isNotBlank() },
            playbackPositionMs = syncPrefs.getLong("session_pb_pos", 0L),
            playbackAudioOnly = syncPrefs.getBoolean("session_pb_audio_only", false)
        )
    }

    fun getSavedStreamingQualityCapNameSync(): String =
        syncPrefs.getString("streaming_quality_cap", "AUTO") ?: "AUTO"

    suspend fun setDarkTheme(enabled: Boolean) {
        syncPrefs.edit().putBoolean("dark_theme", enabled).apply()
        context.msPreferencesDataStore.edit {
            it[Keys.DARK_THEME] = enabled
            if (it[Keys.CUSTOM_THEME_COLORS].isNullOrBlank()) {
                val presetCode = if (enabled) {
                    AppThemePreset.OBSIDIAN_VIOLET.code
                } else {
                    AppThemePreset.DAYLIGHT_CLEAN.code
                }
                it[Keys.THEME_PRESET] = presetCode
                syncPrefs.edit().putString("theme_preset", presetCode).apply()
            }
        }
    }

    suspend fun setThemePreset(preset: AppThemePreset) {
        syncPrefs.edit()
            .putString("theme_preset", preset.code)
            .putBoolean("dark_theme", preset.isDark)
            .apply()
        context.msPreferencesDataStore.edit {
            it[Keys.THEME_PRESET] = preset.code
            it[Keys.DARK_THEME] = preset.isDark
            it[Keys.CUSTOM_THEME_COLORS] = ""
        }
    }

    suspend fun setCustomThemeColors(colorArgbs: List<Long>) {
        val clean = colorArgbs.distinct().take(3)
        context.msPreferencesDataStore.edit {
            it[Keys.CUSTOM_THEME_COLORS] = clean.joinToString(",")
        }
    }

    suspend fun setGalleryThemeBgPath(path: String?) {
        context.msPreferencesDataStore.edit {
            it[Keys.GALLERY_THEME_BG_PATH] = path.orEmpty()
        }
    }

    suspend fun setGalleryThemeBgDimAlpha(alpha: Float) {
        context.msPreferencesDataStore.edit {
            it[Keys.GALLERY_THEME_BG_DIM] = alpha.coerceIn(0.2f, 0.9f)
        }
    }

    suspend fun setAiSubtitleLanguageCode(code: String) {
        context.msPreferencesDataStore.edit {
            it[Keys.AI_SUBTITLE_LANG] = code
        }
    }

    suspend fun setLanguage(language: AppLanguage) {
        syncPrefs.edit().putString("app_language", language.code).apply()
        context.msPreferencesDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setDefaultSpeed(speed: Float) {
        context.msPreferencesDataStore.edit { it[Keys.DEFAULT_SPEED] = speed.coerceIn(0.25f, 4.0f) }
    }

    suspend fun setSubtitleFontSize(sizeSp: Float) {
        context.msPreferencesDataStore.edit { it[Keys.SUB_FONT_SIZE] = sizeSp.coerceIn(14f, 36f) }
    }

    suspend fun setSubtitleTextColor(argb: Long) {
        context.msPreferencesDataStore.edit { it[Keys.SUB_TEXT_COLOR] = argb }
    }

    suspend fun setSubtitleBgOpacity(opacity: Float) {
        context.msPreferencesDataStore.edit { it[Keys.SUB_BG_OPACITY] = opacity.coerceIn(0f, 1f) }
    }

    suspend fun setSubtitleBottomPadding(dp: Float) {
        context.msPreferencesDataStore.edit { it[Keys.SUB_BOTTOM_PADDING] = dp.coerceIn(8f, 140f) }
    }

    suspend fun setBrightnessGesture(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.GESTURE_BRIGHTNESS] = enabled }
    }

    suspend fun setVolumeGesture(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.GESTURE_VOLUME] = enabled }
    }

    suspend fun setPinchZoomGesture(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.GESTURE_PINCH_ZOOM] = enabled }
    }

    suspend fun setTwoFingerSpeedGesture(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.GESTURE_TWO_FINGER_SPEED] = enabled }
    }

    suspend fun setSwipeSeekGesture(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.GESTURE_SWIPE_SEEK] = enabled }
    }

    suspend fun setDoubleTapPlayPauseGesture(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.GESTURE_DOUBLE_TAP_PLAY_PAUSE] = enabled }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        context.msPreferencesDataStore.edit { it[Keys.DOUBLE_TAP_SEEK] = seconds.coerceIn(5, 30) }
    }

    suspend fun setBackgroundPlayback(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.BACKGROUND_PLAY] = enabled }
    }

    suspend fun setAutoPip(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.AUTO_PIP] = enabled }
    }

    suspend fun setPrivateMode(enabled: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.PRIVATE_MODE] = enabled }
    }

    suspend fun setSpeechLanguageTag(tag: String) {
        context.msPreferencesDataStore.edit { it[Keys.SPEECH_LANG] = tag }
    }

    suspend fun setSpeechPreferOffline(preferOffline: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.SPEECH_OFFLINE] = preferOffline }
    }

    suspend fun setPermissionIntroCompleted(completed: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.PERMISSION_INTRO_DONE] = completed }
    }

    suspend fun setMediaPermissionsRequested(requested: Boolean) {
        context.msPreferencesDataStore.edit { it[Keys.MEDIA_PERMS_REQUESTED] = requested }
    }

    suspend fun incrementMediaPermissionDenialCount() {
        context.msPreferencesDataStore.edit { prefs ->
            val current = prefs[Keys.MEDIA_PERMS_DENIAL_COUNT] ?: 0
            prefs[Keys.MEDIA_PERMS_DENIAL_COUNT] = (current + 1).coerceAtMost(10)
            prefs[Keys.MEDIA_PERMS_REQUESTED] = true
        }
    }

    suspend fun resetMediaPermissionDenialCount() {
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.MEDIA_PERMS_DENIAL_COUNT] = 0
        }
    }

    suspend fun setPlayerTutorialSeen(seen: Boolean) {
        syncPrefs.edit().putBoolean("player_tutorial_seen", seen).apply()
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.PLAYER_TUTORIAL_SEEN] = seen
        }
    }

    suspend fun setAudioPlayerTheme(theme: AudioPlayerTheme) {
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.AUDIO_PLAYER_THEME] = theme.code
        }
    }

    suspend fun setVideoDisplayMode(mode: VideoDisplayMode) {
        saveVideoDisplayModeSync(mode)
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.VIDEO_DISPLAY_MODE] = mode.code
        }
    }

    suspend fun setVideoSortOption(code: String) {
        saveVideoSortOptionSync(code)
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.VIDEO_SORT_OPTION] = code
        }
    }

    suspend fun setVideoHomeTab(tab: Int) {
        saveVideoHomeTabSync(tab)
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.VIDEO_HOME_TAB] = tab.coerceIn(0, 3)
        }
    }

    suspend fun setStreamingQualityCapName(name: String) {
        syncPrefs.edit().putString("streaming_quality_cap", name).apply()
        context.msPreferencesDataStore.edit { prefs ->
            prefs[Keys.STREAMING_QUALITY_CAP] = name
        }
    }
}
