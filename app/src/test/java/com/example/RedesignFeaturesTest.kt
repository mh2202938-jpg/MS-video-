package com.example

import com.example.data.StorageDeleteOutcome
import com.example.data.StorageFileDeleter
import com.example.downloader.VideoDownloadManager
import com.example.transfer.PairingPayload
import com.example.transfer.TransferProtocol
import com.example.transfer.TransferTransport
import com.example.ui.theme.AppThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RedesignFeaturesTest {

    @Test
    fun transferProtocol_qrPairingUriRoundTripAndNonMsPlayerRejection() {
        val original = PairingPayload(
            deviceName = "Pixel 9 Pro",
            hostAddress = "192.168.43.1",
            port = 48921,
            pairingToken = "K9M2QX",
            transport = TransferTransport.WIFI_DIRECT,
            bluetoothAddress = null
        )

        val uri = TransferProtocol.encodePairingUri(original)
        assertTrue(uri.startsWith("msplayer://pair"))

        val parsed = TransferProtocol.parsePairingUri(uri)
        assertNotNull(parsed)
        assertEquals(TransferProtocol.APP_PROTOCOL_MAGIC, parsed!!.appMagic)
        assertEquals("Pixel 9 Pro", parsed.deviceName)
        assertEquals("192.168.43.1", parsed.hostAddress)
        assertEquals(48921, parsed.port)
        assertEquals("K9M2QX", parsed.pairingToken)
        assertEquals(TransferTransport.WIFI_DIRECT, parsed.transport)

        // Reject arbitrary non-MS-Player QR codes and wrong protocol magic
        assertNull(TransferProtocol.parsePairingUri("https://example.com/share"))
        assertNull(TransferProtocol.parsePairingUri("msplayer://pair?magic=OTHER_APP&host=192.168.1.2&port=48921&token=ABCDEF"))
        assertNull(TransferProtocol.parsePairingUri("msplayer://pair?magic=MS_PLAYER_TRANSFER_V1&host=192.168.1.2&port=80&token=ABCDEF"))
    }

    @Test
    fun transferProtocol_pairingTokenVerificationIsConstantTimeAndCaseInsensitive() {
        val token = TransferProtocol.generatePairingToken(6)
        assertEquals(6, token.length)
        assertTrue(TransferProtocol.verifyPairingToken(token, token.lowercase()))
        assertFalse(TransferProtocol.verifyPairingToken(token, "WRONG1"))
        assertFalse(TransferProtocol.verifyPairingToken(token, ""))
    }

    @Test
    fun transferProtocol_sanitizesPathTraversalFilenames() {
        val evil = "../../system/etc/passwd"
        val safe = TransferProtocol.sanitizeIncomingFileName(evil)
        assertFalse(safe.contains(".."))
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains("\\"))
        assertEquals("passwd", safe)

        val nested = "..\\..\\Movies\\My Movie (4K).mp4"
        val safeNested = TransferProtocol.sanitizeIncomingFileName(nested)
        assertFalse(safeNested.contains(".."))
        assertFalse(safeNested.contains("\\"))
        assertTrue(safeNested.endsWith(".mp4"))
    }

    @Test
    fun transferProtocol_formatsRealSpeedAndEtaAccurately() {
        assertEquals("0.00 MB/s", TransferProtocol.formatSpeedMbps(0L))
        assertEquals("25.00 MB/s", TransferProtocol.formatSpeedMbps(25L * 1024L * 1024L))
        assertEquals("0.50 MB/s", TransferProtocol.formatSpeedMbps(512L * 1024L))
        assertEquals("64 KB/s", TransferProtocol.formatSpeedMbps(64L * 1024L))
        assertEquals("--:--", TransferProtocol.formatEta(-1L))
        assertEquals("01:05", TransferProtocol.formatEta(65L))
        assertEquals("1:01:01", TransferProtocol.formatEta(3661L))
        assertEquals(10L, TransferProtocol.computeEtaSeconds(100_000L, 10_000L))
    }

    @Test
    fun videoDownloadManager_enforcesLegalDirectHttpLinksAndBlocksDrm() {
        assertTrue(VideoDownloadManager.checkDownloadEligibility("https://cdn.example.com/sample.mp4").canDownload)
        assertTrue(VideoDownloadManager.checkDownloadEligibility("http://media.example.com/clip.mkv").canDownload)

        // Block DRM hints, HLS/DASH adaptive manifests, and non-HTTP schemes
        assertFalse(VideoDownloadManager.checkDownloadEligibility("https://drm.example.com/widevine/video.mp4").canDownload)
        assertFalse(VideoDownloadManager.checkDownloadEligibility("https://cdn.example.com/live/stream.m3u8").canDownload)
        assertFalse(VideoDownloadManager.checkDownloadEligibility("https://cdn.example.com/vod/manifest.mpd").canDownload)
        assertFalse(VideoDownloadManager.checkDownloadEligibility("file:///sdcard/video.mp4").canDownload)
        assertFalse(VideoDownloadManager.checkDownloadEligibility("").canDownload)

        val cleanName = VideoDownloadManager.sanitizeFileName("../bad/path/My Clip")
        assertFalse(cleanName.contains(".."))
        assertFalse(cleanName.contains("/"))
        assertTrue(cleanName.endsWith(".mp4"))
    }

    @Test
    fun storageFileDeleter_protectsEncryptedVaultVideosFromNormalDeletion() {
        val context = RuntimeEnvironment.getApplication()
        val outcome = StorageFileDeleter.deleteOriginalStorageFile(
            context = context,
            uriString = "msvault://item_secret_123",
            title = "Private Clip.mp4"
        )
        assertTrue(outcome is StorageDeleteOutcome.Failed)
    }

    @Test
    fun themePreset_mapsAllFivePresetsSafely() {
        assertEquals(AppThemePreset.OBSIDIAN_VIOLET, AppThemePreset.fromCode("obsidian_violet"))
        assertEquals(AppThemePreset.MIDNIGHT_CYAN, AppThemePreset.fromCode("midnight_cyan"))
        assertEquals(AppThemePreset.ROYAL_INDIGO, AppThemePreset.fromCode("royal_indigo"))
        assertEquals(AppThemePreset.EMERALD_DARK, AppThemePreset.fromCode("emerald_dark"))
        assertEquals(AppThemePreset.DAYLIGHT_CLEAN, AppThemePreset.fromCode("daylight_clean"))
        assertEquals(AppThemePreset.OBSIDIAN_VIOLET, AppThemePreset.fromCode("unknown"))
    }
}
