package com.example.notice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import com.example.update.delta.DeltaPatchEntry
import com.example.update.delta.SmartUpdateManifest
import com.example.update.delta.UpdatePublishStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

enum class NoticeType(val wireValue: String, val displayLabel: String) {
    ANNOUNCEMENT("announcement", "Normal Announcement"),
    IMPORTANT("important", "Important Notice"),
    UPDATE("update", "Update Notice");

    companion object {
        fun fromWire(raw: String?): NoticeType {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "important", "warning", "alert", "urgent" -> IMPORTANT
                "update", "release", "upgrade" -> UPDATE
                else -> ANNOUNCEMENT
            }
        }
    }
}

enum class NoticeRepeatMode(val wireValue: String, val displayLabel: String) {
    FIXED("fixed", "Fixed Count"),
    UNLIMITED("unlimited", "Unlimited"),
    UNTIL_ACKNOWLEDGED("until_acknowledged", "Until Acknowledged");

    companion object {
        fun fromWire(raw: String?): NoticeRepeatMode? {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "fixed", "count" -> FIXED
                "unlimited", "forever", "always" -> UNLIMITED
                "until_acknowledged", "until_ack", "acknowledge" -> UNTIL_ACKNOWLEDGED
                else -> null
            }
        }
    }
}

data class RemoteAppNotice(
    val noticeId: String,
    val enabled: Boolean,
    val title: String,
    val message: String,
    val type: String = "announcement",
    val publishedAt: String? = null,
    val buttonText: String = "OK",
    val latestVersion: String? = null,
    val versionCode: Int? = null,
    val downloadUrl: String? = null,
    val repeatMode: NoticeRepeatMode = NoticeRepeatMode.FIXED,
    val maxRepeatCount: Int = 3,
    val repeatIntervalMinutes: Long = 24L * 60L,
    val acknowledgeButtonText: String = "Acknowledge",
    val publishStatus: UpdatePublishStatus = UpdatePublishStatus.PUBLISHED,
    val fullApkSha256: String? = null,
    val fullApkSizeBytes: Long? = null,
    val signingCertSha256: String? = null,
    val deltaPatches: List<DeltaPatchEntry> = emptyList(),
    val deltaTargetSizeBytes: Long? = null
) {
    val resolvedType: NoticeType
        get() = NoticeType.fromWire(type)

    val hasDownloadUpdate: Boolean
        get() = !downloadUrl.isNullOrBlank() &&
            NoticeApkUpdateDownloader.validateApkDownloadUrl(downloadUrl) == null

    val requiresExplicitAcknowledge: Boolean
        get() = repeatMode == NoticeRepeatMode.UNTIL_ACKNOWLEDGED || resolvedType == NoticeType.IMPORTANT

    fun toSmartUpdateManifest(): SmartUpdateManifest? {
        val url = downloadUrl?.trim().orEmpty()
        val vCode = versionCode ?: 0
        if (url.isEmpty() || vCode <= 0) return null
        return SmartUpdateManifest(
            updateId = noticeId,
            packageId = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            targetVersionCode = vCode,
            targetVersionName = latestVersion?.ifBlank { "$vCode.0" } ?: "$vCode.0",
            publishStatus = publishStatus,
            releaseNotes = message,
            publishedAt = publishedAt ?: SmartUpdateManifest.todayIsoTimestamp(),
            fullApkUrl = url,
            fullApkSha256 = fullApkSha256.orEmpty(),
            fullApkSizeBytes = fullApkSizeBytes ?: 0L,
            signingCertSha256 = signingCertSha256.orEmpty(),
            targetApkSha256 = fullApkSha256.orEmpty(),
            patches = deltaPatches
        )
    }
}

data class NoticeLocalRecord(
    val noticeId: String,
    val shownCount: Int = 0,
    val lastShownAtMs: Long = 0L,
    val acknowledged: Boolean = false,
    val completed: Boolean = false,
    val firstSeenAtMs: Long = 0L,
    val fromLegacySeenIds: Boolean = false
)

data class AppNoticeState(
    val pendingNotice: RemoteAppNotice? = null,
    val latestRemoteNotice: RemoteAppNotice? = null,
    val isFetching: Boolean = false,
    val lastCheckedAtMs: Long = 0L,
    val lastError: String? = null,
    val drafts: List<RemoteAppNotice> = emptyList(),
    val testModeEnabled: Boolean = true,
    val settingsUpdateCheckMessage: String? = null,
    val settingsUpdateAvailable: Boolean = false,
    val isCheckingSettingsUpdate: Boolean = false
)

/**
 * Advanced, zero-backend Notice System for MS Player backed by Google Drive `notice.json`.
 *
 * Capabilities:
 * - Preserves existing Google Drive JSON feed (`1-J1-fNaUKp3-M_DVa3I1ybzjGVHZj_l6`).
 * - Supports optional APK update fields (`latestVersion`, `versionCode`, `downloadUrl`, `buttonText`).
 * - Supports Notice Types (`announcement`, `important`, `update`) with smart defaults and admin overrides.
 * - Supports Repeat Count (1, 2, 3, 5, 10, Unlimited, Until Acknowledged) & Repeat Interval (1h..3d + Custom).
 * - Separates X/Back temporary dismissal (keeps repeating per schedule) from Acknowledge (stops repeating).
 * - Automatically stops update notices once installed `BuildConfig.VERSION_CODE >= notice.versionCode`.
 * - Persists per-noticeId state locally in SharedPreferences across app restarts with zero duplicate popups.
 */
class AppNoticeManager(
    context: Context,
    private val feedUrl: String = DEFAULT_NOTICE_FEED_URL
) {
    companion object {
        private const val TAG = "AppNoticeManager"
        const val DEFAULT_NOTICE_FILE_ID = "1-J1-fNaUKp3-M_DVa3I1ybzjGVHZj_l6"
        const val DEFAULT_NOTICE_FEED_URL =
            "https://drive.google.com/uc?export=download&id=$DEFAULT_NOTICE_FILE_ID"
        const val DEFAULT_NOTICE_DRIVE_VIEW_URL =
            "https://drive.google.com/file/d/$DEFAULT_NOTICE_FILE_ID/view"

        private const val PREFS_NAME = "ms_player_notice_prefs"
        private const val KEY_SEEN_NOTICE_IDS = "seen_notice_ids" // legacy migration support
        private const val KEY_NOTICE_RECORDS_JSON = "notice_records_v2_json"
        private const val KEY_ADMIN_DRAFTS_JSON = "admin_notice_drafts_json"
        private const val KEY_TEST_MODE_ENABLED = "notice_test_mode_enabled"
        private const val MAX_STORED_RECORDS = 100
        private const val MAX_RESPONSE_BYTES = 256 * 1024 // 256 KB safety cap
        private const val FOREGROUND_COOLDOWN_MS = 10_000L
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val USER_AGENT = "MS-Player-Notice/${BuildConfig.VERSION_NAME} (Android)"

        private val GDRIVE_FILE_D_REGEX = Regex(
            "https?://drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        private val GDRIVE_QUERY_ID_REGEX = Regex(
            "[?&]id=([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        private val BARE_DRIVE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{20,64}$")

        fun normalizeGoogleDriveFeedUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            if (BARE_DRIVE_ID_REGEX.matches(trimmed)) {
                return "https://drive.google.com/uc?export=download&id=$trimmed"
            }
            val withScheme = if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
                "https://$trimmed"
            } else {
                trimmed
            }
            GDRIVE_FILE_D_REGEX.find(withScheme)?.let { match ->
                return "https://drive.google.com/uc?export=download&id=${match.groupValues[1]}"
            }
            if (withScheme.contains("drive.google.com", ignoreCase = true)) {
                GDRIVE_QUERY_ID_REGEX.find(withScheme)?.let { match ->
                    return "https://drive.google.com/uc?export=download&id=${match.groupValues[1]}"
                }
            }
            return withScheme
        }

        /**
         * Safely parses both legacy simple `notice.json` and advanced repeat/update `notice.json`.
         */
        fun parseNoticeJson(rawJson: String): RemoteAppNotice? {
            return runCatching {
                val cleaned = rawJson.removePrefix("\uFEFF").trim()
                if (cleaned.isEmpty() || !cleaned.startsWith("{")) return null

                val obj = JSONObject(cleaned)
                val noticeId = obj.optString("noticeId", "").trim()
                val title = obj.optString("title", "").trim()
                val message = obj.optString("message", "").trim()
                if (noticeId.isEmpty() || title.isEmpty() || message.isEmpty()) return null

                val enabled = obj.optBoolean("enabled", false)
                val typeRaw = obj.optString("type", "announcement").trim().ifEmpty { "announcement" }
                val resolvedType = NoticeType.fromWire(typeRaw)
                val publishedAt = obj.optString("publishedAt", "").trim().takeIf { it.isNotEmpty() }

                val latestVersion = obj.optString("latestVersion", "").trim().takeIf { it.isNotEmpty() }
                val versionCode = if (obj.has("versionCode") && !obj.isNull("versionCode")) {
                    obj.optInt("versionCode", -1).takeIf { it > 0 }
                } else {
                    null
                }
                val downloadUrl = obj.optString("downloadUrl", "").trim().takeIf { it.isNotEmpty() }

                val defaultButton = if (!downloadUrl.isNullOrBlank()) "Download Update" else "OK"
                val buttonText = obj.optString("buttonText", "").trim().ifEmpty { defaultButton }
                val ackButtonText = obj.optString("acknowledgeButtonText", "").trim().ifEmpty { "Acknowledge" }

                // Determine repeat mode with smart type defaults when omitted
                val parsedRepeatMode = NoticeRepeatMode.fromWire(obj.optString("repeatMode", ""))
                val hasExplicitMaxRepeat = obj.has("maxRepeatCount") || obj.has("repeatCount")
                val rawRepeatCount = when {
                    obj.has("maxRepeatCount") && !obj.isNull("maxRepeatCount") -> obj.optInt("maxRepeatCount", -99)
                    obj.has("repeatCount") && !obj.isNull("repeatCount") -> obj.optInt("repeatCount", -99)
                    else -> -99
                }

                val repeatMode = when {
                    parsedRepeatMode != null -> parsedRepeatMode
                    rawRepeatCount == -1 -> NoticeRepeatMode.UNLIMITED
                    resolvedType == NoticeType.IMPORTANT && !hasExplicitMaxRepeat -> NoticeRepeatMode.UNTIL_ACKNOWLEDGED
                    else -> NoticeRepeatMode.FIXED
                }

                val maxRepeatCount = when {
                    repeatMode != NoticeRepeatMode.FIXED -> -1
                    rawRepeatCount > 0 -> rawRepeatCount
                    resolvedType == NoticeType.UPDATE -> 5
                    else -> 3 // Normal Announcement default: max 3 times (once/day for 3 days)
                }

                val repeatIntervalMinutes = when {
                    obj.has("repeatIntervalMinutes") && !obj.isNull("repeatIntervalMinutes") ->
                        obj.optLong("repeatIntervalMinutes", 24L * 60L).coerceAtLeast(0L)
                    obj.has("repeatIntervalHours") && !obj.isNull("repeatIntervalHours") ->
                        (obj.optDouble("repeatIntervalHours", 24.0) * 60.0).toLong().coerceAtLeast(0L)
                    else -> 24L * 60L // Default: 24 hours (1 bar per day)
                }

                val publishStatus = if (obj.has("publishStatus") && !obj.isNull("publishStatus")) {
                    UpdatePublishStatus.fromWire(obj.optString("publishStatus", "published"))
                } else {
                    UpdatePublishStatus.PUBLISHED
                }
                val fullApkSha256 = obj.optString("fullApkSha256", "").trim().lowercase(Locale.US).takeIf { it.isNotEmpty() }
                val fullApkSizeBytes = if (obj.has("fullApkSizeBytes") && !obj.isNull("fullApkSizeBytes")) {
                    obj.optLong("fullApkSizeBytes", 0L).takeIf { it > 0L }
                } else null
                val signingCertSha256 = obj.optString("signingCertSha256", "").trim().lowercase(Locale.US).takeIf { it.isNotEmpty() }
                val deltaTargetSizeBytes = if (obj.has("deltaTargetSizeBytes") && !obj.isNull("deltaTargetSizeBytes")) {
                    obj.optLong("deltaTargetSizeBytes", 0L).takeIf { it > 0L }
                } else null
                val deltaPatches = buildList {
                    val arr = obj.optJSONArray("patches")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { DeltaPatchEntry.fromJsonObject(it) }?.let { add(it) }
                        }
                    }
                }

                RemoteAppNotice(
                    noticeId = noticeId,
                    enabled = enabled,
                    title = title,
                    message = message,
                    type = typeRaw,
                    publishedAt = publishedAt,
                    buttonText = buttonText,
                    latestVersion = latestVersion,
                    versionCode = versionCode,
                    downloadUrl = downloadUrl,
                    repeatMode = repeatMode,
                    maxRepeatCount = maxRepeatCount,
                    repeatIntervalMinutes = repeatIntervalMinutes,
                    acknowledgeButtonText = ackButtonText,
                    publishStatus = publishStatus,
                    fullApkSha256 = fullApkSha256,
                    fullApkSizeBytes = fullApkSizeBytes,
                    signingCertSha256 = signingCertSha256,
                    deltaPatches = deltaPatches,
                    deltaTargetSizeBytes = deltaTargetSizeBytes
                )
            }.getOrNull()
        }

        /**
         * Serializes a [RemoteAppNotice] into clean, formatted `notice.json` ready to paste/upload to Google Drive.
         */
        fun toNoticeJson(notice: RemoteAppNotice): String {
            val obj = JSONObject().apply {
                put("noticeId", notice.noticeId.trim())
                put("enabled", notice.enabled && notice.publishStatus == UpdatePublishStatus.PUBLISHED)
                put("publishStatus", notice.publishStatus.wireValue)
                put("title", notice.title.trim())
                put("message", notice.message.trim())
                put("type", notice.type.trim().ifEmpty { NoticeType.ANNOUNCEMENT.wireValue })
                put("publishedAt", notice.publishedAt ?: todayIsoDate())
                put("buttonText", notice.buttonText.trim().ifEmpty {
                    if (notice.hasDownloadUpdate) "Download Update" else "OK"
                })
                put("repeatMode", notice.repeatMode.wireValue)
                if (notice.repeatMode == NoticeRepeatMode.FIXED) {
                    put("maxRepeatCount", notice.maxRepeatCount.coerceAtLeast(1))
                } else {
                    put("maxRepeatCount", -1)
                }
                put("repeatIntervalMinutes", notice.repeatIntervalMinutes.coerceAtLeast(0L))
                put("repeatIntervalHours", notice.repeatIntervalMinutes.coerceAtLeast(0L) / 60.0)
                if (notice.requiresExplicitAcknowledge) {
                    put("acknowledgeButtonText", notice.acknowledgeButtonText.ifBlank { "Acknowledge" })
                }
                if (!notice.latestVersion.isNullOrBlank()) {
                    put("latestVersion", notice.latestVersion.trim())
                }
                if (notice.versionCode != null && notice.versionCode > 0) {
                    put("versionCode", notice.versionCode)
                }
                if (!notice.downloadUrl.isNullOrBlank()) {
                    put("downloadUrl", notice.downloadUrl.trim())
                }
                if (!notice.fullApkSha256.isNullOrBlank()) {
                    put("fullApkSha256", notice.fullApkSha256.trim().lowercase(Locale.US))
                }
                if (notice.fullApkSizeBytes != null && notice.fullApkSizeBytes > 0L) {
                    put("fullApkSizeBytes", notice.fullApkSizeBytes)
                }
                if (!notice.signingCertSha256.isNullOrBlank()) {
                    put("signingCertSha256", notice.signingCertSha256.trim().lowercase(Locale.US))
                }
                if (notice.deltaTargetSizeBytes != null && notice.deltaTargetSizeBytes > 0L) {
                    put("deltaTargetSizeBytes", notice.deltaTargetSizeBytes)
                }
                if (notice.deltaPatches.isNotEmpty()) {
                    put("patches", JSONArray().apply { notice.deltaPatches.forEach { put(it.toJsonObject()) } })
                }
            }
            return obj.toString(2)
        }

        /**
         * Backward-compatible overload preserved for existing tests.
         */
        fun shouldShowNotice(notice: RemoteAppNotice, seenIds: Set<String>): Boolean {
            return notice.enabled &&
                notice.noticeId.isNotBlank() &&
                notice.noticeId !in seenIds
        }

        /**
         * Pure scheduling & repeat evaluation engine for advanced notices.
         */
        fun shouldShowNotice(
            notice: RemoteAppNotice,
            record: NoticeLocalRecord?,
            nowMs: Long,
            installedVersionCode: Int = BuildConfig.VERSION_CODE,
            testModeEnabled: Boolean = false
        ): Boolean {
            if (!notice.enabled || notice.noticeId.isBlank()) return false
            if (notice.publishStatus != UpdatePublishStatus.PUBLISHED) return false

            // Update notice auto-stop: once installed app reaches required versionCode, stop permanently.
            val reqVersion = notice.versionCode
            if ((notice.resolvedType == NoticeType.UPDATE || notice.hasDownloadUpdate) &&
                reqVersion != null && reqVersion > 0 &&
                installedVersionCode >= reqVersion
            ) {
                return false
            }

            // Test Mode with repeatMode = "unlimited": always eligible per launch/foreground
            // regardless of legacy seen_notice_ids, prior dismissals, or interval timers.
            if (testModeEnabled && notice.repeatMode == NoticeRepeatMode.UNLIMITED) {
                return true
            }

            if (record == null) return true

            // In Test Mode, legacy seen_notice_ids must never block notices.
            if (testModeEnabled && record.fromLegacySeenIds) return true

            if (record.completed || record.acknowledged) return false

            when (notice.repeatMode) {
                NoticeRepeatMode.FIXED -> {
                    val limit = notice.maxRepeatCount.coerceAtLeast(1)
                    if (record.shownCount >= limit) return false
                }
                NoticeRepeatMode.UNLIMITED, NoticeRepeatMode.UNTIL_ACKNOWLEDGED -> {
                    // Continues repeating until acknowledged, disabled remotely, or update version reached.
                }
            }

            if (record.lastShownAtMs > 0L) {
                val effectiveIntervalMinutes = if (testModeEnabled) {
                    notice.repeatIntervalMinutes.coerceAtLeast(0L)
                } else {
                    notice.repeatIntervalMinutes.coerceAtLeast(1L)
                }
                val intervalMs = effectiveIntervalMinutes * 60_000L
                if (intervalMs > 0L) {
                    val elapsed = nowMs - record.lastShownAtMs
                    if (elapsed < intervalMs) {
                        return false
                    }
                }
            }
            return true
        }

        fun todayIsoDate(): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetchInFlight = AtomicBoolean(false)
    private val sessionLock = Any()
    private val handledInCurrentSession = mutableSetOf<String>()
    private var wasBackgrounded: Boolean = false

    private val _state = MutableStateFlow(
        AppNoticeState(
            drafts = loadAdminDrafts(),
            testModeEnabled = prefs.getBoolean(KEY_TEST_MODE_ENABLED, true)
        )
    )
    val state: StateFlow<AppNoticeState> = _state.asStateFlow()

    init {
        migrateLegacySeenIdsIfNeeded()
    }

    fun isTestModeEnabled(): Boolean = _state.value.testModeEnabled

    fun setTestModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TEST_MODE_ENABLED, enabled).apply()
        if (enabled) {
            synchronized(sessionLock) {
                handledInCurrentSession.clear()
            }
        }
        _state.update { it.copy(testModeEnabled = enabled) }
    }

    fun resetAllLocalTracking() {
        synchronized(sessionLock) {
            handledInCurrentSession.clear()
        }
        prefs.edit()
            .remove(KEY_NOTICE_RECORDS_JSON)
            .remove(KEY_SEEN_NOTICE_IDS)
            .apply()
        _state.update { it.copy(pendingNotice = null) }
    }

    /**
     * Marks that the host Activity moved to background (not a configuration change/rotation).
     */
    fun onHostStop(isChangingConfigurations: Boolean) {
        if (!isChangingConfigurations) {
            synchronized(sessionLock) {
                wasBackgrounded = true
            }
        }
    }

    /**
     * When returning from background to foreground, starts a fresh foreground notice session
     * so eligible notices (e.g. Test Mode unlimited) can show once for this foreground visit.
     */
    fun onHostStart(installedVersionCode: Int = BuildConfig.VERSION_CODE) {
        val returningFromBackground = synchronized(sessionLock) {
            val wasBg = wasBackgrounded
            if (wasBg) {
                wasBackgrounded = false
                handledInCurrentSession.clear()
            }
            wasBg
        }
        if (returningFromBackground) {
            checkForNotice(force = true, installedVersionCode = installedVersionCode)
        }
    }

    /**
     * Fetches and parses the Google Drive notice JSON asynchronously.
     * Safe to invoke on app open and on every `ON_RESUME` foreground transition.
     */
    fun checkForNotice(
        force: Boolean = false,
        installedVersionCode: Int = BuildConfig.VERSION_CODE
    ) {
        val now = System.currentTimeMillis()
        if (!force && (now - _state.value.lastCheckedAtMs) < FOREGROUND_COOLDOWN_MS) {
            return
        }
        if (!fetchInFlight.compareAndSet(false, true)) return

        val endpoint = normalizeGoogleDriveFeedUrl(feedUrl)
        if (endpoint.isBlank()) {
            fetchInFlight.set(false)
            return
        }

        scope.launch {
            try {
                _state.update { it.copy(isFetching = true, lastError = null) }
                val rawBody = fetchJsonSafely(endpoint)
                if (rawBody.isNullOrBlank()) {
                    _state.update {
                        it.copy(
                            isFetching = false,
                            lastCheckedAtMs = System.currentTimeMillis(),
                            lastError = "Unable to reach notice feed"
                        )
                    }
                    return@launch
                }

                val parsed = parseNoticeJson(rawBody)
                if (parsed == null) {
                    Log.w(TAG, "Notice feed returned non-JSON or incomplete payload; ignoring safely.")
                    _state.update {
                        it.copy(
                            isFetching = false,
                            lastCheckedAtMs = System.currentTimeMillis(),
                            lastError = "Invalid notice format"
                        )
                    }
                    return@launch
                }

                applyEvaluatedRemoteNotice(
                    parsed = parsed,
                    nowMs = System.currentTimeMillis(),
                    installedVersionCode = installedVersionCode,
                    respectSessionLock = true
                )
            } catch (e: Exception) {
                Log.w(TAG, "Notice check failed gracefully: ${e.message}")
                _state.update {
                    it.copy(
                        isFetching = false,
                        lastCheckedAtMs = System.currentTimeMillis(),
                        lastError = e.localizedMessage
                    )
                }
            } finally {
                fetchInFlight.set(false)
            }
        }
    }

    /**
     * Settings -> Check for Updates handler.
     * Strictly tied to the published Update Notice from Google Drive (zero separate update.json feed):
     * - If an enabled, PUBLISHED update notice newer than [installedVersionCode] exists, surfaces it immediately.
     * - Otherwise updates state cleanly so Settings tells the user no update is available.
     */
    fun checkForUpdateNoticeOnDemand(
        installedVersionCode: Int = BuildConfig.VERSION_CODE,
        onComplete: (hasUpdate: Boolean, message: String) -> Unit = { _, _ -> }
    ) {
        val endpoint = normalizeGoogleDriveFeedUrl(feedUrl)
        if (endpoint.isBlank()) {
            val msg = "No updates available right now."
            _state.update {
                it.copy(
                    isCheckingSettingsUpdate = false,
                    settingsUpdateAvailable = false,
                    settingsUpdateCheckMessage = msg
                )
            }
            onComplete(false, msg)
            return
        }

        scope.launch {
            _state.update {
                it.copy(
                    isCheckingSettingsUpdate = true,
                    settingsUpdateCheckMessage = null
                )
            }
            val rawBody = fetchJsonSafely(endpoint)
            val parsed = rawBody?.let { parseNoticeJson(it) }
            val result = evaluateUpdateNoticeAvailability(parsed, installedVersionCode)
            val hasUpdate = result.first
            val message = result.second

            if (hasUpdate && parsed != null) {
                synchronized(sessionLock) {
                    handledInCurrentSession.remove(parsed.noticeId)
                }
                _state.update {
                    it.copy(
                        pendingNotice = parsed,
                        latestRemoteNotice = parsed,
                        isCheckingSettingsUpdate = false,
                        settingsUpdateAvailable = true,
                        settingsUpdateCheckMessage = message,
                        lastCheckedAtMs = System.currentTimeMillis()
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        latestRemoteNotice = parsed ?: it.latestRemoteNotice,
                        isCheckingSettingsUpdate = false,
                        settingsUpdateAvailable = false,
                        settingsUpdateCheckMessage = message,
                        lastCheckedAtMs = System.currentTimeMillis()
                    )
                }
            }
            onComplete(hasUpdate, message)
        }
    }

    fun evaluateUpdateNoticeAvailability(
        parsed: RemoteAppNotice?,
        installedVersionCode: Int = BuildConfig.VERSION_CODE
    ): Pair<Boolean, String> {
        if (parsed == null ||
            !parsed.enabled ||
            parsed.publishStatus != UpdatePublishStatus.PUBLISHED ||
            (parsed.resolvedType != NoticeType.UPDATE && !parsed.hasDownloadUpdate)
        ) {
            return false to "No updates available right now."
        }
        val reqVersion = parsed.versionCode
        if (reqVersion != null && reqVersion > 0 && reqVersion <= installedVersionCode) {
            return false to "You are already on the latest MS Player v${BuildConfig.VERSION_NAME}."
        }
        val label = parsed.latestVersion?.takeIf { it.isNotBlank() } ?: reqVersion?.toString() ?: "New"
        return true to "Update available: v$label"
    }

    /**
     * Evaluates a parsed [RemoteAppNotice] against local persistence and updates [state].
     * Exposed internally for deterministic testing as well as live remote fetch.
     */
    fun applyEvaluatedRemoteNotice(
        parsed: RemoteAppNotice,
        nowMs: Long = System.currentTimeMillis(),
        installedVersionCode: Int = BuildConfig.VERSION_CODE,
        respectSessionLock: Boolean = false
    ) {
        val records = readRecordsMap().toMutableMap()
        val existingRecord = records[parsed.noticeId]

        // Auto-mark completed if update notice versionCode is already satisfied on this device
        val reqVersion = parsed.versionCode
        if ((parsed.resolvedType == NoticeType.UPDATE || parsed.hasDownloadUpdate) &&
            reqVersion != null && reqVersion > 0 &&
            installedVersionCode >= reqVersion
        ) {
            val completedRecord = (existingRecord ?: NoticeLocalRecord(parsed.noticeId, firstSeenAtMs = nowMs))
                .copy(completed = true)
            records[parsed.noticeId] = completedRecord
            saveRecordsMap(records)
        }

        val currentPending = _state.value.pendingNotice
        val latestRecord = records[parsed.noticeId]
        val testMode = _state.value.testModeEnabled
        val alreadyHandledInSession = respectSessionLock && synchronized(sessionLock) {
            parsed.noticeId in handledInCurrentSession
        }

        val nextPending = when {
            // Prevent duplicate popup if same noticeId is already on screen and still enabled
            currentPending != null && currentPending.noticeId == parsed.noticeId && parsed.enabled -> parsed
            alreadyHandledInSession -> null
            shouldShowNotice(parsed, latestRecord, nowMs, installedVersionCode, testMode) -> parsed
            currentPending != null && currentPending.noticeId == parsed.noticeId && !parsed.enabled -> null
            else -> null
        }

        _state.update {
            it.copy(
                pendingNotice = nextPending,
                latestRemoteNotice = parsed,
                isFetching = false,
                lastCheckedAtMs = nowMs,
                lastError = null
            )
        }
    }

    /**
     * Triggered when user closes notice via **X** button, **OK**, or **Back** button (temporary dismiss).
     * - Marks handled in current launch/foreground session so it does not re-pop unnecessarily.
     * - Increments `shownCount` and stamps `lastShownAtMs`.
     * - Does **NOT** set `acknowledged = true`, so repeat rules continue cleanly on next eligible run.
     */
    fun dismissNoticeTemporarily(noticeId: String, nowMs: Long = System.currentTimeMillis()) {
        val cleanId = noticeId.trim()
        if (cleanId.isNotEmpty()) {
            synchronized(sessionLock) {
                handledInCurrentSession.add(cleanId)
            }
            val records = readRecordsMap().toMutableMap()
            val cur = records[cleanId] ?: NoticeLocalRecord(noticeId = cleanId, firstSeenAtMs = nowMs)
            records[cleanId] = cur.copy(
                shownCount = cur.shownCount + 1,
                lastShownAtMs = nowMs,
                firstSeenAtMs = if (cur.firstSeenAtMs > 0L) cur.firstSeenAtMs else nowMs,
                fromLegacySeenIds = false
            )
            saveRecordsMap(records)
        }
        _state.update { state ->
            if (state.pendingNotice?.noticeId == cleanId || cleanId.isEmpty()) {
                state.copy(pendingNotice = null)
            } else {
                state
            }
        }
    }

    /**
     * Triggered when user explicitly taps **Acknowledge** (or completes a non-repeating notice).
     * Permanently stops the notice for this `noticeId`.
     */
    fun acknowledgeNotice(noticeId: String, nowMs: Long = System.currentTimeMillis()) {
        val cleanId = noticeId.trim()
        if (cleanId.isNotEmpty()) {
            synchronized(sessionLock) {
                handledInCurrentSession.add(cleanId)
            }
            val records = readRecordsMap().toMutableMap()
            val cur = records[cleanId] ?: NoticeLocalRecord(noticeId = cleanId, firstSeenAtMs = nowMs)
            records[cleanId] = cur.copy(
                shownCount = cur.shownCount + 1,
                lastShownAtMs = nowMs,
                acknowledged = true,
                completed = true,
                firstSeenAtMs = if (cur.firstSeenAtMs > 0L) cur.firstSeenAtMs else nowMs,
                fromLegacySeenIds = false
            )
            saveRecordsMap(records)
        }
        _state.update { state ->
            if (state.pendingNotice?.noticeId == cleanId || cleanId.isEmpty()) {
                state.copy(pendingNotice = null)
            } else {
                state
            }
        }
    }

    /**
     * Legacy helper kept compatible with earlier callers: delegates to [dismissNoticeTemporarily].
     */
    fun markNoticeDismissed(noticeId: String) {
        dismissNoticeTemporarily(noticeId)
    }

    fun getLocalRecord(noticeId: String): NoticeLocalRecord? {
        return readRecordsMap()[noticeId.trim()]
    }

    fun resetLocalTrackingForNotice(noticeId: String) {
        val cleanId = noticeId.trim()
        if (cleanId.isEmpty()) return
        val records = readRecordsMap().toMutableMap()
        records.remove(cleanId)
        saveRecordsMap(records)
    }

    // --- Admin Notice Drafts & Publishing Helpers (Local Storage + JSON Export for Google Drive) ---

    fun saveAdminDraft(notice: RemoteAppNotice): Result<RemoteAppNotice> {
        val cleanId = notice.noticeId.trim()
        if (cleanId.isEmpty()) return Result.failure(IllegalArgumentException("Notice ID is required."))
        if (notice.title.trim().isEmpty()) return Result.failure(IllegalArgumentException("Notice Title is required."))
        if (notice.message.trim().isEmpty()) return Result.failure(IllegalArgumentException("Notice Message is required."))
        if (!notice.downloadUrl.isNullOrBlank()) {
            val urlErr = NoticeApkUpdateDownloader.validateApkDownloadUrl(notice.downloadUrl)
            if (urlErr != null) return Result.failure(IllegalArgumentException(urlErr))
        }

        val normalized = notice.copy(
            noticeId = cleanId,
            title = notice.title.trim(),
            message = notice.message.trim(),
            publishedAt = notice.publishedAt?.trim().takeIf { !it.isNullOrEmpty() } ?: todayIsoDate(),
            buttonText = notice.buttonText.trim().ifEmpty {
                if (!notice.downloadUrl.isNullOrBlank()) "Download Update" else "OK"
            },
            latestVersion = notice.latestVersion?.trim()?.takeIf { it.isNotEmpty() },
            downloadUrl = notice.downloadUrl?.trim()?.takeIf { it.isNotEmpty() }
        )

        val list = _state.value.drafts.toMutableList()
        val idx = list.indexOfFirst { it.noticeId == normalized.noticeId }
        if (idx >= 0) {
            list[idx] = normalized
        } else {
            list.add(0, normalized)
        }
        saveAdminDrafts(list)
        _state.update { it.copy(drafts = list) }
        return Result.success(normalized)
    }

    fun toggleAdminDraftEnabled(noticeId: String) {
        val list = _state.value.drafts.map {
            if (it.noticeId == noticeId) it.copy(enabled = !it.enabled) else it
        }
        saveAdminDrafts(list)
        _state.update { it.copy(drafts = list) }
    }

    fun deleteAdminDraft(noticeId: String) {
        val list = _state.value.drafts.filterNot { it.noticeId == noticeId }
        saveAdminDrafts(list)
        _state.update { it.copy(drafts = list) }
    }

    fun copyNoticeJsonToClipboard(notice: RemoteAppNotice): Boolean {
        return runCatching {
            val json = toNoticeJson(notice)
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("notice.json", json))
            true
        }.getOrDefault(false)
    }

    fun openGoogleDriveNoticeFile(): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DEFAULT_NOTICE_DRIVE_VIEW_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun migrateLegacySeenIdsIfNeeded() {
        val legacy = prefs.getStringSet(KEY_SEEN_NOTICE_IDS, null) ?: return
        if (legacy.isEmpty()) {
            prefs.edit().remove(KEY_SEEN_NOTICE_IDS).apply()
            return
        }
        val existing = readRecordsMap().toMutableMap()
        val now = System.currentTimeMillis()
        var changed = false
        legacy.forEach { id ->
            if (id.isNotBlank() && id !in existing) {
                existing[id] = NoticeLocalRecord(
                    noticeId = id,
                    shownCount = 1,
                    lastShownAtMs = now,
                    acknowledged = true,
                    completed = true,
                    firstSeenAtMs = now,
                    fromLegacySeenIds = true
                )
                changed = true
            }
        }
        if (changed) {
            saveRecordsMap(existing)
        }
        prefs.edit().remove(KEY_SEEN_NOTICE_IDS).apply()
    }

    private fun readRecordsMap(): Map<String, NoticeLocalRecord> {
        val raw = prefs.getString(KEY_NOTICE_RECORDS_JSON, null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("noticeId", "").trim()
                    if (id.isEmpty()) continue
                    put(
                        id,
                        NoticeLocalRecord(
                            noticeId = id,
                            shownCount = obj.optInt("shownCount", 0),
                            lastShownAtMs = obj.optLong("lastShownAtMs", 0L),
                            acknowledged = obj.optBoolean("acknowledged", false),
                            completed = obj.optBoolean("completed", false),
                            firstSeenAtMs = obj.optLong("firstSeenAtMs", 0L),
                            fromLegacySeenIds = obj.optBoolean("fromLegacySeenIds", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveRecordsMap(map: Map<String, NoticeLocalRecord>) {
        val trimmed = if (map.size > MAX_STORED_RECORDS) {
            map.values.sortedByDescending { maxOf(it.lastShownAtMs, it.firstSeenAtMs) }.take(MAX_STORED_RECORDS)
        } else {
            map.values.toList()
        }
        val arr = JSONArray()
        trimmed.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("noticeId", rec.noticeId)
                    put("shownCount", rec.shownCount)
                    put("lastShownAtMs", rec.lastShownAtMs)
                    put("acknowledged", rec.acknowledged)
                    put("completed", rec.completed)
                    put("firstSeenAtMs", rec.firstSeenAtMs)
                    put("fromLegacySeenIds", rec.fromLegacySeenIds)
                }
            )
        }
        prefs.edit().putString(KEY_NOTICE_RECORDS_JSON, arr.toString()).apply()
    }

    private fun saveAdminDrafts(list: List<RemoteAppNotice>) {
        val arr = JSONArray()
        list.forEach { notice ->
            arr.put(JSONObject(toNoticeJson(notice)))
        }
        prefs.edit().putString(KEY_ADMIN_DRAFTS_JSON, arr.toString()).apply()
    }

    private fun loadAdminDrafts(): List<RemoteAppNotice> {
        val raw = prefs.getString(KEY_ADMIN_DRAFTS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseNoticeJson(obj.toString())?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchJsonSafely(urlString: String): String? {
        var current = urlString
        var redirects = 0
        while (redirects <= 6) {
            var conn: HttpURLConnection? = null
            try {
                val parsedUrl = URL(current)
                conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json, text/plain, */*")
                    setRequestProperty("Cache-Control", "no-cache, no-store")
                    setRequestProperty("Pragma", "no-cache")
                }

                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val location = conn.getHeaderField("Location") ?: return null
                    current = URL(parsedUrl, location).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    Log.w(TAG, "Google Drive notice HTTP error: $code")
                    return null
                }

                val contentType = conn.contentType.orEmpty().lowercase()
                if (contentType.contains("text/html")) {
                    Log.w(TAG, "Google Drive returned HTML instead of JSON (check public Viewer sharing).")
                    return null
                }

                val bytesOut = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var totalRead = 0
                conn.inputStream.use { input ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        totalRead += count
                        if (totalRead > MAX_RESPONSE_BYTES) {
                            Log.w(TAG, "Notice JSON exceeded ${MAX_RESPONSE_BYTES}B safety limit.")
                            return null
                        }
                        bytesOut.write(buffer, 0, count)
                    }
                }
                val text = bytesOut.toString(Charsets.UTF_8.name())
                val trimmed = text.removePrefix("\uFEFF").trim()
                if (trimmed.startsWith("<", ignoreCase = true)) {
                    return null
                }
                return trimmed
            } catch (e: Exception) {
                Log.w(TAG, "Notice download failed gracefully: ${e.message}")
                return null
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return null
    }
}
