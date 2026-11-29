package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.notice.ApkUpdateDownloadPhase
import com.example.notice.AppNoticeManager
import com.example.notice.NoticeApkUpdateDownloader
import com.example.notice.NoticeType
import com.example.notice.RemoteAppNotice
import com.example.share.AppShareManager
import com.example.update.delta.ApkBinaryInspector
import com.example.update.delta.BsDiffEngine
import com.example.update.delta.DeltaPatchEntry
import com.example.update.delta.DeltaPatchGenerator
import com.example.update.delta.OwnerUpdateControlManager
import com.example.update.delta.SmartUpdateManifest
import com.example.update.delta.UpdateDeliveryMethod
import com.example.update.delta.UpdatePublishStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SmartDeltaUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ms_player_owner_update_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ms_player_share_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /**
     * Builds a deterministic, valid ZIP/APK archive fixture containing `AndroidManifest.xml`
     * and realistic large binary entries (`classes.dex` + `assets/bundle.bin`) so BSDiff can
     * produce a true, smaller differential patch between versions.
     */
    private fun createSyntheticApk(
        targetFile: File,
        packageName: String = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
        versionCode: Int,
        versionName: String,
        sharedPayloadSeed: ByteArray,
        tailPatchBytes: ByteArray
    ): File {
        val manifestXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="$packageName"
                android:versionCode="$versionCode"
                android:versionName="$versionName">
            </manifest>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            fun putFixedEntry(name: String, data: ByteArray) {
                val entry = ZipEntry(name).apply {
                    time = 1_700_000_000_000L // fixed mtime for deterministic zip bytes
                }
                zos.putNextEntry(entry)
                zos.write(data)
                zos.closeEntry()
            }
            putFixedEntry("AndroidManifest.xml", manifestXml)
            putFixedEntry("classes.dex", sharedPayloadSeed)
            putFixedEntry("assets/patch_delta_block.bin", tailPatchBytes)
        }
        return targetFile
    }

    private fun deterministicPayload(sizeBytes: Int, salt: Int = 7): ByteArray {
        val out = ByteArray(sizeBytes)
        var x = 13579 + salt
        for (i in out.indices) {
            x = (x * 1103515245 + 12345)
            out[i] = ((x ushr 16) and 0xFF).toByte()
        }
        return out
    }

    @Test
    fun deltaUpdate_offlineGenerationReconstructionAndStagingVerifyEndToEnd() {
        val workDir = tempFolder.newFolder("delta_e2e")
        val archiveDir = File(workDir, "release-archive")
        val outDir = File(workDir, "out")

        // Realistic 180 KB base payload shared between v10 and v11, with only ~1 KB changed in v11
        val sharedDex = deterministicPayload(180 * 1024)
        val oldApk = createSyntheticApk(
            targetFile = File(workDir, "msplayer_v10.apk"),
            versionCode = 10,
            versionName = "2.8.0",
            sharedPayloadSeed = sharedDex,
            tailPatchBytes = "OLD_TAIL_v10_0001".toByteArray()
        )
        val modifiedDex = sharedDex.copyOf().apply {
            for (i in 0 until 256) {
                this[10_000 + i] = (this[10_000 + i].toInt() xor 0x5A).toByte()
            }
        }
        val newApk = createSyntheticApk(
            targetFile = File(workDir, "msplayer_v11.apk"),
            versionCode = 11,
            versionName = "2.9.0",
            sharedPayloadSeed = modifiedDex,
            tailPatchBytes = "NEW_TAIL_v11_0002_ENHANCED".toByteArray()
        )

        val generated = DeltaPatchGenerator.generateAndVerifyPackage(
            previousApkFile = oldApk,
            newApkFile = newApk,
            outputDir = outDir,
            releaseArchiveDir = archiveDir,
            fullApkUrl = "https://drive.google.com/file/d/FULL_APK_V11_FILE_ID/view",
            patchDownloadUrl = "https://drive.google.com/file/d/PATCH_V10_V11_ID/view",
            releaseNotes = "Smart Delta Update test release"
        ).getOrThrow()

        assertTrue(generated.verified)
        assertEquals(UpdateDeliveryMethod.DELTA_PATCH, generated.deliveryMethod)
        val patchFile = generated.patchFile
        assertNotNull(patchFile)
        assertTrue(patchFile!!.exists())
        assertTrue(
            "Expected delta patch (${patchFile.length()}) to be strictly smaller than full APK (${newApk.length()})",
            patchFile.length() < newApk.length()
        )
        assertEquals(10, generated.oldApkInfo?.versionCode)
        assertEquals(11, generated.newApkInfo.versionCode)
        assertTrue(File(archiveDir, "patch_history.json").exists())
        assertTrue(File(archiveDir, "update_history.json").exists())
        assertTrue(File(archiveDir, "releases_archive.json").exists())

        // Verify Android client strategy selection chooses DELTA_PATCH for matching v10 SHA-256
        val plan = ApkBinaryInspector.selectUpdatePlan(
            installedPackage = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            installedVersionCode = 10,
            installedApkSha256 = generated.oldApkInfo!!.apkSha256,
            manifest = generated.manifest
        )
        assertEquals(UpdateDeliveryMethod.DELTA_PATCH, plan.deliveryMethod)

        // Verify local reconstruction + Package ID + versionCode + SHA-256 staging without modifying oldApk
        val oldApkShaBefore = BsDiffEngine.sha256File(oldApk)
        val downloader = NoticeApkUpdateDownloader(context)
        val stagedTemp = File(workDir, "reconstructed_temp.apk")
        val stagedFinal = File(workDir, "reconstructed_final.apk")

        val verification = downloader.applyReconstructAndStageDeltaPatch(
            patchFile = patchFile,
            installedBaseApk = oldApk,
            reconstructedTemp = stagedTemp,
            finalFile = stagedFinal,
            expectedPatchSha256 = generated.patchSha256,
            expectedFullApkSha256 = generated.newApkInfo.apkSha256,
            expectedSigningCertSha256 = null,
            targetVersionName = "2.9.0",
            targetVersionCode = 11,
            installedVersionCodeOverride = 10
        )

        assertTrue(verification.isValid)
        assertEquals(11, verification.versionCode)
        assertEquals(SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE, verification.packageName)
        assertEquals(generated.newApkInfo.apkSha256, BsDiffEngine.sha256File(stagedFinal))
        assertEquals("Installed base APK must remain completely untouched", oldApkShaBefore, BsDiffEngine.sha256File(oldApk))

        val dlState = downloader.state.value
        assertEquals(UpdateDeliveryMethod.DELTA_PATCH, dlState.deliveryMethod)
        assertTrue(
            dlState.phase == ApkUpdateDownloadPhase.READY_TO_INSTALL ||
                dlState.phase == ApkUpdateDownloadPhase.PERMISSION_REQUIRED
        )
        assertEquals(stagedFinal.absolutePath, dlState.verifiedApkPath)
    }

    @Test
    fun fullApkFallback_handlesMissingOldApkChecksumMismatchOversizedPatchAndCorruptPatch() {
        val workDir = tempFolder.newFolder("fallback_e2e")
        val archiveDir = File(workDir, "release-archive")
        val outDir = File(workDir, "out")

        // Case 1: No previous APK available -> automatic Full APK delivery
        val newApk = createSyntheticApk(
            targetFile = File(workDir, "msplayer_v11_only.apk"),
            versionCode = 11,
            versionName = "2.9.0",
            sharedPayloadSeed = deterministicPayload(40 * 1024),
            tailPatchBytes = "ONLY_V11".toByteArray()
        )
        val fullOnlyPkg = DeltaPatchGenerator.generateAndVerifyPackage(
            previousApkFile = null,
            newApkFile = newApk,
            outputDir = outDir,
            releaseArchiveDir = archiveDir,
            fullApkUrl = "https://drive.google.com/file/d/FULL_APK_V11_FILE_ID/view",
            patchDownloadUrl = "https://drive.google.com/file/d/PATCH_UNUSED/view",
            releaseNotes = "Full APK fallback test"
        ).getOrThrow()
        assertEquals(UpdateDeliveryMethod.FULL_APK_ONLY, fullOnlyPkg.deliveryMethod)
        assertTrue(fullOnlyPkg.manifest.patches.isEmpty())

        // Case 2: Manifest has a delta patch, test selectUpdatePlan fallback reasons separately
        val sampleManifest = SmartUpdateManifest(
            updateId = "update_v11",
            packageId = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            targetVersionCode = 11,
            targetVersionName = "2.9.0",
            publishStatus = UpdatePublishStatus.PUBLISHED,
            fullApkUrl = "https://drive.google.com/file/d/FULL_APK_V11_FILE_ID/view",
            fullApkSha256 = "a".repeat(64),
            fullApkSizeBytes = 10_000_000L,
            patches = listOf(
                DeltaPatchEntry(
                    fromVersionCode = 10,
                    fromVersionName = "2.8.0",
                    baseApkSha256 = "b".repeat(64),
                    patchUrl = "https://drive.google.com/file/d/PATCH_V10_V11_ID/view",
                    patchSha256 = "c".repeat(64),
                    patchSizeBytes = 1_500_000L
                )
            )
        )

        // 2a. Base APK SHA-256 mismatch -> FULL_APK_FALLBACK
        val mismatchPlan = ApkBinaryInspector.selectUpdatePlan(
            installedPackage = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            installedVersionCode = 10,
            installedApkSha256 = "d".repeat(64),
            manifest = sampleManifest
        )
        assertEquals(UpdateDeliveryMethod.FULL_APK_FALLBACK, mismatchPlan.deliveryMethod)

        // 2b. Old versionCode without patch (v9 -> v11) -> FULL_APK_FALLBACK
        val noVersionPatchPlan = ApkBinaryInspector.selectUpdatePlan(
            installedPackage = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            installedVersionCode = 9,
            installedApkSha256 = "b".repeat(64),
            manifest = sampleManifest
        )
        assertEquals(UpdateDeliveryMethod.FULL_APK_FALLBACK, noVersionPatchPlan.deliveryMethod)

        // 2c. Oversized delta patch (>= full APK size) -> FULL_APK_FALLBACK
        val oversizedPatchManifest = sampleManifest.copy(
            patches = listOf(sampleManifest.patches.first().copy(patchSizeBytes = 11_000_000L))
        )
        val oversizedPlan = ApkBinaryInspector.selectUpdatePlan(
            installedPackage = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            installedVersionCode = 10,
            installedApkSha256 = "b".repeat(64),
            manifest = oversizedPatchManifest
        )
        assertEquals(UpdateDeliveryMethod.FULL_APK_FALLBACK, oversizedPlan.deliveryMethod)

        // Case 3: Corrupted delta patch fails integrity check without damaging base APK or staging final file
        val sharedDex = deterministicPayload(48 * 1024, salt = 9)
        val v10Apk = createSyntheticApk(
            targetFile = File(workDir, "v10_base.apk"),
            versionCode = 10,
            versionName = "2.8.0",
            sharedPayloadSeed = sharedDex,
            tailPatchBytes = "BASE_V10".toByteArray()
        )
        val v11Apk = createSyntheticApk(
            targetFile = File(workDir, "v11_target.apk"),
            versionCode = 11,
            versionName = "2.9.0",
            sharedPayloadSeed = sharedDex,
            tailPatchBytes = "TARGET_V11".toByteArray()
        )
        val corruptPatch = File(workDir, "corrupt.mspatch")
        BsDiffEngine.createPatch(
            oldFile = v10Apk,
            newFile = v11Apk,
            outPatchFile = corruptPatch,
            packageId = SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE,
            fromVersionCode = 10,
            toVersionCode = 11
        )

        // Tamper patch bytes
        val bytes = corruptPatch.readBytes()
        bytes[bytes.size - 5] = (bytes[bytes.size - 5].toInt() xor 0xFF).toByte()
        corruptPatch.writeBytes(bytes)

        val baseShaBefore = BsDiffEngine.sha256File(v10Apk)
        val finalStaged = File(workDir, "should_not_exist.apk")
        val downloader = NoticeApkUpdateDownloader(context)
        val failure = runCatching {
            downloader.applyReconstructAndStageDeltaPatch(
                patchFile = corruptPatch,
                installedBaseApk = v10Apk,
                reconstructedTemp = File(workDir, "bad_temp.apk"),
                finalFile = finalStaged,
                expectedPatchSha256 = "e".repeat(64), // expected digest will fail immediately
                expectedFullApkSha256 = BsDiffEngine.sha256File(v11Apk),
                expectedSigningCertSha256 = null,
                targetVersionName = "2.9.0",
                targetVersionCode = 11,
                installedVersionCodeOverride = 10
            )
        }
        assertTrue(failure.isFailure)
        assertFalse(finalStaged.exists())
        assertEquals(baseShaBefore, BsDiffEngine.sha256File(v10Apk))
    }

    @Test
    fun ownerControlsSettingsNoticeEvaluationAndAdminShareLink_enforcedProperly() {
        val ownerManager = OwnerUpdateControlManager(context)
        val validSha = "0123456789abcdef".repeat(4)

        val nextCode = BuildConfig.VERSION_CODE + 1
        // Reject versionCode <= installed
        val badReport = ownerManager.validatePackageBeforePublish(
            targetVersionName = "2.9.0",
            targetVersionCode = BuildConfig.VERSION_CODE,
            fullApkUrl = "https://drive.google.com/file/d/VALID_FILE_ID_12345/view",
            fullApkSha256 = validSha,
            fullApkSizeBytes = 20_000_000L,
            signingCertSha256 = "",
            fromVersionCode = null,
            baseApkSha256 = "",
            patchUrl = "",
            patchSha256 = "",
            patchSizeBytes = 0L,
            installedVersionCode = BuildConfig.VERSION_CODE
        )
        assertFalse(badReport.isValid)

        // Build and publish verified release with delta patch
        val built = ownerManager.buildValidatedUpdateRelease(
            targetVersionName = "2.10.0",
            targetVersionCode = nextCode,
            fullApkUrl = "https://drive.google.com/file/d/VALID_FULL_APK_ID_999/view",
            fullApkSha256 = validSha,
            fullApkSizeBytes = 20_000_000L,
            signingCertSha256 = "",
            fromVersionCode = BuildConfig.VERSION_CODE,
            fromVersionName = BuildConfig.VERSION_NAME,
            baseApkSha256 = validSha,
            patchUrl = "https://drive.google.com/file/d/VALID_PATCH_ID_888/view",
            patchSha256 = validSha,
            patchSizeBytes = 2_000_000L,
            releaseNotes = "Verified delta release",
            publishStatus = UpdatePublishStatus.PUBLISHED,
            installedVersionCode = BuildConfig.VERSION_CODE
        )
        assertTrue(built.isSuccess)
        assertEquals(1, ownerManager.state.value.patchHistory.size)
        assertEquals(1, ownerManager.state.value.updateHistory.size)

        // Pause & Disable transitions
        ownerManager.updatePublishStatus(UpdatePublishStatus.PAUSED)
        assertEquals(UpdatePublishStatus.PAUSED, ownerManager.state.value.activePublishStatus)
        ownerManager.updatePublishStatus(UpdatePublishStatus.PUBLISHED)
        assertEquals(UpdatePublishStatus.PUBLISHED, ownerManager.state.value.activePublishStatus)

        // Settings "Check for Updates" tied strictly to Google Drive Notice status
        val noticeManager = AppNoticeManager(context)
        val publishedNotice = RemoteAppNotice(
            noticeId = "update_v$nextCode",
            enabled = true,
            title = "MS Player v2.10.0",
            message = "Update ready",
            type = NoticeType.UPDATE.wireValue,
            latestVersion = "2.10.0",
            versionCode = nextCode,
            downloadUrl = "https://drive.google.com/file/d/VALID_FULL_APK_ID_999/view",
            publishStatus = UpdatePublishStatus.PUBLISHED
        )
        val pausedNotice = publishedNotice.copy(publishStatus = UpdatePublishStatus.PAUSED)
        val pubCheck = noticeManager.evaluateUpdateNoticeAvailability(publishedNotice)
        assertTrue(pubCheck.first)
        val pausedCheck = noticeManager.evaluateUpdateNoticeAvailability(pausedNotice)
        assertFalse(pausedCheck.first)
        val nullCheck = noticeManager.evaluateUpdateNoticeAvailability(null)
        assertFalse(nullCheck.first)

        // Admin-only Public Share Link control
        val shareManager = AppShareManager(context)
        assertFalse(shareManager.state.value.hasPublicShareLink)
        assertTrue(shareManager.saveCustomShareLink("https://drive.google.com/file/d/PUBLIC_SHARE_123/view"))
        assertTrue(shareManager.state.value.hasPublicShareLink)
        shareManager.resetShareLinkToDefault()
        assertFalse(shareManager.state.value.hasPublicShareLink)
    }
}
