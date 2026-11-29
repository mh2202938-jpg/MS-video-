package com.example.notice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.update.delta.ApkBinaryInspector
import com.example.update.delta.BsDiffEngine
import com.example.update.delta.DeltaPatchEntry
import com.example.update.delta.SmartUpdateManifest
import com.example.update.delta.UpdateDeliveryMethod
import com.example.update.delta.UpdatePublishStatus
import kotlinx.coroutines.CancellationException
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

enum class ApkUpdateDownloadPhase {
    IDLE,
    PREPARING,
    DOWNLOADING,
    RECONSTRUCTING,
    VERIFYING,
    READY_TO_INSTALL,
    PERMISSION_REQUIRED,
    DELTA_FALLBACK_AVAILABLE,
    ERROR,
    CANCELLED
}

data class ApkUpdateDownloadState(
    val noticeId: String = "",
    val downloadUrl: String = "",
    val fullApkFallbackUrl: String? = null,
    val expectedFullApkSha256: String? = null,
    val expectedSigningCertSha256: String? = null,
    val targetVersionName: String? = null,
    val targetVersionCode: Int? = null,
    val deliveryMethod: UpdateDeliveryMethod = UpdateDeliveryMethod.FULL_APK_ONLY,
    val fallbackReason: String? = null,
    val phase: ApkUpdateDownloadPhase = ApkUpdateDownloadPhase.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val progressPercent: Int = 0,
    val verifiedApkPath: String? = null,
    val verifiedVersionCode: Int? = null,
    val verifiedVersionName: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val updateMethodLabel: String
        get() = deliveryMethod.displayLabel
}

data class ApkVerificationOutcome(
    val isValid: Boolean,
    val packageName: String? = null,
    val versionCode: Int = 0,
    val versionName: String? = null,
    val apkSha256: String? = null,
    val signingCertSha256: String? = null,
    val errorReason: String? = null
)

/**
 * Dedicated in-app APK Update Downloader & Package Installer for MS Player Notices.
 *
 * Design & Safety guarantees:
 * - Completely isolated from VideoDownloadManager (zero conflict with video downloads).
 * - Resolves Google Drive share links and handles large-file Drive virus-scan confirmation forms.
 * - Rejects HTML / Google Drive confirmation / error pages and verifies APK ZIP header (`PK\x03\x04`).
 * - Verifies downloaded APK via PackageManager before offering installation:
 *   1) Must match `com.aistudio.msplayer.vdkxmr`
 *   2) Must have `versionCode > BuildConfig.VERSION_CODE`
 * - Handles Android 8+ `REQUEST_INSTALL_PACKAGES` permission guidance cleanly.
 * - Reports 100% real download progress, failure, cancel, and retry — never simulates progress.
 */
class NoticeApkUpdateDownloader(context: Context) {

    companion object {
        private const val TAG = "NoticeApkUpdateDl"
        const val EXPECTED_PACKAGE_NAME = "com.aistudio.msplayer.vdkxmr"
        private const val APK_CACHE_DIR = "apk_updates"
        private const val MAX_REDIRECTS = 8
        private const val MAX_APK_SIZE_BYTES = 500L * 1024L * 1024L // 500 MB safety cap
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 25_000
        private const val USER_AGENT = "MS-Player-Updater/${BuildConfig.VERSION_NAME} (Android)"

        private val DRIVE_FILE_D_REGEX = Regex(
            "https?://drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        private val DRIVE_ID_QUERY_REGEX = Regex(
            "[?&]id=([a-zA-Z0-9_-]+)",
            RegexOption.IGNORE_CASE
        )
        private val DRIVE_CONFIRM_FORM_ACTION_REGEX = Regex(
            "<form[^>]+id=[\"']download-form[\"'][^>]+action=[\"']([^\"']+)[\"']",
            RegexOption.IGNORE_CASE
        )
        private val DRIVE_HIDDEN_INPUT_REGEX = Regex(
            "<input[^>]+type=[\"']hidden[\"'][^>]+name=[\"']([^\"']+)[\"'][^>]+value=[\"']([^\"']*)[\"']",
            RegexOption.IGNORE_CASE
        )
        private val DRIVE_CONFIRM_TOKEN_REGEX = Regex(
            "confirm=([0-9A-Za-z_\\-]+)",
            RegexOption.IGNORE_CASE
        )

        /**
         * Validates that [rawUrl] is a clean http/https URL suitable for APK downloads.
         * Returns an error message if invalid, or null when valid.
         */
        fun validateApkDownloadUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return "Download URL cannot be empty."
            if (trimmed.contains(" ") || trimmed.contains("\n")) {
                return "Download URL contains invalid whitespace."
            }
            val parsed = runCatching { URI(trimmed) }.getOrNull()
                ?: return "Invalid URL format."
            val scheme = parsed.scheme?.lowercase(Locale.US)
            if (scheme != "https" && scheme != "http") {
                return "Download URL must use https:// or http://"
            }
            val host = parsed.host?.lowercase(Locale.US).orEmpty()
            if (host.isBlank() || host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0") {
                return "Download URL must point to a valid remote host."
            }
            return null
        }

        /**
         * Normalizes Google Drive share links into direct download endpoints.
         */
        fun normalizeApkDownloadUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            DRIVE_FILE_D_REGEX.find(trimmed)?.let { match ->
                val id = match.groupValues[1]
                return "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t"
            }
            if (trimmed.contains("drive.google.com", ignoreCase = true) ||
                trimmed.contains("drive.usercontent.google.com", ignoreCase = true)
            ) {
                DRIVE_ID_QUERY_REGEX.find(trimmed)?.let { match ->
                    val id = match.groupValues[1]
                    return "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t"
                }
            }
            return trimmed
        }

        /**
         * Checks whether raw leading bytes look like HTML instead of a binary APK/ZIP archive.
         */
        fun isHtmlPayload(firstBytes: ByteArray, length: Int, contentType: String?): Boolean {
            if (contentType != null && contentType.lowercase(Locale.US).contains("text/html")) {
                return true
            }
            val probeLen = minOf(length, 512)
            if (probeLen <= 0) return false
            val snippet = String(firstBytes, 0, probeLen, Charsets.UTF_8).trimStart().lowercase(Locale.US)
            return snippet.startsWith("<!doctype html") ||
                snippet.startsWith("<html") ||
                snippet.startsWith("<head") ||
                snippet.startsWith("<body") ||
                snippet.contains("<title>google drive") ||
                snippet.contains("download-form")
        }

        /**
         * Checks APK/ZIP magic header (`PK\x03\x04`).
         */
        fun hasApkZipMagicHeader(firstBytes: ByteArray, length: Int): Boolean {
            return length >= 4 &&
                firstBytes[0] == 0x50.toByte() &&
                firstBytes[1] == 0x4B.toByte() &&
                firstBytes[2] == 0x03.toByte() &&
                firstBytes[3] == 0x04.toByte()
        }

        /**
         * Checks MS Player verified differential patch magic header (`MSPATCH1`).
         */
        fun hasDeltaPatchMagicHeader(firstBytes: ByteArray, length: Int): Boolean {
            return length >= 8 &&
                firstBytes[0] == 'M'.code.toByte() &&
                firstBytes[1] == 'S'.code.toByte() &&
                firstBytes[2] == 'P'.code.toByte() &&
                firstBytes[3] == 'A'.code.toByte() &&
                firstBytes[4] == 'T'.code.toByte() &&
                firstBytes[5] == 'C'.code.toByte() &&
                firstBytes[6] == 'H'.code.toByte() &&
                firstBytes[7] == '1'.code.toByte()
        }

        /**
         * Attempts to extract a Google Drive direct download confirmation URL from an HTML warning page.
         */
        fun extractGoogleDriveConfirmUrl(html: String, baseUrl: String): String? {
            val formMatch = DRIVE_CONFIRM_FORM_ACTION_REGEX.find(html)
            if (formMatch != null) {
                val action = formMatch.groupValues[1].replace("&amp;", "&")
                val params = DRIVE_HIDDEN_INPUT_REGEX.findAll(html).map { m ->
                    val k = URLEncoder.encode(m.groupValues[1], "UTF-8")
                    val v = URLEncoder.encode(m.groupValues[2], "UTF-8")
                    "$k=$v"
                }.toList()
                val resolvedAction = runCatching { URL(URL(baseUrl), action).toString() }.getOrDefault(action)
                if (params.isNotEmpty()) {
                    val sep = if (resolvedAction.contains("?")) "&" else "?"
                    return "$resolvedAction$sep${params.joinToString("&")}"
                }
                return resolvedAction
            }
            val tokenMatch = DRIVE_CONFIRM_TOKEN_REGEX.find(html)
            val idMatch = DRIVE_ID_QUERY_REGEX.find(baseUrl)
            if (tokenMatch != null && idMatch != null) {
                val id = idMatch.groupValues[1]
                val confirm = tokenMatch.groupValues[1]
                return "https://drive.usercontent.google.com/download?id=$id&export=download&confirm=$confirm"
            }
            return null
        }

        /**
         * Pure verification check for parsed APK metadata + optional SHA-256 & signing cert digests.
         */
        fun evaluateApkMetadata(
            apkPackageName: String?,
            apkVersionCode: Int,
            apkVersionName: String?,
            installedVersionCode: Int = BuildConfig.VERSION_CODE,
            expectedPackageName: String = EXPECTED_PACKAGE_NAME,
            actualApkSha256: String? = null,
            expectedApkSha256: String? = null,
            actualSigningCertSha256: String? = null,
            expectedSigningCertSha256: String? = null
        ): ApkVerificationOutcome {
            if (apkPackageName.isNullOrBlank()) {
                return ApkVerificationOutcome(
                    isValid = false,
                    errorReason = "Downloaded file is not a valid Android APK package."
                )
            }
            if (apkPackageName != expectedPackageName) {
                return ApkVerificationOutcome(
                    isValid = false,
                    packageName = apkPackageName,
                    versionCode = apkVersionCode,
                    versionName = apkVersionName,
                    errorReason = "Invalid APK package ($apkPackageName). Only official MS Player updates are accepted."
                )
            }
            if (apkVersionCode <= installedVersionCode) {
                return ApkVerificationOutcome(
                    isValid = false,
                    packageName = apkPackageName,
                    versionCode = apkVersionCode,
                    versionName = apkVersionName,
                    errorReason = "APK (vCode $apkVersionCode) is not newer than installed MS Player (vCode $installedVersionCode)."
                )
            }
            if (!expectedApkSha256.isNullOrBlank() &&
                !actualApkSha256.isNullOrBlank() &&
                !expectedApkSha256.equals(actualApkSha256, ignoreCase = true)
            ) {
                return ApkVerificationOutcome(
                    isValid = false,
                    packageName = apkPackageName,
                    versionCode = apkVersionCode,
                    versionName = apkVersionName,
                    apkSha256 = actualApkSha256,
                    errorReason = "APK integrity checksum (SHA-256) verification failed."
                )
            }
            if (!expectedSigningCertSha256.isNullOrBlank()) {
                if (actualSigningCertSha256.isNullOrBlank() ||
                    !expectedSigningCertSha256.equals(actualSigningCertSha256, ignoreCase = true)
                ) {
                    return ApkVerificationOutcome(
                        isValid = false,
                        packageName = apkPackageName,
                        versionCode = apkVersionCode,
                        versionName = apkVersionName,
                        apkSha256 = actualApkSha256,
                        signingCertSha256 = actualSigningCertSha256,
                        errorReason = "APK signing certificate mismatch. Update rejected for your security."
                    )
                }
            }
            return ApkVerificationOutcome(
                isValid = true,
                packageName = apkPackageName,
                versionCode = apkVersionCode,
                versionName = apkVersionName,
                apkSha256 = actualApkSha256,
                signingCertSha256 = actualSigningCertSha256
            )
        }
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(ApkUpdateDownloadState())
    val state: StateFlow<ApkUpdateDownloadState> = _state.asStateFlow()

    /**
     * Smart Delta Update entrypoint:
     * - Evaluates installed base APK + compatible delta patches from [notice].
     * - Downloads & reconstructs locally via BSDiff when compatible and smaller than Full APK.
     * - Automatically falls back or offers Full APK download whenever base APK differs or delta fails.
     */
    fun startSmartUpdateDownload(
        notice: RemoteAppNotice,
        installedVersionCodeOverride: Int = BuildConfig.VERSION_CODE,
        installedBaseApkOverride: File? = null,
        installedCertShaOverride: String? = null
    ) {
        if (notice.publishStatus != UpdatePublishStatus.PUBLISHED) {
            _state.value = ApkUpdateDownloadState(
                noticeId = notice.noticeId,
                downloadUrl = notice.downloadUrl.orEmpty(),
                targetVersionName = notice.latestVersion,
                targetVersionCode = notice.versionCode,
                phase = ApkUpdateDownloadPhase.ERROR,
                errorMessage = "This update is currently ${notice.publishStatus.displayLabel.lowercase(Locale.US)} by the owner."
            )
            return
        }

        val fullUrl = notice.downloadUrl?.trim().orEmpty()
        val manifest = notice.toSmartUpdateManifest()
        val installedApkFile = installedBaseApkOverride ?: ApkBinaryInspector.getInstalledApkFile(appContext)
        val installedApkSha = installedApkFile?.let { runCatching { BsDiffEngine.sha256File(it) }.getOrNull() }
        val expectedCertSha = notice.signingCertSha256?.takeIf { it.isNotBlank() }
            ?: installedCertShaOverride
            ?: ApkBinaryInspector.getInstalledSigningCertSha256(appContext)

        if (manifest == null || manifest.patches.isEmpty() || installedApkFile == null) {
            val fallbackReason = when {
                manifest == null || manifest.patches.isEmpty() -> null
                installedApkFile == null -> "Installed base APK path unavailable; using Full Update."
                else -> null
            }
            startFullApkDownloadInternal(
                noticeId = notice.noticeId,
                rawUrl = fullUrl,
                targetVersionName = notice.latestVersion,
                targetVersionCode = notice.versionCode,
                expectedApkSha256 = notice.fullApkSha256,
                expectedSigningCertSha256 = expectedCertSha,
                deliveryMethod = if (fallbackReason != null) UpdateDeliveryMethod.FULL_APK_FALLBACK else UpdateDeliveryMethod.FULL_APK_ONLY,
                fallbackReason = fallbackReason,
                installedVersionCodeOverride = installedVersionCodeOverride
            )
            return
        }

        val plan = ApkBinaryInspector.selectUpdatePlan(
            installedPackage = EXPECTED_PACKAGE_NAME,
            installedVersionCode = installedVersionCodeOverride,
            installedApkSha256 = installedApkSha,
            manifest = manifest
        )

        if (plan.deliveryMethod == UpdateDeliveryMethod.DELTA_PATCH && plan.patchEntry != null) {
            startDeltaPatchDownloadInternal(
                notice = notice,
                patchEntry = plan.patchEntry,
                installedBaseApk = installedApkFile,
                expectedFullApkSha256 = notice.fullApkSha256,
                expectedSigningCertSha256 = expectedCertSha,
                installedVersionCodeOverride = installedVersionCodeOverride
            )
        } else {
            startFullApkDownloadInternal(
                noticeId = notice.noticeId,
                rawUrl = fullUrl,
                targetVersionName = notice.latestVersion,
                targetVersionCode = notice.versionCode,
                expectedApkSha256 = notice.fullApkSha256,
                expectedSigningCertSha256 = expectedCertSha,
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                fallbackReason = plan.reason,
                installedVersionCodeOverride = installedVersionCodeOverride
            )
        }
    }

    fun startApkDownload(
        noticeId: String,
        rawUrl: String,
        targetVersionName: String? = null,
        targetVersionCode: Int? = null
    ) {
        startFullApkDownloadInternal(
            noticeId = noticeId,
            rawUrl = rawUrl,
            targetVersionName = targetVersionName,
            targetVersionCode = targetVersionCode,
            expectedApkSha256 = null,
            expectedSigningCertSha256 = ApkBinaryInspector.getInstalledSigningCertSha256(appContext),
            deliveryMethod = UpdateDeliveryMethod.FULL_APK_ONLY,
            fallbackReason = null
        )
    }

    fun startFullApkFallbackDownload() {
        val cur = _state.value
        val fallbackUrl = cur.fullApkFallbackUrl?.takeIf { it.isNotBlank() }
            ?: cur.downloadUrl.takeIf { it.isNotBlank() }
            ?: return
        startFullApkDownloadInternal(
            noticeId = cur.noticeId,
            rawUrl = fallbackUrl,
            targetVersionName = cur.targetVersionName,
            targetVersionCode = cur.targetVersionCode,
            expectedApkSha256 = cur.expectedFullApkSha256,
            expectedSigningCertSha256 = cur.expectedSigningCertSha256,
            deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
            fallbackReason = cur.fallbackReason ?: "Switched to Full APK Download."
        )
    }

    private fun startDeltaPatchDownloadInternal(
        notice: RemoteAppNotice,
        patchEntry: DeltaPatchEntry,
        installedBaseApk: File,
        expectedFullApkSha256: String?,
        expectedSigningCertSha256: String?,
        installedVersionCodeOverride: Int = BuildConfig.VERSION_CODE
    ) {
        val patchUrl = patchEntry.patchUrl.trim()
        val fullUrl = notice.downloadUrl.orEmpty().trim()
        val urlErr = validateApkDownloadUrl(patchUrl)
        if (urlErr != null) {
            startFullApkDownloadInternal(
                noticeId = notice.noticeId,
                rawUrl = fullUrl,
                targetVersionName = notice.latestVersion,
                targetVersionCode = notice.versionCode,
                expectedApkSha256 = expectedFullApkSha256,
                expectedSigningCertSha256 = expectedSigningCertSha256,
                deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                fallbackReason = "Delta patch URL invalid ($urlErr); using Full APK Update.",
                installedVersionCodeOverride = installedVersionCodeOverride
            )
            return
        }

        activeJob?.cancel()
        val normalizedPatchUrl = normalizeApkDownloadUrl(patchUrl)

        _state.value = ApkUpdateDownloadState(
            noticeId = notice.noticeId,
            downloadUrl = patchUrl,
            fullApkFallbackUrl = fullUrl,
            expectedFullApkSha256 = expectedFullApkSha256,
            expectedSigningCertSha256 = expectedSigningCertSha256,
            targetVersionName = notice.latestVersion,
            targetVersionCode = notice.versionCode,
            deliveryMethod = UpdateDeliveryMethod.DELTA_PATCH,
            phase = ApkUpdateDownloadPhase.PREPARING,
            totalBytes = patchEntry.patchSizeBytes.takeIf { it > 0L } ?: -1L,
            statusMessage = "Preparing Smart Delta Update..."
        )

        activeJob = scope.launch {
            val cacheDir = File(appContext.cacheDir, APK_CACHE_DIR).apply { mkdirs() }
            val patchFile = File(cacheDir, "ms_player_delta_update.mspatch")
            val reconstructedTemp = File(cacheDir, "ms_player_update_temp.apk")
            val finalFile = File(cacheDir, "ms_player_update_verified.apk")
            runCatching { patchFile.delete() }
            runCatching { reconstructedTemp.delete() }
            runCatching { finalFile.delete() }

            try {
                downloadBinaryWithDriveFallback(
                    initialUrl = normalizedPatchUrl,
                    targetFile = patchFile,
                    allowDriveConfirmRetry = true,
                    expectDeltaPatch = true
                )

                if (!isActive) throw CancellationException()

                applyReconstructAndStageDeltaPatch(
                    patchFile = patchFile,
                    installedBaseApk = installedBaseApk,
                    reconstructedTemp = reconstructedTemp,
                    finalFile = finalFile,
                    expectedPatchSha256 = patchEntry.patchSha256,
                    expectedFullApkSha256 = expectedFullApkSha256,
                    expectedSigningCertSha256 = expectedSigningCertSha256,
                    targetVersionName = notice.latestVersion,
                    targetVersionCode = notice.versionCode,
                    installedVersionCodeOverride = installedVersionCodeOverride
                )
            } catch (_: CancellationException) {
                runCatching { patchFile.delete() }
                runCatching { reconstructedTemp.delete() }
                _state.update {
                    it.copy(
                        phase = ApkUpdateDownloadPhase.CANCELLED,
                        statusMessage = "Delta update cancelled.",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Smart Delta update failed; offering Full APK fallback: ${e.message}")
                runCatching { patchFile.delete() }
                runCatching { reconstructedTemp.delete() }
                val fallbackMsg = e.message ?: "Delta patch could not be applied."
                if (fullUrl.isNotBlank() && validateApkDownloadUrl(fullUrl) == null) {
                    _state.update {
                        it.copy(
                            phase = ApkUpdateDownloadPhase.DELTA_FALLBACK_AVAILABLE,
                            deliveryMethod = UpdateDeliveryMethod.FULL_APK_FALLBACK,
                            fallbackReason = fallbackMsg,
                            fullApkFallbackUrl = fullUrl,
                            statusMessage = "Delta update failed — Full APK download is ready as fallback.",
                            errorMessage = fallbackMsg
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = ApkUpdateDownloadPhase.ERROR,
                            errorMessage = fallbackMsg,
                            statusMessage = null
                        )
                    }
                }
            }
        }
    }

    /**
     * Reconstructs APK locally from [installedBaseApk] + [patchFile] inside isolated cacheDir
     * and verifies integrity, Package ID, versionCode, and signing certificate before staging.
     * Exposed internally for deterministic testing.
     */
    internal fun applyReconstructAndStageDeltaPatch(
        patchFile: File,
        installedBaseApk: File,
        reconstructedTemp: File,
        finalFile: File,
        expectedPatchSha256: String?,
        expectedFullApkSha256: String?,
        expectedSigningCertSha256: String?,
        targetVersionName: String?,
        targetVersionCode: Int?,
        installedVersionCodeOverride: Int = BuildConfig.VERSION_CODE
    ): ApkVerificationOutcome {
        if (!expectedPatchSha256.isNullOrBlank()) {
            val actualPatchSha = BsDiffEngine.sha256File(patchFile)
            if (!actualPatchSha.equals(expectedPatchSha256, ignoreCase = true)) {
                throw SecurityException("Downloaded delta patch SHA-256 verification failed.")
            }
        }

        _state.update {
            it.copy(
                phase = ApkUpdateDownloadPhase.RECONSTRUCTING,
                progressPercent = 0,
                statusMessage = "Reconstructing APK locally from delta patch..."
            )
        }

        val patchHeader = BsDiffEngine.applyPatch(
            oldBaseFile = installedBaseApk,
            patchFile = patchFile,
            outNewFile = reconstructedTemp,
            onProgress = { pct ->
                _state.update {
                    it.copy(
                        phase = ApkUpdateDownloadPhase.RECONSTRUCTING,
                        progressPercent = pct,
                        statusMessage = "Reconstructing APK locally... $pct%"
                    )
                }
            }
        ).getOrThrow()

        _state.update {
            it.copy(
                phase = ApkUpdateDownloadPhase.VERIFYING,
                progressPercent = 100,
                statusMessage = "Verifying signature, Package ID & integrity..."
            )
        }

        val verification = verifyDownloadedApkFile(
            apkFile = reconstructedTemp,
            expectedApkSha256 = expectedFullApkSha256?.takeIf { it.isNotBlank() } ?: patchHeader.targetApkSha256,
            expectedSigningCertSha256 = expectedSigningCertSha256?.takeIf { it.isNotBlank() }
                ?: patchHeader.signingCertSha256.takeIf { it.isNotBlank() },
            installedVersionCodeOverride = installedVersionCodeOverride
        )
        if (!verification.isValid) {
            throw SecurityException(verification.errorReason ?: "Reconstructed APK verification failed.")
        }
        if (targetVersionCode != null && verification.versionCode != targetVersionCode) {
            throw SecurityException("Reconstructed APK versionCode (${verification.versionCode}) does not match expected ($targetVersionCode).")
        }

        runCatching { patchFile.delete() }
        if (!reconstructedTemp.renameTo(finalFile)) {
            reconstructedTemp.copyTo(finalFile, overwrite = true)
            runCatching { reconstructedTemp.delete() }
        }

        val canInstall = canRequestPackageInstalls()
        _state.update {
            it.copy(
                phase = if (canInstall) ApkUpdateDownloadPhase.READY_TO_INSTALL else ApkUpdateDownloadPhase.PERMISSION_REQUIRED,
                deliveryMethod = UpdateDeliveryMethod.DELTA_PATCH,
                progressPercent = 100,
                verifiedApkPath = finalFile.absolutePath,
                verifiedVersionCode = verification.versionCode,
                verifiedVersionName = verification.versionName ?: targetVersionName,
                statusMessage = if (canInstall) {
                    "Delta Update verified (v${verification.versionName ?: targetVersionName ?: verification.versionCode}). Ready to install."
                } else {
                    "Delta Update verified. Enable 'Install unknown apps' permission for MS Player to install."
                },
                errorMessage = null
            )
        }
        return verification
    }

    private fun startFullApkDownloadInternal(
        noticeId: String,
        rawUrl: String,
        targetVersionName: String?,
        targetVersionCode: Int?,
        expectedApkSha256: String?,
        expectedSigningCertSha256: String?,
        deliveryMethod: UpdateDeliveryMethod,
        fallbackReason: String?,
        installedVersionCodeOverride: Int = BuildConfig.VERSION_CODE
    ) {
        val urlErr = validateApkDownloadUrl(rawUrl)
        if (urlErr != null) {
            _state.value = ApkUpdateDownloadState(
                noticeId = noticeId,
                downloadUrl = rawUrl,
                targetVersionName = targetVersionName,
                targetVersionCode = targetVersionCode,
                deliveryMethod = deliveryMethod,
                fallbackReason = fallbackReason,
                phase = ApkUpdateDownloadPhase.ERROR,
                errorMessage = urlErr
            )
            return
        }

        if (targetVersionCode != null && targetVersionCode <= installedVersionCodeOverride) {
            _state.value = ApkUpdateDownloadState(
                noticeId = noticeId,
                downloadUrl = rawUrl,
                targetVersionName = targetVersionName,
                targetVersionCode = targetVersionCode,
                deliveryMethod = deliveryMethod,
                phase = ApkUpdateDownloadPhase.ERROR,
                errorMessage = "MS Player is already up to date (v${BuildConfig.VERSION_NAME})."
            )
            return
        }

        activeJob?.cancel()
        val normalizedUrl = normalizeApkDownloadUrl(rawUrl)

        _state.value = ApkUpdateDownloadState(
            noticeId = noticeId,
            downloadUrl = rawUrl,
            fullApkFallbackUrl = rawUrl,
            expectedFullApkSha256 = expectedApkSha256,
            expectedSigningCertSha256 = expectedSigningCertSha256,
            targetVersionName = targetVersionName,
            targetVersionCode = targetVersionCode,
            deliveryMethod = deliveryMethod,
            fallbackReason = fallbackReason,
            phase = ApkUpdateDownloadPhase.PREPARING,
            statusMessage = "Connecting to update server (${deliveryMethod.displayLabel})..."
        )

        activeJob = scope.launch {
            val cacheDir = File(appContext.cacheDir, APK_CACHE_DIR).apply { mkdirs() }
            val tempFile = File(cacheDir, "ms_player_update_temp.apk")
            val finalFile = File(cacheDir, "ms_player_update_verified.apk")
            runCatching { tempFile.delete() }
            runCatching { finalFile.delete() }

            try {
                downloadBinaryWithDriveFallback(
                    initialUrl = normalizedUrl,
                    targetFile = tempFile,
                    allowDriveConfirmRetry = true,
                    expectDeltaPatch = false
                )

                if (!isActive) throw CancellationException()

                _state.update {
                    it.copy(
                        phase = ApkUpdateDownloadPhase.VERIFYING,
                        statusMessage = "Verifying APK package, checksum & signature..."
                    )
                }

                val verification = verifyDownloadedApkFile(
                    apkFile = tempFile,
                    expectedApkSha256 = expectedApkSha256,
                    expectedSigningCertSha256 = expectedSigningCertSha256,
                    installedVersionCodeOverride = installedVersionCodeOverride
                )
                if (!verification.isValid) {
                    runCatching { tempFile.delete() }
                    _state.update {
                        it.copy(
                            phase = ApkUpdateDownloadPhase.ERROR,
                            errorMessage = verification.errorReason ?: "APK verification failed.",
                            statusMessage = null
                        )
                    }
                    return@launch
                }

                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    runCatching { tempFile.delete() }
                }

                val canInstall = canRequestPackageInstalls()
                _state.update {
                    it.copy(
                        phase = if (canInstall) ApkUpdateDownloadPhase.READY_TO_INSTALL else ApkUpdateDownloadPhase.PERMISSION_REQUIRED,
                        progressPercent = 100,
                        verifiedApkPath = finalFile.absolutePath,
                        verifiedVersionCode = verification.versionCode,
                        verifiedVersionName = verification.versionName ?: targetVersionName,
                        statusMessage = if (canInstall) {
                            "Update verified (v${verification.versionName ?: targetVersionName ?: verification.versionCode}). Ready to install."
                        } else {
                            "Update verified. Enable 'Install unknown apps' permission for MS Player to install."
                        },
                        errorMessage = null
                    )
                }
            } catch (_: CancellationException) {
                runCatching { tempFile.delete() }
                _state.update {
                    it.copy(
                        phase = ApkUpdateDownloadPhase.CANCELLED,
                        statusMessage = "Update download cancelled.",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "APK update download failed: ${e.message}")
                runCatching { tempFile.delete() }
                _state.update {
                    it.copy(
                        phase = ApkUpdateDownloadPhase.ERROR,
                        errorMessage = e.message ?: "Failed to download APK update.",
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun retryDownload() {
        val cur = _state.value
        val targetUrl = cur.downloadUrl.takeIf { it.isNotBlank() } ?: return
        startFullApkDownloadInternal(
            noticeId = cur.noticeId,
            rawUrl = targetUrl,
            targetVersionName = cur.targetVersionName,
            targetVersionCode = cur.targetVersionCode,
            expectedApkSha256 = cur.expectedFullApkSha256,
            expectedSigningCertSha256 = cur.expectedSigningCertSha256,
            deliveryMethod = cur.deliveryMethod,
            fallbackReason = cur.fallbackReason
        )
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        _state.update {
            if (it.phase == ApkUpdateDownloadPhase.PREPARING ||
                it.phase == ApkUpdateDownloadPhase.DOWNLOADING ||
                it.phase == ApkUpdateDownloadPhase.RECONSTRUCTING ||
                it.phase == ApkUpdateDownloadPhase.VERIFYING
            ) {
                it.copy(
                    phase = ApkUpdateDownloadPhase.CANCELLED,
                    statusMessage = "Download cancelled.",
                    errorMessage = null
                )
            } else {
                it
            }
        }
    }

    fun reset() {
        activeJob?.cancel()
        activeJob = null
        _state.value = ApkUpdateDownloadState()
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun refreshInstallPermissionState() {
        val cur = _state.value
        val apkPath = cur.verifiedApkPath ?: return
        if (!File(apkPath).exists()) return
        if (cur.phase == ApkUpdateDownloadPhase.PERMISSION_REQUIRED && canRequestPackageInstalls()) {
            _state.update {
                it.copy(
                    phase = ApkUpdateDownloadPhase.READY_TO_INSTALL,
                    statusMessage = "Permission granted! Tap Install Update to launch Android installer.",
                    errorMessage = null
                )
            }
        }
    }

    fun openInstallUnknownAppsSettings(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Launches Android's native Package Installer for the verified APK.
     * Re-checks package name, versionCode, and Android 8+ install permission before launching.
     */
    fun launchPackageInstaller(): Result<Unit> {
        val cur = _state.value
        val path = cur.verifiedApkPath
            ?: return Result.failure(IllegalStateException("No verified update APK available."))
        val apkFile = File(path)
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            _state.update {
                it.copy(
                    phase = ApkUpdateDownloadPhase.ERROR,
                    errorMessage = "Downloaded APK file is missing. Please retry download."
                )
            }
            return Result.failure(IllegalStateException("APK file missing."))
        }

        val verification = verifyDownloadedApkFile(
            apkFile = apkFile,
            expectedApkSha256 = cur.expectedFullApkSha256,
            expectedSigningCertSha256 = cur.expectedSigningCertSha256
        )
        if (!verification.isValid) {
            runCatching { apkFile.delete() }
            _state.update {
                it.copy(
                    phase = ApkUpdateDownloadPhase.ERROR,
                    verifiedApkPath = null,
                    errorMessage = verification.errorReason ?: "APK verification failed."
                )
            }
            return Result.failure(SecurityException(verification.errorReason))
        }

        if (!canRequestPackageInstalls()) {
            _state.update {
                it.copy(
                    phase = ApkUpdateDownloadPhase.PERMISSION_REQUIRED,
                    statusMessage = "Enable 'Allow from this source' in Android Settings, then return and tap Install Update."
                )
            }
            openInstallUnknownAppsSettings()
            return Result.failure(SecurityException("Install unknown apps permission required."))
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(installIntent)
            Unit
        }.onFailure { err ->
            _state.update {
                it.copy(
                    phase = ApkUpdateDownloadPhase.ERROR,
                    errorMessage = "Unable to open Android Package Installer: ${err.localizedMessage}"
                )
            }
        }
    }

    internal fun verifyDownloadedApkFile(
        apkFile: File,
        expectedApkSha256: String? = null,
        expectedSigningCertSha256: String? = null,
        installedVersionCodeOverride: Int = BuildConfig.VERSION_CODE
    ): ApkVerificationOutcome {
        if (!apkFile.exists() || apkFile.length() < 128L) {
            return ApkVerificationOutcome(
                isValid = false,
                errorReason = "Downloaded file is incomplete or invalid."
            )
        }
        val header = ByteArray(4)
        val readLen = runCatching {
            apkFile.inputStream().use { it.read(header) }
        }.getOrDefault(0)
        if (!hasApkZipMagicHeader(header, readLen)) {
            return ApkVerificationOutcome(
                isValid = false,
                errorReason = "Downloaded file is not a valid APK binary (HTML or unsupported file rejected)."
            )
        }

        val actualSha = runCatching { BsDiffEngine.sha256File(apkFile) }.getOrNull()
        val archiveCertSha = runCatching { ApkBinaryInspector.getArchiveSigningCertSha256(appContext, apkFile) }.getOrNull()

        val pm = appContext.packageManager
        val pkgInfo: PackageInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()

        val parsedJvmInfo = if (pkgInfo == null) {
            ApkBinaryInspector.inspectApkFileJvm(apkFile).getOrNull()
        } else null

        val pkgName = pkgInfo?.packageName ?: parsedJvmInfo?.packageName
        val apkVersionCode = when {
            pkgInfo != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> pkgInfo.longVersionCode.toInt()
            pkgInfo != null -> @Suppress("DEPRECATION") pkgInfo.versionCode
            parsedJvmInfo != null -> parsedJvmInfo.versionCode
            else -> 0
        }
        val apkVersionName = pkgInfo?.versionName ?: parsedJvmInfo?.versionName

        if (pkgName == null) {
            return ApkVerificationOutcome(
                isValid = false,
                errorReason = "Android PackageManager could not parse the downloaded APK."
            )
        }

        return evaluateApkMetadata(
            apkPackageName = pkgName,
            apkVersionCode = apkVersionCode,
            apkVersionName = apkVersionName,
            installedVersionCode = installedVersionCodeOverride,
            actualApkSha256 = actualSha,
            expectedApkSha256 = expectedApkSha256,
            actualSigningCertSha256 = archiveCertSha ?: parsedJvmInfo?.signingCertSha256,
            expectedSigningCertSha256 = expectedSigningCertSha256
        )
    }

    private suspend fun downloadBinaryWithDriveFallback(
        initialUrl: String,
        targetFile: File,
        allowDriveConfirmRetry: Boolean,
        expectDeltaPatch: Boolean = false
    ) {
        var currentUrl = initialUrl
        var redirects = 0
        val cookies = mutableListOf<String>()

        while (redirects <= MAX_REDIRECTS) {
            var conn: HttpURLConnection? = null
            try {
                val parsed = URL(currentUrl)
                conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                    if (cookies.isNotEmpty()) {
                        setRequestProperty("Cookie", cookies.joinToString("; "))
                    }
                }

                val code = conn.responseCode
                conn.headerFields["Set-Cookie"]?.forEach { rawCookie ->
                    val pair = rawCookie.substringBefore(';').trim()
                    if (pair.isNotEmpty()) cookies.add(pair)
                }

                if (code in 301..308 && code != 304) {
                    val loc = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Server returned redirect without destination.")
                    currentUrl = URL(parsed, loc).toString()
                    redirects++
                    continue
                }

                if (code !in 200..299) {
                    throw IllegalStateException("Download server returned HTTP $code.")
                }

                val contentType = conn.contentType.orEmpty()
                val contentLength = conn.contentLengthLong
                if (contentLength > MAX_APK_SIZE_BYTES) {
                    throw IllegalStateException("APK file exceeds maximum allowed size.")
                }

                conn.inputStream.use { input ->
                    val firstChunk = ByteArray(16 * 1024)
                    val firstRead = input.read(firstChunk)
                    if (firstRead <= 0) {
                        throw IllegalStateException("Server returned an empty response.")
                    }

                    if (isHtmlPayload(firstChunk, firstRead, contentType)) {
                        // Read small HTML snippet to inspect if it's a Google Drive virus-scan confirmation page
                        val htmlOut = ByteArrayOutputStream()
                        htmlOut.write(firstChunk, 0, firstRead)
                        val tmp = ByteArray(8192)
                        while (htmlOut.size() < 256 * 1024) {
                            val n = input.read(tmp)
                            if (n <= 0) break
                            htmlOut.write(tmp, 0, n)
                        }
                        val htmlBody = htmlOut.toString(Charsets.UTF_8.name())
                        if (allowDriveConfirmRetry) {
                            val confirmUrl = extractGoogleDriveConfirmUrl(htmlBody, currentUrl)
                            if (!confirmUrl.isNullOrBlank()) {
                                currentUrl = confirmUrl
                                redirects++
                                return downloadBinaryWithDriveFallback(
                                    initialUrl = confirmUrl,
                                    targetFile = targetFile,
                                    allowDriveConfirmRetry = false,
                                    expectDeltaPatch = expectDeltaPatch
                                )
                            }
                        }
                        throw IllegalStateException(
                            "Google Drive returned an HTML/confirmation page instead of an update file. Ensure the file is shared publicly (Anyone with the link → Viewer)."
                        )
                    }

                    if (expectDeltaPatch) {
                        if (!hasDeltaPatchMagicHeader(firstChunk, firstRead)) {
                            throw IllegalStateException("Downloaded delta file is not a valid verified MS Player patch.")
                        }
                    } else if (!hasApkZipMagicHeader(firstChunk, firstRead)) {
                        throw IllegalStateException("Downloaded link is not a valid APK binary file.")
                    }

                    var totalDownloaded = 0L
                    var lastEmitMs = 0L

                    _state.update {
                        it.copy(
                            phase = ApkUpdateDownloadPhase.DOWNLOADING,
                            totalBytes = contentLength,
                            downloadedBytes = 0L,
                            progressPercent = 0,
                            statusMessage = if (expectDeltaPatch) {
                                "Downloading Delta Patch..."
                            } else {
                                "Downloading MS Player update..."
                            }
                        )
                    }

                    FileOutputStream(targetFile).use { output ->
                        output.write(firstChunk, 0, firstRead)
                        totalDownloaded += firstRead

                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!kotlinx.coroutines.currentCoroutineContext().isActive) {
                                throw CancellationException()
                            }
                            val count = input.read(buffer)
                            if (count <= 0) break
                            totalDownloaded += count
                            if (totalDownloaded > MAX_APK_SIZE_BYTES) {
                                throw IllegalStateException("APK download exceeded size safety limit.")
                            }
                            output.write(buffer, 0, count)

                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 120L) {
                                lastEmitMs = now
                                val pct = if (contentLength > 0L) {
                                    ((totalDownloaded * 100L) / contentLength).toInt().coerceIn(0, 99)
                                } else {
                                    0
                                }
                                _state.update {
                                    it.copy(
                                        phase = ApkUpdateDownloadPhase.DOWNLOADING,
                                        downloadedBytes = totalDownloaded,
                                        totalBytes = contentLength,
                                        progressPercent = pct,
                                        statusMessage = if (contentLength > 0L) {
                                            "Downloading update... $pct%"
                                        } else {
                                            "Downloading update..."
                                        }
                                    )
                                }
                            }
                        }
                        output.flush()
                    }

                    _state.update {
                        it.copy(
                            downloadedBytes = totalDownloaded,
                            totalBytes = if (contentLength > 0L) contentLength else totalDownloaded,
                            progressPercent = 100
                        )
                    }
                }
                return
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        throw IllegalStateException("Too many redirects while downloading APK.")
    }
}
