package com.example.update.delta

import java.io.File

data class GeneratedUpdatePackage(
    val deliveryMethod: UpdateDeliveryMethod,
    val verified: Boolean,
    val reason: String,
    val oldApkInfo: InspectedApkInfo? = null,
    val newApkInfo: InspectedApkInfo,
    val patchFile: File? = null,
    val patchHeader: DeltaPatchHeader? = null,
    val patchSha256: String = "",
    val manifest: SmartUpdateManifest,
    val patchHistoryRecord: PatchHistoryRecord? = null,
    val updateHistoryRecord: UpdateHistoryRecord
)

/**
 * Offline Automatic Delta Patch Generator & Release Archive Manager.
 *
 * Runs locally on a computer or CI/CD runner (offline-capable, zero paid servers):
 * 1. Inspects the new APK (Package ID, versionCode, versionName, SHA-256, signing certificate).
 * 2. Finds the previous APK (either passed explicitly or loaded from `releaseArchiveDir`).
 * 3. Automatically generates the `.mspatch` binary diff (zero manual MB calculation).
 * 4. Reconstructs the APK locally from `oldApk + patch` and verifies:
 *    - Byte-for-byte SHA-256 match with `newApk`
 *    - Package ID == `com.aistudio.msplayer.vdkxmr`
 *    - `newVersionCode > oldVersionCode`
 *    - Signing certificate SHA-256 match
 *    - `patchSize < fullApkSize` (auto-falls back to Full APK if patch is larger or old APK is incompatible)
 * 5. Archives the new release metadata and outputs verified `smart_update_manifest.json`, `notice.json`, and `patch_history.json`.
 */
object DeltaPatchGenerator {

    private const val ARCHIVE_MANIFEST_FILE = "releases_archive.json"
    private const val PATCH_HISTORY_FILE = "patch_history.json"
    private const val UPDATE_HISTORY_FILE = "update_history.json"

    fun generateAndVerifyPackage(
        previousApkFile: File?,
        newApkFile: File,
        outputDir: File,
        releaseArchiveDir: File? = null,
        fullApkUrl: String = "https://drive.google.com/file/d/REPLACE_WITH_FULL_APK_ID/view",
        patchDownloadUrl: String = "https://drive.google.com/file/d/REPLACE_WITH_PATCH_ID/view",
        releaseNotes: String = "New MS Player update with performance & stability improvements.",
        expectedPackageId: String = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
        copyNewApkToArchive: Boolean = true
    ): Result<GeneratedUpdatePackage> {
        return runCatching {
            val newInfo = ApkBinaryInspector.inspectApkFileJvm(newApkFile).getOrElse {
                throw IllegalArgumentException("New APK inspection failed: ${it.message}", it)
            }
            if (newInfo.packageName != expectedPackageId) {
                throw SecurityException(
                    "Package ID mismatch: expected $expectedPackageId, found ${newInfo.packageName}"
                )
            }

            outputDir.mkdirs()
            val resolvedPreviousFile = previousApkFile?.takeIf { it.exists() && it.isFile }
                ?: releaseArchiveDir?.let { findLatestCompatibleArchivedApk(it, newInfo.versionCode, expectedPackageId) }

            val oldInfo = resolvedPreviousFile?.let { file ->
                ApkBinaryInspector.inspectApkFileJvm(file).getOrNull()
            }

            // Check whether Delta Patching is eligible
            val fallbackReason: String? = when {
                resolvedPreviousFile == null || oldInfo == null ->
                    "No archived previous APK found; using Full APK Update."
                oldInfo.packageName != expectedPackageId ->
                    "Previous APK package mismatch (${oldInfo.packageName}); using Full APK Update."
                oldInfo.versionCode >= newInfo.versionCode ->
                    "New versionCode (${newInfo.versionCode}) must be greater than previous (${oldInfo.versionCode}); using Full APK Update."
                oldInfo.signingCertSha256.isNotBlank() &&
                    newInfo.signingCertSha256.isNotBlank() &&
                    !oldInfo.signingCertSha256.equals(newInfo.signingCertSha256, ignoreCase = true) ->
                    "Signing certificate mismatch between v${oldInfo.versionCode} and v${newInfo.versionCode}; using Full APK Update."
                else -> null
            }

            var finalMethod = UpdateDeliveryMethod.FULL_APK_ONLY
            var finalPatchFile: File? = null
            var finalPatchHeader: DeltaPatchHeader? = null
            var finalPatchSha256 = ""
            var finalReason = fallbackReason ?: ""
            var finalPatchHistory: PatchHistoryRecord? = null
            val patchEntries = mutableListOf<DeltaPatchEntry>()

            if (fallbackReason == null && resolvedPreviousFile != null && oldInfo != null) {
                val patchFileName = "msplayer_v${oldInfo.versionCode}_to_v${newInfo.versionCode}.mspatch"
                val candidatePatch = File(outputDir, patchFileName)
                val reconstructedApk = File(outputDir, ".verify_reconstructed_v${newInfo.versionCode}.apk")
                runCatching { reconstructedApk.delete() }

                try {
                    val header = BsDiffEngine.createPatch(
                        oldFile = resolvedPreviousFile,
                        newFile = newApkFile,
                        outPatchFile = candidatePatch,
                        packageId = expectedPackageId,
                        fromVersionCode = oldInfo.versionCode,
                        toVersionCode = newInfo.versionCode,
                        signingCertSha256 = newInfo.signingCertSha256
                    )

                    val patchBytesLen = candidatePatch.length()
                    val patchSha = BsDiffEngine.sha256File(candidatePatch)

                    if (patchBytesLen >= newInfo.fileSizeBytes) {
                        runCatching { candidatePatch.delete() }
                        finalMethod = UpdateDeliveryMethod.FULL_APK_ONLY
                        finalReason = "Generated patch (${formatBytes(patchBytesLen)}) is not smaller than Full APK (${formatBytes(newInfo.fileSizeBytes)}); automatically using Full APK Update."
                        finalPatchHistory = PatchHistoryRecord(
                            fromVersionCode = oldInfo.versionCode,
                            fromVersionName = oldInfo.versionName,
                            toVersionCode = newInfo.versionCode,
                            toVersionName = newInfo.versionName,
                            patchFileName = patchFileName,
                            patchSizeBytes = patchBytesLen,
                            fullApkSizeBytes = newInfo.fileSizeBytes,
                            savedBytes = 0L,
                            deliveryMethod = UpdateDeliveryMethod.FULL_APK_ONLY,
                            baseApkSha256 = oldInfo.apkSha256,
                            patchSha256 = patchSha,
                            targetApkSha256 = newInfo.apkSha256,
                            signingCertSha256 = newInfo.signingCertSha256,
                            verified = true,
                            verificationSummary = finalReason
                        )
                    } else {
                        // Reconstruct locally and verify 100% before accepting patch
                        BsDiffEngine.applyPatch(
                            oldBaseFile = resolvedPreviousFile,
                            patchFile = candidatePatch,
                            outNewFile = reconstructedApk
                        ).getOrThrow()

                        val reconstructedInfo = ApkBinaryInspector.inspectApkFileJvm(reconstructedApk).getOrThrow()
                        if (!reconstructedInfo.apkSha256.equals(newInfo.apkSha256, ignoreCase = true)) {
                            throw SecurityException("Reconstructed APK SHA-256 did not match new APK.")
                        }
                        if (reconstructedInfo.packageName != expectedPackageId) {
                            throw SecurityException("Reconstructed APK package ID mismatch.")
                        }
                        if (reconstructedInfo.versionCode != newInfo.versionCode) {
                            throw SecurityException("Reconstructed APK versionCode mismatch.")
                        }
                        if (newInfo.signingCertSha256.isNotBlank() &&
                            !reconstructedInfo.signingCertSha256.equals(newInfo.signingCertSha256, ignoreCase = true)
                        ) {
                            throw SecurityException("Reconstructed APK signing certificate mismatch.")
                        }

                        finalMethod = UpdateDeliveryMethod.DELTA_PATCH
                        finalPatchFile = candidatePatch
                        finalPatchHeader = header
                        finalPatchSha256 = patchSha
                        val saved = (newInfo.fileSizeBytes - patchBytesLen).coerceAtLeast(0L)
                        val pctSaved = if (newInfo.fileSizeBytes > 0L) {
                            ((saved * 100.0) / newInfo.fileSizeBytes).toInt()
                        } else 0
                        finalReason = "Verified Delta Patch (${formatBytes(patchBytesLen)} vs ${formatBytes(newInfo.fileSizeBytes)} Full APK — saved $pctSaved%)."

                        patchEntries += DeltaPatchEntry(
                            fromVersionCode = oldInfo.versionCode,
                            fromVersionName = oldInfo.versionName,
                            baseApkSha256 = oldInfo.apkSha256,
                            patchUrl = patchDownloadUrl.trim(),
                            patchSha256 = patchSha,
                            patchSizeBytes = patchBytesLen
                        )

                        finalPatchHistory = PatchHistoryRecord(
                            fromVersionCode = oldInfo.versionCode,
                            fromVersionName = oldInfo.versionName,
                            toVersionCode = newInfo.versionCode,
                            toVersionName = newInfo.versionName,
                            patchFileName = patchFileName,
                            patchSizeBytes = patchBytesLen,
                            fullApkSizeBytes = newInfo.fileSizeBytes,
                            savedBytes = saved,
                            deliveryMethod = UpdateDeliveryMethod.DELTA_PATCH,
                            baseApkSha256 = oldInfo.apkSha256,
                            patchSha256 = patchSha,
                            targetApkSha256 = newInfo.apkSha256,
                            signingCertSha256 = newInfo.signingCertSha256,
                            verified = true,
                            verificationSummary = finalReason
                        )
                    }
                } finally {
                    runCatching { reconstructedApk.delete() }
                }
            }

            val manifest = SmartUpdateManifest(
                updateId = "update_v${newInfo.versionCode}",
                packageId = newInfo.packageName,
                targetVersionCode = newInfo.versionCode,
                targetVersionName = newInfo.versionName,
                publishStatus = UpdatePublishStatus.PUBLISHED,
                releaseNotes = releaseNotes,
                fullApkUrl = fullApkUrl.trim(),
                fullApkSha256 = newInfo.apkSha256,
                fullApkSizeBytes = newInfo.fileSizeBytes,
                signingCertSha256 = newInfo.signingCertSha256,
                targetApkSha256 = newInfo.apkSha256,
                patches = patchEntries
            )

            val updateHistory = UpdateHistoryRecord(
                versionCode = newInfo.versionCode,
                versionName = newInfo.versionName,
                publishStatus = UpdatePublishStatus.PUBLISHED,
                deliveryMethod = finalMethod,
                fromVersionCode = oldInfo?.versionCode,
                patchSizeBytes = finalPatchFile?.length(),
                fullApkSizeBytes = newInfo.fileSizeBytes,
                notes = finalReason,
                verified = true
            )

            // Write verified manifest & notice files
            File(outputDir, "smart_update_manifest.json").writeText(manifest.toJsonString(), Charsets.UTF_8)
            File(outputDir, "notice_update_payload.json").writeText(buildNoticeJsonPayload(manifest), Charsets.UTF_8)

            // Archive release + histories
            if (releaseArchiveDir != null) {
                archiveRelease(releaseArchiveDir, newApkFile, newInfo, copyNewApkToArchive)
                finalPatchHistory?.let { appendPatchHistory(releaseArchiveDir, it) }
                appendUpdateHistory(releaseArchiveDir, updateHistory)
            }

            GeneratedUpdatePackage(
                deliveryMethod = finalMethod,
                verified = true,
                reason = finalReason,
                oldApkInfo = oldInfo,
                newApkInfo = newInfo,
                patchFile = finalPatchFile,
                patchHeader = finalPatchHeader,
                patchSha256 = finalPatchSha256,
                manifest = manifest,
                patchHistoryRecord = finalPatchHistory,
                updateHistoryRecord = updateHistory
            )
        }
    }

    private fun buildNoticeJsonPayload(manifest: SmartUpdateManifest): String {
        val map = linkedMapOf<String, Any?>(
            "noticeId" to manifest.updateId,
            "enabled" to (manifest.publishStatus == UpdatePublishStatus.PUBLISHED),
            "publishStatus" to manifest.publishStatus.wireValue,
            "title" to "MS Player v${manifest.targetVersionName} Update Available",
            "message" to manifest.releaseNotes,
            "type" to "update",
            "publishedAt" to manifest.publishedAt.take(10),
            "buttonText" to "Download Update",
            "repeatMode" to "fixed",
            "maxRepeatCount" to 5,
            "repeatIntervalMinutes" to 1440,
            "latestVersion" to manifest.targetVersionName,
            "versionCode" to manifest.targetVersionCode,
            "downloadUrl" to manifest.fullApkUrl,
            "fullApkSha256" to manifest.fullApkSha256,
            "fullApkSizeBytes" to manifest.fullApkSizeBytes,
            "signingCertSha256" to manifest.signingCertSha256,
            "patches" to manifest.patches.map { it.toJsonMap() }
        )
        return PureJson.encodeObject(map, indentSpaces = 2)
    }

    fun loadArchivedReleases(archiveDir: File): List<ArchivedReleaseMetadata> {
        val file = File(archiveDir, ARCHIVE_MANIFEST_FILE)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = PureJson.parseArray(file.readText(Charsets.UTF_8)) ?: return emptyList()
            arr.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                (item as? Map<String, Any?>)?.let { ArchivedReleaseMetadata.fromJsonMap(it) }
            }.sortedByDescending { it.versionCode }
        }.getOrDefault(emptyList())
    }

    private fun findLatestCompatibleArchivedApk(
        archiveDir: File,
        targetVersionCode: Int,
        expectedPackageId: String
    ): File? {
        val candidates = loadArchivedReleases(archiveDir)
            .filter { it.packageId == expectedPackageId && it.versionCode < targetVersionCode }
            .sortedByDescending { it.versionCode }
        for (meta in candidates) {
            val file = File(archiveDir, meta.apkFileName)
            if (file.exists() && file.isFile && file.length() > 0L) {
                return file
            }
        }
        return null
    }

    private fun archiveRelease(
        archiveDir: File,
        apkFile: File,
        info: InspectedApkInfo,
        copyApk: Boolean
    ) {
        archiveDir.mkdirs()
        val storedFileName = "msplayer_v${info.versionCode}_${info.versionName}.apk"
        if (copyApk) {
            val dest = File(archiveDir, storedFileName)
            if (dest.absolutePath != apkFile.absolutePath) {
                apkFile.copyTo(dest, overwrite = true)
            }
        }
        val list = loadArchivedReleases(archiveDir)
            .filterNot { it.versionCode == info.versionCode }
            .toMutableList()
        list.add(
            0,
            ArchivedReleaseMetadata(
                versionCode = info.versionCode,
                versionName = info.versionName,
                packageId = info.packageName,
                apkFileName = storedFileName,
                apkSha256 = info.apkSha256,
                signingCertSha256 = info.signingCertSha256,
                apkSizeBytes = info.fileSizeBytes
            )
        )
        val encoded = PureJson.encodeArray(list.take(20).map { it.toJsonMap() }, indentSpaces = 2)
        File(archiveDir, ARCHIVE_MANIFEST_FILE).writeText(encoded, Charsets.UTF_8)
    }

    private fun appendPatchHistory(archiveDir: File, record: PatchHistoryRecord) {
        archiveDir.mkdirs()
        val file = File(archiveDir, PATCH_HISTORY_FILE)
        val existing = if (file.exists()) {
            runCatching {
                val arr = PureJson.parseArray(file.readText(Charsets.UTF_8)) ?: emptyList()
                arr.mapNotNull { item ->
                    @Suppress("UNCHECKED_CAST")
                    (item as? Map<String, Any?>)?.let { PatchHistoryRecord.fromJsonMap(it) }
                }
            }.getOrDefault(emptyList())
        } else emptyList()
        val updated = listOf(record) + existing.take(49)
        file.writeText(PureJson.encodeArray(updated.map { it.toJsonMap() }, indentSpaces = 2), Charsets.UTF_8)
    }

    private fun appendUpdateHistory(archiveDir: File, record: UpdateHistoryRecord) {
        archiveDir.mkdirs()
        val file = File(archiveDir, UPDATE_HISTORY_FILE)
        val existing = if (file.exists()) {
            runCatching {
                val arr = PureJson.parseArray(file.readText(Charsets.UTF_8)) ?: emptyList()
                arr.mapNotNull { item ->
                    @Suppress("UNCHECKED_CAST")
                    (item as? Map<String, Any?>)?.let { UpdateHistoryRecord.fromJsonMap(it) }
                }
            }.getOrDefault(emptyList())
        } else emptyList()
        val updated = listOf(record) + existing.take(49)
        file.writeText(PureJson.encodeArray(updated.map { it.toJsonMap() }, indentSpaces = 2), Charsets.UTF_8)
    }

    private fun formatBytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) "%.2f MB".format(mb) else "%.1f KB".format(bytes / 1024.0)
    }

    /**
     * Offline CLI entrypoint:
     * `--new-apk <path> [--old-apk <path>] [--archive-dir <path>] [--out-dir <path>] [--full-url <url>] [--patch-url <url>] [--notes <text>]`
     */
    @JvmStatic
    fun main(args: Array<String>) {
        val argMap = mutableMapOf<String, String>()
        var idx = 0
        while (idx < args.size) {
            val key = args[idx]
            if (key.startsWith("--") && idx + 1 < args.size) {
                argMap[key] = args[idx + 1]
                idx += 2
            } else {
                idx++
            }
        }
        val newApkPath = argMap["--new-apk"]
            ?: error("Usage: --new-apk <new.apk> [--old-apk <old.apk>] [--archive-dir <dir>] [--out-dir <dir>]")
        val oldApkFile = argMap["--old-apk"]?.let { File(it) }
        val archiveDir = File(argMap["--archive-dir"] ?: "release-archive")
        val outDir = File(argMap["--out-dir"] ?: "dist/delta-update")
        val fullUrl = argMap["--full-url"] ?: "https://drive.google.com/file/d/REPLACE_WITH_FULL_APK_ID/view"
        val patchUrl = argMap["--patch-url"] ?: "https://drive.google.com/file/d/REPLACE_WITH_PATCH_ID/view"
        val notes = argMap["--notes"] ?: "MS Player verified smart update release."

        val result = generateAndVerifyPackage(
            previousApkFile = oldApkFile,
            newApkFile = File(newApkPath),
            outputDir = outDir,
            releaseArchiveDir = archiveDir,
            fullApkUrl = fullUrl,
            patchDownloadUrl = patchUrl,
            releaseNotes = notes
        ).getOrThrow()

        println("=== MS Player Automatic Delta Patch Generator ===")
        println("Method        : ${result.deliveryMethod.displayLabel}")
        println("Verified      : ${result.verified}")
        println("Package ID    : ${result.newApkInfo.packageName}")
        println("New Version   : ${result.newApkInfo.versionName} (vCode ${result.newApkInfo.versionCode})")
        println("Previous Ver  : ${result.oldApkInfo?.let { "${it.versionName} (vCode ${it.versionCode})" } ?: "None"}")
        println("Full APK Size : ${formatBytes(result.newApkInfo.fileSizeBytes)}")
        println("Full APK SHA  : ${result.newApkInfo.apkSha256}")
        println("Signing Cert  : ${result.newApkInfo.signingCertSha256}")
        println("Patch File    : ${result.patchFile?.absolutePath ?: "N/A (Full APK selected)"}")
        println("Patch SHA-256 : ${result.patchSha256.ifBlank { "N/A" }}")
        println("Summary       : ${result.reason}")
        println("Notice JSON   : ${File(outDir, "notice_update_payload.json").absolutePath}")
    }
}
