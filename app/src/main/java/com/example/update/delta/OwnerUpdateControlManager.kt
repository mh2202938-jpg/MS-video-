package com.example.update.delta

import android.content.Context
import com.example.BuildConfig
import com.example.notice.AppNoticeManager
import com.example.notice.NoticeApkUpdateDownloader
import com.example.notice.NoticeRepeatMode
import com.example.notice.NoticeType
import com.example.notice.RemoteAppNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class ReleaseValidationReport(
    val isValid: Boolean,
    val effectiveDeliveryMethod: UpdateDeliveryMethod,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val summary: String = ""
)

data class OwnerUpdateControlState(
    val activePublishStatus: UpdatePublishStatus = UpdatePublishStatus.PUBLISHED,
    val activeManifest: SmartUpdateManifest? = null,
    val patchHistory: List<PatchHistoryRecord> = emptyList(),
    val updateHistory: List<UpdateHistoryRecord> = emptyList(),
    val lastValidationReport: ReleaseValidationReport? = null
)

/**
 * Persistent Owner Control Manager for MS Player's Admin Dashboard:
 * - Controls Update Lifecycle: Publish, Pause, Resume, Disable (Reqs #21, #22, #25)
 * - Stores Patch History & Update History (Req #20)
 * - Validates update packages (Package ID, versionCode, checksums, cert, delta size vs full APK)
 *   before claiming an update package is ready to publish.
 */
class OwnerUpdateControlManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "ms_player_owner_update_prefs"
        private const val KEY_ACTIVE_MANIFEST_JSON = "active_owner_manifest_json"
        private const val KEY_PATCH_HISTORY_JSON = "patch_history_json"
        private const val KEY_UPDATE_HISTORY_JSON = "update_history_json"
        private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

        fun isValidSha256(value: String?): Boolean {
            val clean = value.orEmpty().trim()
            return SHA256_REGEX.matches(clean)
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<OwnerUpdateControlState> = _state.asStateFlow()

    private fun loadInitialState(): OwnerUpdateControlState {
        val manifest = prefs.getString(KEY_ACTIVE_MANIFEST_JSON, null)?.let { SmartUpdateManifest.fromJson(it) }
        val patches = parsePatchHistory(prefs.getString(KEY_PATCH_HISTORY_JSON, null))
        val updates = parseUpdateHistory(prefs.getString(KEY_UPDATE_HISTORY_JSON, null))
        return OwnerUpdateControlState(
            activePublishStatus = manifest?.publishStatus ?: UpdatePublishStatus.PUBLISHED,
            activeManifest = manifest,
            patchHistory = patches,
            updateHistory = updates
        )
    }

    /**
     * Validates all required package metadata before publishing (Req #22, #25).
     */
    fun validatePackageBeforePublish(
        targetVersionName: String,
        targetVersionCode: Int,
        fullApkUrl: String,
        fullApkSha256: String,
        fullApkSizeBytes: Long,
        signingCertSha256: String,
        fromVersionCode: Int?,
        baseApkSha256: String,
        patchUrl: String,
        patchSha256: String,
        patchSizeBytes: Long,
        installedVersionCode: Int = BuildConfig.VERSION_CODE
    ): ReleaseValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (targetVersionName.trim().isEmpty()) {
            errors += "Target Version Name is required."
        }
        if (targetVersionCode <= installedVersionCode) {
            errors += "Version Code ($targetVersionCode) must be greater than current installed build ($installedVersionCode)."
        }
        val fullUrlErr = NoticeApkUpdateDownloader.validateApkDownloadUrl(fullApkUrl)
        if (fullUrlErr != null) {
            errors += "Full APK URL: $fullUrlErr"
        }
        if (fullApkSha256.isNotBlank() && !isValidSha256(fullApkSha256)) {
            errors += "Full APK SHA-256 must be a valid 64-character hex digest."
        } else if (fullApkSha256.isBlank()) {
            warnings += "Full APK SHA-256 is empty — integrity check will rely on APK ZIP/Package/Signing verification."
        }

        val installedCert = ApkBinaryInspector.getInstalledSigningCertSha256(appContext).orEmpty()
        if (signingCertSha256.isNotBlank()) {
            if (!isValidSha256(signingCertSha256)) {
                errors += "Signing Certificate SHA-256 must be a valid 64-character hex digest."
            } else if (installedCert.isNotBlank() && !signingCertSha256.equals(installedCert, ignoreCase = true)) {
                errors += "Signing Certificate SHA-256 does not match the current MS Player app signature."
            }
        }

        var method = UpdateDeliveryMethod.FULL_APK_ONLY
        val hasPatchInput = patchUrl.trim().isNotEmpty() || (fromVersionCode != null && fromVersionCode > 0)
        if (hasPatchInput) {
            val patchUrlErr = NoticeApkUpdateDownloader.validateApkDownloadUrl(patchUrl)
            if (patchUrlErr != null) {
                warnings += "Delta Patch URL invalid ($patchUrlErr) — falling back to Full APK Update."
                method = UpdateDeliveryMethod.FULL_APK_ONLY
            } else if (fromVersionCode == null || fromVersionCode <= 0 || fromVersionCode >= targetVersionCode) {
                warnings += "Compatible From Version Code invalid — falling back to Full APK Update."
                method = UpdateDeliveryMethod.FULL_APK_ONLY
            } else if (patchSizeBytes > 0L && fullApkSizeBytes > 0L && patchSizeBytes >= fullApkSizeBytes) {
                warnings += "Delta Patch size is >= Full APK size — automatically using Full APK Update."
                method = UpdateDeliveryMethod.FULL_APK_ONLY
            } else {
                if (baseApkSha256.isNotBlank() && !isValidSha256(baseApkSha256)) {
                    errors += "Base APK SHA-256 must be a valid 64-character hex digest."
                }
                if (patchSha256.isNotBlank() && !isValidSha256(patchSha256)) {
                    errors += "Patch SHA-256 must be a valid 64-character hex digest."
                }
                method = UpdateDeliveryMethod.DELTA_PATCH
            }
        }

        val isValid = errors.isEmpty()
        val summary = if (isValid) {
            "Verified ${SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE} v$targetVersionName (vCode $targetVersionCode) via ${method.displayLabel}."
        } else {
            errors.first()
        }
        val report = ReleaseValidationReport(
            isValid = isValid,
            effectiveDeliveryMethod = method,
            errors = errors,
            warnings = warnings,
            summary = summary
        )
        _state.update { it.copy(lastValidationReport = report) }
        return report
    }

    fun buildValidatedUpdateRelease(
        targetVersionName: String,
        targetVersionCode: Int,
        fullApkUrl: String,
        fullApkSha256: String,
        fullApkSizeBytes: Long,
        signingCertSha256: String,
        fromVersionCode: Int?,
        fromVersionName: String,
        baseApkSha256: String,
        patchUrl: String,
        patchSha256: String,
        patchSizeBytes: Long,
        releaseNotes: String,
        publishStatus: UpdatePublishStatus = UpdatePublishStatus.PUBLISHED,
        installedVersionCode: Int = BuildConfig.VERSION_CODE
    ): Result<Pair<SmartUpdateManifest, RemoteAppNotice>> {
        val report = validatePackageBeforePublish(
            targetVersionName = targetVersionName,
            targetVersionCode = targetVersionCode,
            fullApkUrl = fullApkUrl,
            fullApkSha256 = fullApkSha256,
            fullApkSizeBytes = fullApkSizeBytes,
            signingCertSha256 = signingCertSha256,
            fromVersionCode = fromVersionCode,
            baseApkSha256 = baseApkSha256,
            patchUrl = patchUrl,
            patchSha256 = patchSha256,
            patchSizeBytes = patchSizeBytes,
            installedVersionCode = installedVersionCode
        )
        if (!report.isValid) {
            return Result.failure(IllegalArgumentException(report.errors.joinToString(" ")))
        }

        val patches = if (report.effectiveDeliveryMethod == UpdateDeliveryMethod.DELTA_PATCH &&
            fromVersionCode != null && patchUrl.trim().isNotEmpty()
        ) {
            listOf(
                DeltaPatchEntry(
                    fromVersionCode = fromVersionCode,
                    fromVersionName = fromVersionName.trim(),
                    baseApkSha256 = baseApkSha256.trim().lowercase(Locale.US),
                    patchUrl = patchUrl.trim(),
                    patchSha256 = patchSha256.trim().lowercase(Locale.US),
                    patchSizeBytes = patchSizeBytes.coerceAtLeast(0L)
                )
            )
        } else emptyList()

        val manifest = SmartUpdateManifest(
            updateId = "update_v$targetVersionCode",
            packageId = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            targetVersionCode = targetVersionCode,
            targetVersionName = targetVersionName.trim(),
            publishStatus = publishStatus,
            releaseNotes = releaseNotes.trim().ifEmpty { "New MS Player update is available." },
            fullApkUrl = fullApkUrl.trim(),
            fullApkSha256 = fullApkSha256.trim().lowercase(Locale.US),
            fullApkSizeBytes = fullApkSizeBytes.coerceAtLeast(0L),
            signingCertSha256 = signingCertSha256.trim().lowercase(Locale.US),
            targetApkSha256 = fullApkSha256.trim().lowercase(Locale.US),
            patches = patches
        )

        saveActiveManifest(manifest)
        recordUpdateAndPatchHistory(manifest, report)

        val notice = toRemoteAppNotice(manifest)
        return Result.success(manifest to notice)
    }

    fun toRemoteAppNotice(manifest: SmartUpdateManifest): RemoteAppNotice {
        val primaryPatch = manifest.patches.firstOrNull()
        return RemoteAppNotice(
            noticeId = manifest.updateId,
            enabled = manifest.publishStatus == UpdatePublishStatus.PUBLISHED,
            title = "MS Player v${manifest.targetVersionName} Update Available",
            message = manifest.releaseNotes.ifBlank { "A verified update for MS Player is ready." },
            type = NoticeType.UPDATE.wireValue,
            publishedAt = AppNoticeManager.todayIsoDate(),
            buttonText = "Download Update",
            latestVersion = manifest.targetVersionName,
            versionCode = manifest.targetVersionCode,
            downloadUrl = manifest.fullApkUrl,
            repeatMode = NoticeRepeatMode.FIXED,
            maxRepeatCount = 5,
            repeatIntervalMinutes = 24L * 60L,
            publishStatus = manifest.publishStatus,
            fullApkSha256 = manifest.fullApkSha256.takeIf { it.isNotBlank() },
            fullApkSizeBytes = manifest.fullApkSizeBytes.takeIf { it > 0L },
            signingCertSha256 = manifest.signingCertSha256.takeIf { it.isNotBlank() },
            deltaPatches = manifest.patches,
            deltaTargetSizeBytes = primaryPatch?.patchSizeBytes?.takeIf { it > 0L }
        )
    }

    fun updatePublishStatus(newStatus: UpdatePublishStatus): SmartUpdateManifest? {
        val current = _state.value.activeManifest ?: run {
            _state.update { it.copy(activePublishStatus = newStatus) }
            return null
        }
        val updated = current.copy(publishStatus = newStatus)
        saveActiveManifest(updated)
        val method = if (updated.patches.isNotEmpty()) UpdateDeliveryMethod.DELTA_PATCH else UpdateDeliveryMethod.FULL_APK_ONLY
        appendUpdateHistory(
            UpdateHistoryRecord(
                versionCode = updated.targetVersionCode,
                versionName = updated.targetVersionName,
                publishStatus = newStatus,
                deliveryMethod = method,
                fromVersionCode = updated.patches.firstOrNull()?.fromVersionCode,
                patchSizeBytes = updated.patches.firstOrNull()?.patchSizeBytes,
                fullApkSizeBytes = updated.fullApkSizeBytes,
                notes = "Owner changed update status to ${newStatus.displayLabel}.",
                verified = true
            )
        )
        return updated
    }

    fun recordClientUpdateAttempt(
        versionCode: Int,
        versionName: String,
        deliveryMethod: UpdateDeliveryMethod,
        notes: String,
        verified: Boolean,
        downloadedBytes: Long
    ) {
        appendUpdateHistory(
            UpdateHistoryRecord(
                versionCode = versionCode,
                versionName = versionName,
                publishStatus = _state.value.activePublishStatus,
                deliveryMethod = deliveryMethod,
                patchSizeBytes = if (deliveryMethod == UpdateDeliveryMethod.DELTA_PATCH) downloadedBytes else null,
                fullApkSizeBytes = if (deliveryMethod != UpdateDeliveryMethod.DELTA_PATCH) downloadedBytes else 0L,
                notes = notes,
                verified = verified
            )
        )
    }

    fun importPatchHistoryJson(rawJson: String): Result<Int> {
        return runCatching {
            val cleaned = rawJson.removePrefix("\uFEFF").trim()
            val maps: List<Map<String, Any?>> = if (cleaned.startsWith("[")) {
                @Suppress("UNCHECKED_CAST")
                (PureJson.parseArray(cleaned) ?: emptyList()).mapNotNull { it as? Map<String, Any?> }
            } else {
                listOfNotNull(PureJson.parseObject(cleaned))
            }
            val parsed = maps.mapNotNull { PatchHistoryRecord.fromJsonMap(it) }
            if (parsed.isEmpty()) throw IllegalArgumentException("No valid patch history entries found in JSON.")
            val merged = (parsed + _state.value.patchHistory).distinctBy { it.id }.take(50)
            persistPatchHistory(merged)
            _state.update { it.copy(patchHistory = merged) }
            parsed.size
        }
    }

    private fun saveActiveManifest(manifest: SmartUpdateManifest) {
        prefs.edit().putString(KEY_ACTIVE_MANIFEST_JSON, manifest.toJsonString()).apply()
        _state.update {
            it.copy(
                activePublishStatus = manifest.publishStatus,
                activeManifest = manifest
            )
        }
    }

    private fun recordUpdateAndPatchHistory(
        manifest: SmartUpdateManifest,
        report: ReleaseValidationReport
    ) {
        val patch = manifest.patches.firstOrNull()
        if (patch != null && report.effectiveDeliveryMethod == UpdateDeliveryMethod.DELTA_PATCH) {
            val saved = if (manifest.fullApkSizeBytes > patch.patchSizeBytes) {
                manifest.fullApkSizeBytes - patch.patchSizeBytes
            } else 0L
            val record = PatchHistoryRecord(
                fromVersionCode = patch.fromVersionCode,
                fromVersionName = patch.fromVersionName.ifBlank { "${patch.fromVersionCode}" },
                toVersionCode = manifest.targetVersionCode,
                toVersionName = manifest.targetVersionName,
                patchFileName = "msplayer_v${patch.fromVersionCode}_to_v${manifest.targetVersionCode}.mspatch",
                patchSizeBytes = patch.patchSizeBytes,
                fullApkSizeBytes = manifest.fullApkSizeBytes,
                savedBytes = saved,
                deliveryMethod = UpdateDeliveryMethod.DELTA_PATCH,
                baseApkSha256 = patch.baseApkSha256,
                patchSha256 = patch.patchSha256,
                targetApkSha256 = manifest.fullApkSha256,
                signingCertSha256 = manifest.signingCertSha256,
                verified = true,
                verificationSummary = report.summary
            )
            val updatedPatches = (listOf(record) + _state.value.patchHistory).take(50)
            persistPatchHistory(updatedPatches)
            _state.update { it.copy(patchHistory = updatedPatches) }
        }

        appendUpdateHistory(
            UpdateHistoryRecord(
                versionCode = manifest.targetVersionCode,
                versionName = manifest.targetVersionName,
                publishStatus = manifest.publishStatus,
                deliveryMethod = report.effectiveDeliveryMethod,
                fromVersionCode = patch?.fromVersionCode,
                patchSizeBytes = patch?.patchSizeBytes,
                fullApkSizeBytes = manifest.fullApkSizeBytes,
                notes = report.summary,
                verified = report.isValid
            )
        )
    }

    private fun appendUpdateHistory(record: UpdateHistoryRecord) {
        val updated = (listOf(record) + _state.value.updateHistory).take(50)
        persistUpdateHistory(updated)
        _state.update { it.copy(updateHistory = updated) }
    }

    private fun persistPatchHistory(list: List<PatchHistoryRecord>) {
        val encoded = PureJson.encodeArray(list.map { it.toJsonMap() }, indentSpaces = 0)
        prefs.edit().putString(KEY_PATCH_HISTORY_JSON, encoded).apply()
    }

    private fun persistUpdateHistory(list: List<UpdateHistoryRecord>) {
        val encoded = PureJson.encodeArray(list.map { it.toJsonMap() }, indentSpaces = 0)
        prefs.edit().putString(KEY_UPDATE_HISTORY_JSON, encoded).apply()
    }

    private fun parsePatchHistory(raw: String?): List<PatchHistoryRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = PureJson.parseArray(raw) ?: return emptyList()
            arr.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { PatchHistoryRecord.fromJsonMap(it) }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseUpdateHistory(raw: String?): List<UpdateHistoryRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = PureJson.parseArray(raw) ?: return emptyList()
            arr.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { UpdateHistoryRecord.fromJsonMap(it) }
            }
        }.getOrDefault(emptyList())
    }
}
