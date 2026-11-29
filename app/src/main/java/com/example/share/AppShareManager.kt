package com.example.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale

data class AppShareState(
    val shareLink: String = "",
    val apkSizeMbText: String = "",
    val offlineWifiUrl: String? = null,
    val isOfflineServerRunning: Boolean = false,
    val isPreparingApk: Boolean = false,
    val statusMessage: String? = null
) {
    val hasPublicShareLink: Boolean
        get() = shareLink.startsWith("http://", ignoreCase = true) ||
            shareLink.startsWith("https://", ignoreCase = true)
}

/**
 * Real App Sharing Engine for MS Player:
 * 1. Direct APK Share via Android FileProvider (WhatsApp, Telegram, Bluetooth, Nearby Share) — works 100% offline/online immediately.
 * 2. Zero-MB Offline Wi-Fi / Hotspot Download Link (`http://<ip>:<port>/`) with QR Code — friends nearby download `MS-Player.apk` straight from Chrome with 0 MB internet!
 * 3. Public Online APK Download Link (Google Drive, GitHub Releases, MediaFire, or auto-synced from Live Update `update.json`).
 *    Automatically normalizes Google Drive & Dropbox links and rejects private non-public preview URLs so shared links NEVER show errors!
 */
class AppShareManager(context: Context) {

    companion object {
        private const val TAG = "AppShareManager"
        private const val PREFS_NAME = "ms_player_share_prefs"
        private const val KEY_CUSTOM_LINK = "custom_share_link"

        private val GDRIVE_FILE_REGEX = Regex(
            "https?://drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        private val GDRIVE_OPEN_REGEX = Regex(
            "https?://drive\\.google\\.com/(?:open|uc)\\?.*\\bid=([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )

        fun isBrokenPreviewUrl(url: String): Boolean {
            val lower = url.trim().lowercase(Locale.US)
            return lower.contains("ais-pre-") && lower.contains(".run.app")
        }

        /**
         * Normalizes any public APK download URL (Google Drive, Dropbox, GitHub Releases, MediaFire, direct HTTPS).
         * Returns null if blank, invalid, or a private non-downloadable preview URL.
         */
        fun normalizePublicApkLink(rawLink: String): String? {
            var clean = rawLink.trim()
            if (clean.isEmpty()) return null
            if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
                if (clean.contains('.') && !clean.contains(' ')) {
                    clean = "https://$clean"
                } else {
                    return null
                }
            }
            if (isBrokenPreviewUrl(clean)) return null

            // Google Drive public APK link -> direct download URL so clicking downloads MS-Player.apk!
            GDRIVE_FILE_REGEX.find(clean)?.groupValues?.getOrNull(1)?.let { fileId ->
                return "https://drive.google.com/uc?export=download&id=$fileId"
            }
            if (clean.contains("drive.google.com", ignoreCase = true) && !clean.contains("export=download", ignoreCase = true)) {
                GDRIVE_OPEN_REGEX.find(clean)?.groupValues?.getOrNull(1)?.let { fileId ->
                    return "https://drive.google.com/uc?export=download&id=$fileId"
                }
            }

            // Dropbox share link -> direct download
            if (clean.contains("dropbox.com", ignoreCase = true)) {
                return when {
                    clean.contains("dl=0", ignoreCase = true) -> clean.replace("dl=0", "dl=1", ignoreCase = true)
                    !clean.contains("dl=1", ignoreCase = true) && !clean.contains("raw=1", ignoreCase = true) -> {
                        val sep = if (clean.contains("?")) "&" else "?"
                        "$clean${sep}dl=1"
                    }
                    else -> clean
                }
            }

            return clean
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(
        AppShareState(
            shareLink = loadInitialValidShareLink(),
            apkSizeMbText = computeInstalledApkSizeText()
        )
    )
    val state: StateFlow<AppShareState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    private fun loadInitialValidShareLink(): String {
        val saved = prefs.getString(KEY_CUSTOM_LINK, "").orEmpty().trim()
        if (saved.isBlank() || isBrokenPreviewUrl(saved)) {
            if (saved.isNotBlank()) {
                prefs.edit().remove(KEY_CUSTOM_LINK).apply()
            }
            return ""
        }
        return saved
    }

    fun saveCustomShareLink(rawLink: String): Boolean {
        val trimmed = rawLink.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_CUSTOM_LINK).apply()
            _state.update {
                it.copy(
                    shareLink = "",
                    statusMessage = "Ready to share MS Player via friend message, APK, or Wi-Fi QR."
                )
            }
            return true
        }
        if (isBrokenPreviewUrl(trimmed)) {
            _state.update {
                it.copy(
                    statusMessage = "That private preview URL cannot be opened by others. Paste a public GitHub Releases, Google Drive, or MediaFire APK link."
                )
            }
            return false
        }
        val normalized = normalizePublicApkLink(trimmed)
        if (normalized == null) {
            _state.update {
                it.copy(statusMessage = "Please enter a valid https:// public APK download link.")
            }
            return false
        }
        prefs.edit().putString(KEY_CUSTOM_LINK, normalized).apply()
        _state.update {
            it.copy(
                shareLink = normalized,
                statusMessage = "Public APK download link saved! Anyone clicking it can download MS-Player.apk."
            )
        }
        return true
    }

    /**
     * Automatically keeps everyone's public Share Link synced with the Live Update feed URL
     * whenever Developer MD Maruf Hasan publishes an update.
     */
    fun syncPublicShareLinkFromUpdateFeed(remoteUrl: String) {
        val normalized = normalizePublicApkLink(remoteUrl) ?: return
        prefs.edit().putString(KEY_CUSTOM_LINK, normalized).apply()
        _state.update { it.copy(shareLink = normalized) }
    }

    fun resetShareLinkToDefault() {
        prefs.edit().remove(KEY_CUSTOM_LINK).apply()
        _state.update {
            it.copy(
                shareLink = "",
                statusMessage = "Ready to send MS Player to a friend."
            )
        }
    }

    fun buildInviteMessage(link: String = _state.value.shareLink): String {
        val activeLink = when {
            _state.value.isOfflineServerRunning && !_state.value.offlineWifiUrl.isNullOrBlank() ->
                _state.value.offlineWifiUrl!!
            link.startsWith("http://", true) || link.startsWith("https://", true) -> link
            else -> ""
        }
        return buildString {
            appendLine("🎬 MS Player – Play Smart, Watch Better!")
            appendLine("✨ 4K & 10-bit HEVC Smooth Video Player • 59+ Language AI Subtitles • 200% Sound Booster • Cast to TV • Private Lock Folder • Music AI Lyrics & Video Editor!")
            if (activeLink.isNotBlank()) {
                appendLine()
                append("📥 Download MS-Player.apk: $activeLink")
            }
        }
    }

    fun copyShareLinkToClipboard(): String? {
        val link = when {
            _state.value.isOfflineServerRunning && !_state.value.offlineWifiUrl.isNullOrBlank() ->
                _state.value.offlineWifiUrl!!
            _state.value.hasPublicShareLink -> _state.value.shareLink
            else -> null
        }
        if (link == null) {
            _state.update {
                it.copy(statusMessage = "Start Offline Wi-Fi Link first or send an invite message to your friend.")
            }
            return null
        }
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("MS Player Download Link", link))
        _state.update { it.copy(statusMessage = "Download link copied to clipboard!") }
        return link
    }

    fun shareInviteLink(customText: String? = null): Boolean {
        val message = customText ?: buildInviteMessage()
        return runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "MS Player – Play Smart, Watch Better.")
                putExtra(Intent.EXTRA_TEXT, message)
            }
            val chooser = Intent.createChooser(intent, "Send MS Player to Friend").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
            _state.update {
                it.copy(statusMessage = "Ready to send invite message to your friend!")
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Copies the installed MS Player APK to cache and shares it directly via FileProvider!
     */
    suspend fun shareInstalledApk(): Result<Unit> = withContext(Dispatchers.IO) {
        _state.update { it.copy(isPreparingApk = true, statusMessage = "Preparing MS-Player.apk...") }
        try {
            val sourcePath = appContext.applicationInfo.publicSourceDir
                ?: appContext.applicationInfo.sourceDir
            val sourceFile = File(sourcePath)
            if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                throw IllegalStateException("Installed APK could not be read on this device.")
            }
            val shareDir = File(appContext.cacheDir, "shared_apk").apply { mkdirs() }
            val outApk = File(shareDir, "MS-Player.apk")
            if (!outApk.exists() || outApk.length() != sourceFile.length()) {
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(outApk).use { output -> input.copyTo(output, 64 * 1024) }
                }
            }
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                outApk
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "MS-Player.apk")
                putExtra(Intent.EXTRA_TEXT, buildInviteMessage())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Send MS-Player.apk").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
            _state.update { it.copy(isPreparingApk = false, statusMessage = "Ready to send MS-Player.apk!") }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Direct APK share failed", e)
            _state.update {
                it.copy(
                    isPreparingApk = false,
                    statusMessage = "APK share failed: ${e.localizedMessage ?: "error"}"
                )
            }
            Result.failure(e)
        }
    }

    /**
     * Starts a Zero-MB Offline Wi-Fi / Hotspot download server right on this phone so any friend
     * can scan the QR code and download MS-Player.apk from their browser without using internet!
     */
    fun toggleOfflineWifiShareServer() {
        if (_state.value.isOfflineServerRunning) {
            stopOfflineWifiShareServer()
            return
        }
        val ip = findLocalIpv4()
        if (ip == null) {
            _state.update {
                it.copy(statusMessage = "Turn on Wi-Fi or Mobile Hotspot first for Zero-MB Offline APK Share.")
            }
            return
        }
        serverJob?.cancel()
        serverJob = scope.launch {
            try {
                val ss = ServerSocket(0)
                serverSocket = ss
                val url = "http://$ip:${ss.localPort}/"
                _state.update {
                    it.copy(
                        isOfflineServerRunning = true,
                        offlineWifiUrl = url,
                        statusMessage = "Offline APK server live! Friend can scan QR or open link in Chrome."
                    )
                }
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleApkHttpClient(client) }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Offline APK share server error", e)
                _state.update {
                    it.copy(
                        isOfflineServerRunning = false,
                        offlineWifiUrl = null,
                        statusMessage = "Could not start offline link server."
                    )
                }
            }
        }
    }

    fun stopOfflineWifiShareServer() {
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.update {
            it.copy(
                isOfflineServerRunning = false,
                offlineWifiUrl = null
            )
        }
    }

    private fun handleApkHttpClient(socket: Socket) {
        try {
            socket.soTimeout = 20_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val req = reader.readLine() ?: return
            val path = req.split(" ").getOrNull(1)?.substringBefore('?') ?: "/"
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
            }
            val out = BufferedOutputStream(socket.getOutputStream())
            if (path == "/MS-Player.apk") {
                val apkFile = File(
                    appContext.applicationInfo.publicSourceDir ?: appContext.applicationInfo.sourceDir
                )
                val len = apkFile.length()
                val header = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: application/vnd.android.package-archive\r\n" +
                    "Content-Disposition: attachment; filename=\"MS-Player.apk\"\r\n" +
                    "Content-Length: $len\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(header.toByteArray())
                out.flush()
                FileInputStream(apkFile).use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                    }
                }
                out.flush()
            } else {
                val sizeMb = computeInstalledApkSizeText()
                val html = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                      <meta charset="utf-8"/>
                      <meta name="viewport" content="width=device-width,initial-scale=1"/>
                      <title>Download MS Player</title>
                      <style>
                        body{margin:0;min-height:100vh;background:linear-gradient(145deg,#120d2b,#0a152e,#070711);color:#fff;font-family:system-ui,-apple-system,sans-serif;display:flex;align-items:center;justify-content:center;padding:24px}
                        .card{max-width:400px;width:100%;background:rgba(255,255,255,.06);border:1px solid rgba(0,229,255,.35);border-radius:24px;padding:28px;text-align:center}
                        h1{margin:0 0 8px;font-size:28px;background:linear-gradient(90deg,#a855f7,#00e5ff);-webkit-background-clip:text;-webkit-text-fill-color:transparent}
                        p{color:#cbd5e1;font-size:14px;line-height:1.5}
                        a.btn{display:block;margin-top:22px;padding:15px 20px;border-radius:14px;background:linear-gradient(90deg,#7c3aed,#06b6d4);color:#fff;text-decoration:none;font-weight:800;font-size:16px}
                        .meta{margin-top:12px;font-size:12px;color:#94a3b8}
                      </style>
                    </head>
                    <body>
                      <div class="card">
                        <h1>MS Player</h1>
                        <p>Play Smart, Watch Better. 4K &amp; 10-bit HEVC Player • 59+ Language AI Subtitles • 200% Sound Boost • Cast to TV • Private Lock Vault</p>
                        <a class="btn" href="/MS-Player.apk">⬇ Download MS-Player.apk</a>
                        <div class="meta">Size: $sizeMb • Free Offline Transfer (0 MB Data)</div>
                      </div>
                    </body>
                    </html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
                val header = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: text/html; charset=utf-8\r\n" +
                    "Content-Length: ${html.size}\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(header.toByteArray())
                out.write(html)
                out.flush()
            }
        } catch (_: Exception) {
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun computeInstalledApkSizeText(): String {
        val file = runCatching {
            File(appContext.applicationInfo.publicSourceDir ?: appContext.applicationInfo.sourceDir)
        }.getOrNull() ?: return ""
        val bytes = file.length()
        if (bytes <= 0L) return ""
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private fun findLocalIpv4(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val name = nif.name.lowercase(Locale.US)
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }
}
