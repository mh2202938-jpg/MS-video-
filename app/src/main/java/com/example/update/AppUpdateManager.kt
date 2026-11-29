package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class RemoteUpdateManifest(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val shareUrl: String? = null,
    val forceUpdate: Boolean = false,
    val publishedAt: String? = null
)

data class AppUpdateState(
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val manifestUrl: String = "",
    val isChecking: Boolean = false,
    val updateAvailable: Boolean = false,
    val remoteManifest: RemoteUpdateManifest? = null,
    val dismissPromptForSession: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val lastCheckedAtMs: Long = 0L
)

/**
 * Policy-Compliant Live In-App Update Engine for MS Player.
 *
 * How Developer MD Maruf Hasan controls live updates for all running users:
 * 1. Host a free `update.json` file (on GitHub Raw, Firebase Hosting, Google Drive, or any HTTPS host)
 *    OR simply publish releases on a public GitHub repository (`https://github.com/OWNER/REPO`).
 * 2. Whenever a new version is published (higher `latestVersionCode` or `latestVersionName`),
 *    every user running MS Player is automatically notified inside the app with release notes
 *    and an "Update Now" button that opens the verified download page in their system browser.
 * 3. Optional `shareUrl` inside `update.json` (or the GitHub release URL) automatically syncs into
 *    MS Player's Share App link so everyone's share link stays live and working!
 *
 * Google Play System Integrity Compliant:
 * - Zero Dynamic Code Loading (never downloads or executes external APK/DEX/SO files inside the app).
 * - Always opens the official download/release page via standard system browser (`Intent.ACTION_VIEW`).
 */
class AppUpdateManager(
    context: Context,
    private val onSyncLiveShareLink: (String) -> Unit = {}
) {
    companion object {
        private const val PREFS_NAME = "ms_player_live_update_prefs"
        private const val KEY_MANIFEST_URL = "live_update_manifest_url"
        private const val USER_AGENT = "MS-Player-Updater/${BuildConfig.VERSION_NAME} (Android)"

        private val GITHUB_REPO_REGEX = Regex(
            "^https?://(?:www\\.)?github\\.com/([a-zA-Z0-9_.-]+)/([a-zA-Z0-9_.-]+)(?:/releases(?:/latest)?)?/?$",
            RegexOption.IGNORE_CASE
        )
        private val GDRIVE_FILE_REGEX = Regex(
            "https?://drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )

        /**
         * Normalizes a GitHub repo link, GitHub Releases link, or Google Drive share link
         * into a direct JSON endpoint URL that MS Player can fetch live.
         */
        fun normalizeManifestEndpoint(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            val withScheme = if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
                "https://$trimmed"
            } else {
                trimmed
            }

            // GitHub repository URL -> GitHub Releases Latest API automatically!
            GITHUB_REPO_REGEX.find(withScheme)?.let { match ->
                val owner = match.groupValues[1]
                val repo = match.groupValues[2].removeSuffix(".git")
                return "https://api.github.com/repos/$owner/$repo/releases/latest"
            }

            // Google Drive share link for update.json -> direct raw download link
            GDRIVE_FILE_REGEX.find(withScheme)?.let { match ->
                val fileId = match.groupValues[1]
                return "https://drive.google.com/uc?export=download&id=$fileId"
            }

            return withScheme
        }

        /**
         * Parses EITHER:
         * 1. Simple MS Player `update.json`:
         *    { "latestVersionCode": 7, "latestVersionName": "2.5", "releaseNotes": "...", "downloadUrl": "...", "shareUrl": "...", "forceUpdate": false }
         * 2. Official GitHub Releases API `/repos/OWNER/REPO/releases/latest`:
         *    automatically extracts `tag_name`, `body`, `.apk` asset `browser_download_url`, and `html_url`.
         */
        fun parseUpdateManifestJson(rawJson: String): RemoteUpdateManifest? {
            return runCatching {
                val obj = JSONObject(rawJson.trim())

                // Format A: Official GitHub Releases API JSON (has `tag_name` + `assets` or `html_url`)
                if (obj.has("tag_name") && !obj.has("latestVersionCode")) {
                    val tag = obj.optString("tag_name").trim()
                    val cleanVersion = tag.removePrefix("v").removePrefix("V").trim().ifBlank { "1.0" }
                    val notes = obj.optString("body").trim()
                        .ifBlank { "New MS Player $cleanVersion update is ready with improvements & bug fixes!" }
                    val htmlUrl = obj.optString("html_url").trim()
                    var apkUrl: String? = null
                    val assets = obj.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optString("name").lowercase()
                            val dl = asset.optString("browser_download_url")
                            if (name.endsWith(".apk") && dl.startsWith("http")) {
                                apkUrl = dl
                                break
                            }
                        }
                    }
                    val finalDownloadUrl = apkUrl ?: htmlUrl
                    if (finalDownloadUrl.isBlank()) return null

                    // Optional versionCode tag embedded in release body like "versionCode: 7"
                    val parsedCode = Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
                        .find(notes)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

                    return RemoteUpdateManifest(
                        latestVersionCode = parsedCode,
                        latestVersionName = cleanVersion,
                        releaseNotes = notes,
                        downloadUrl = finalDownloadUrl,
                        shareUrl = apkUrl ?: htmlUrl.takeIf { it.isNotBlank() },
                        forceUpdate = notes.contains("[force-update]", ignoreCase = true),
                        publishedAt = obj.optString("published_at").takeIf { it.isNotBlank() }
                    )
                }

                // Format B: Standard MS Player `update.json`
                val versionCode = obj.optInt("latestVersionCode", obj.optInt("versionCode", 0))
                val versionName = obj.optString("latestVersionName", obj.optString("versionName", "")).trim()
                val downloadUrl = obj.optString("downloadUrl", obj.optString("apkUrl", "")).trim()
                if (downloadUrl.isBlank() || (!downloadUrl.startsWith("http://") && !downloadUrl.startsWith("https://"))) {
                    return null
                }
                if (versionCode <= 0 && versionName.isBlank()) return null

                val releaseNotes = obj.optString("releaseNotes", obj.optString("changelog", ""))
                    .trim()
                    .ifBlank { "New MS Player update is available! Tap Update Now to get the latest version." }
                val shareUrl = obj.optString("shareUrl", "").trim().takeIf { it.startsWith("http") }
                val forceUpdate = obj.optBoolean("forceUpdate", false)

                RemoteUpdateManifest(
                    latestVersionCode = versionCode,
                    latestVersionName = versionName.ifBlank { "v$versionCode" },
                    releaseNotes = releaseNotes,
                    downloadUrl = downloadUrl,
                    shareUrl = shareUrl ?: downloadUrl,
                    forceUpdate = forceUpdate,
                    publishedAt = obj.optString("publishedAt", "").takeIf { it.isNotBlank() }
                )
            }.getOrNull()
        }

        /**
         * Returns true if the remote manifest represents a newer version than the running app.
         */
        fun isNewerVersion(
            remote: RemoteUpdateManifest,
            currentVersionCode: Int,
            currentVersionName: String
        ): Boolean {
            if (remote.latestVersionCode > 0) {
                return remote.latestVersionCode > currentVersionCode
            }
            return compareSemanticVersions(remote.latestVersionName, currentVersionName) > 0
        }

        fun compareSemanticVersions(v1: String, v2: String): Int {
            val parts1 = v1.removePrefix("v").removePrefix("V").split('.').map {
                it.filter { ch -> ch.isDigit() }.toIntOrNull() ?: 0
            }
            val parts2 = v2.removePrefix("v").removePrefix("V").split('.').map {
                it.filter { ch -> ch.isDigit() }.toIntOrNull() ?: 0
            }
            val maxLen = maxOf(parts1.size, parts2.size)
            for (i in 0 until maxLen) {
                val a = parts1.getOrElse(i) { 0 }
                val b = parts2.getOrElse(i) { 0 }
                if (a != b) return a.compareTo(b)
            }
            return 0
        }

        fun generateSampleUpdateJson(
            nextVersionCode: Int = BuildConfig.VERSION_CODE + 1,
            nextVersionName: String = "2.5"
        ): String {
            return """
                {
                  "latestVersionCode": $nextVersionCode,
                  "latestVersionName": "$nextVersionName",
                  "releaseNotes": "• New features & performance improvements\n• Faster video downloads & smoother playback",
                  "downloadUrl": "https://github.com/YOUR_USERNAME/ms-player/releases/latest/download/MS-Player.apk",
                  "shareUrl": "https://github.com/YOUR_USERNAME/ms-player/releases/latest",
                  "forceUpdate": false
                }
            """.trimIndent()
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(
        AppUpdateState(
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME,
            manifestUrl = prefs.getString(KEY_MANIFEST_URL, "").orEmpty()
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    fun saveManifestUrl(rawUrl: String): String {
        val normalized = normalizeManifestEndpoint(rawUrl)
        prefs.edit().putString(KEY_MANIFEST_URL, normalized).apply()
        _state.update {
            it.copy(
                manifestUrl = normalized,
                errorMessage = null,
                statusMessage = if (normalized.isNotBlank()) "Live Update feed saved! Checking now..." else "Live Update feed cleared."
            )
        }
        if (normalized.isNotBlank()) {
            checkForUpdates(silent = false)
        }
        return normalized
    }

    fun dismissUpdatePromptForSession() {
        _state.update { it.copy(dismissPromptForSession = true) }
    }

    fun checkForUpdates(silent: Boolean = false) {
        val endpoint = _state.value.manifestUrl.trim()
        if (endpoint.isBlank()) {
            if (!silent) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        statusMessage = "Set your GitHub Releases or update.json URL in Developer Control to push live updates.",
                        errorMessage = null
                    )
                }
            }
            return
        }

        scope.launch {
            _state.update {
                it.copy(
                    isChecking = true,
                    errorMessage = null,
                    statusMessage = if (silent) it.statusMessage else "Checking live update server..."
                )
            }
            val rawJson = fetchManifestText(endpoint)
            if (rawJson.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        lastCheckedAtMs = System.currentTimeMillis(),
                        errorMessage = if (silent) null else "Could not reach update server. Check internet or feed URL.",
                        statusMessage = null
                    )
                }
                return@launch
            }

            val manifest = parseUpdateManifestJson(rawJson)
            if (manifest == null) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        lastCheckedAtMs = System.currentTimeMillis(),
                        errorMessage = if (silent) null else "Invalid update.json or GitHub Release format.",
                        statusMessage = null
                    )
                }
                return@launch
            }

            // Auto-sync live public Share Link whenever manifest provides a valid URL
            val liveShare = manifest.shareUrl?.takeIf { it.startsWith("http") } ?: manifest.downloadUrl
            if (liveShare.startsWith("http")) {
                withContext(Dispatchers.Main) {
                    onSyncLiveShareLink(liveShare)
                }
            }

            val hasUpdate = isNewerVersion(
                remote = manifest,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentVersionName = BuildConfig.VERSION_NAME
            )
            _state.update {
                it.copy(
                    isChecking = false,
                    updateAvailable = hasUpdate,
                    remoteManifest = manifest,
                    dismissPromptForSession = if (hasUpdate && !silent) false else it.dismissPromptForSession,
                    lastCheckedAtMs = System.currentTimeMillis(),
                    errorMessage = null,
                    statusMessage = if (hasUpdate) {
                        "New version v${manifest.latestVersionName} is available!"
                    } else if (!silent) {
                        "You are already on the latest MS Player v${BuildConfig.VERSION_NAME}."
                    } else {
                        it.statusMessage
                    }
                )
            }
        }
    }

    /**
     * Opens the official update download URL in the device's system browser.
     * 100% Google Play System Integrity compliant (no dynamic APK loading/execution in-app).
     */
    fun openUpdateDownloadPage(): Boolean {
        val url = _state.value.remoteManifest?.downloadUrl?.takeIf { it.startsWith("http") } ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun fetchManifestText(urlString: String): String? {
        var current = urlString
        var redirects = 0
        while (redirects <= 5) {
            var conn: HttpURLConnection? = null
            try {
                val parsed = URL(current)
                conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/json, application/vnd.github+json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    current = URL(parsed, loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) return null
                return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            } catch (_: Exception) {
                return null
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return null
    }
}
