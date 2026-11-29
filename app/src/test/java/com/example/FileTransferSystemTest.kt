package com.example

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.example.data.TransferHistoryEntity
import com.example.transfer.DiscoveredMsPeer
import com.example.transfer.DuplicateFilePolicy
import com.example.transfer.FileTransferStatus
import com.example.transfer.MsFileTransferManager
import com.example.transfer.TransferItemDescriptor
import com.example.transfer.TransferProtocol
import com.example.transfer.TransferProtocol.toHexLower
import com.example.transfer.TransferStage
import com.example.transfer.TransferTransport
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FileTransferSystemTest {

    private lateinit var context: Context
    private lateinit var sourceDir: File
    private lateinit var senderManager: MsFileTransferManager
    private lateinit var receiverManager: MsFileTransferManager
    private val senderHistory = Collections.synchronizedList(mutableListOf<TransferHistoryEntity>())
    private val receiverHistory = Collections.synchronizedList(mutableListOf<TransferHistoryEntity>())

    @Before
    fun setup() {
        context = RuntimeEnvironment.getApplication()
        sourceDir = File(context.cacheDir, "test_transfer_src").apply {
            deleteRecursively()
            mkdirs()
        }
        File(context.cacheDir, "ms_transfer_staging").deleteRecursively()
        @Suppress("DEPRECATION")
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "MS Player Received").deleteRecursively()
        @Suppress("DEPRECATION")
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "MS Player Received").deleteRecursively()

        senderHistory.clear()
        receiverHistory.clear()

        senderManager = MsFileTransferManager(
            context = context,
            onRecordHistory = { senderHistory.add(it) },
            onReceivedFileCommitted = {}
        )
        receiverManager = MsFileTransferManager(
            context = context,
            onRecordHistory = { receiverHistory.add(it) },
            onReceivedFileCommitted = {}
        )
    }

    @After
    fun teardown() {
        runCatching { senderManager.shutdown() }
        runCatching { receiverManager.shutdown() }
        sourceDir.deleteRecursively()
        File(context.cacheDir, "ms_transfer_staging").deleteRecursively()
    }

    private fun createSampleMediaFile(name: String, sizeBytes: Int, seed: Int): File {
        val file = File(sourceDir, name)
        val bytes = ByteArray(sizeBytes) { idx -> ((idx * 31 + seed) and 0xFF).toByte() }
        file.writeBytes(bytes)
        return file
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(file.readBytes())
        return md.digest().toHexLower()
    }

    private fun waitUntil(timeoutMs: Long = 10_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(35L)
        }
        throw AssertionError("Timed out after ${timeoutMs}ms waiting for condition")
    }

    private fun startReceiverAndAwaitPort(): Pair<Int, String> {
        receiverManager.startReceivingMode()
        waitUntil {
            receiverManager.state.value.isReceivingServerActive &&
                receiverManager.state.value.activePort > 0 &&
                receiverManager.state.value.pairingToken.isNotBlank()
        }
        val st = receiverManager.state.value
        return st.activePort to st.pairingToken
    }

    private fun approveIncomingWhenArrives() {
        waitUntil { receiverManager.state.value.incomingRequest != null }
        receiverManager.respondToIncomingRequest(true)
    }

    @Test
    fun protocolHelpers_validateAndPreserveVideoAndAudioExtensions() {
        val formats = listOf(
            "movie.mp4" to "video/mp4",
            "cinema.mkv" to "video/x-matroska",
            "clip.avi" to "video/x-msvideo",
            "camera.mov" to "video/quicktime",
            "song.mp3" to "audio/mpeg",
            "lossless.wav" to "audio/wav",
            "track.m4a" to "audio/mp4",
            "voice.aac" to "audio/aac",
            "studio.flac" to "audio/flac"
        )
        formats.forEach { (name, mime) ->
            assertTrue("Should support $name ($mime)", TransferProtocol.isSupportedTransferMedia(name, mime))
            assertEquals(name, TransferProtocol.resolveSafeMediaFileName(name, mime))
        }

        // Title missing extension still gets exact format suffix from MIME
        assertEquals("My_Favorite_Song.flac", TransferProtocol.resolveSafeMediaFileName("My_Favorite_Song", "audio/flac"))
        assertEquals("Holiday_Clip.mkv", TransferProtocol.resolveSafeMediaFileName("Holiday_Clip", "video/x-matroska"))
        assertFalse(TransferProtocol.isSupportedTransferMedia("malware.exe", "application/octet-stream"))
    }

    @Test
    fun loopbackTransfer_mixedVideoAndAudioBatch_completesWithExactSha256() {
        val (port, token) = startReceiverAndAwaitPort()

        val v1 = createSampleMediaFile("action_clip.mp4", 96 * 1024, 1)
        val v2 = createSampleMediaFile("trailer_hd.mkv", 140 * 1024, 2)
        val a1 = createSampleMediaFile("anthem_mix.mp3", 72 * 1024, 3)
        val a2 = createSampleMediaFile("master_audio.flac", 128 * 1024, 4)
        val srcFiles = listOf(v1, v2, a1, a2)

        val descriptors = listOf(
            TransferItemDescriptor(Uri.fromFile(v1).toString(), v1.name, v1.length(), "video/mp4"),
            TransferItemDescriptor(Uri.fromFile(v2).toString(), v2.name, v2.length(), "video/x-matroska"),
            TransferItemDescriptor(Uri.fromFile(a1).toString(), a1.name, a1.length(), "audio/mpeg"),
            TransferItemDescriptor(Uri.fromFile(a2).toString(), a2.name, a2.length(), "audio/flac")
        )

        val peer = DiscoveredMsPeer(
            id = "test_loopback",
            deviceName = "Receiver Phone",
            hostAddress = "127.0.0.1",
            port = port,
            transport = TransferTransport.LOCAL_WIFI,
            pairingToken = token
        )

        senderManager.sendFilesToPeer(peer, descriptors, token)
        approveIncomingWhenArrives()

        waitUntil(15_000L) {
            senderManager.state.value.activeSession.stage == TransferStage.COMPLETED &&
                receiverManager.state.value.activeSession.stage == TransferStage.COMPLETED
        }

        val txSession = senderManager.state.value.activeSession
        val rxSession = receiverManager.state.value.activeSession
        assertEquals(4, txSession.verifiedCount)
        assertEquals(4, rxSession.verifiedCount)
        assertEquals(100, txSession.progressPercent)
        assertEquals(100, rxSession.progressPercent)
        assertTrue(txSession.fileItems.all { it.status == FileTransferStatus.COMPLETED })
        assertTrue(rxSession.fileItems.all { it.status == FileTransferStatus.COMPLETED })
        assertTrue(rxSession.savedFolderSummary.contains("Movies/MS Player Received"))
        assertTrue(rxSession.savedFolderSummary.contains("Music/MS Player Received"))

        // Verify actual saved bytes + SHA-256 on disk
        assertEquals(4, receiverHistory.size)
        for (src in srcFiles) {
            val hist = receiverHistory.firstOrNull { it.fileName == src.name }
            assertNotNull("History entry missing for ${src.name}", hist)
            val savedFile = File(Uri.parse(hist!!.savedUri).path!!)
            assertTrue("Saved file missing: ${savedFile.absolutePath}", savedFile.exists())
            assertEquals(src.length(), savedFile.length())
            assertEquals(sha256(src), sha256(savedFile))
        }
    }

    @Test
    fun loopbackTransfer_largeMultiChunkVideo_streamsCleanlyWithoutCorruption() {
        val (port, token) = startReceiverAndAwaitPort()
        // 2.2 MB file (multiple 512 KB chunks)
        val largeVideo = createSampleMediaFile("ultra_4k_sample.mov", 2_200_000, 77)
        val desc = TransferItemDescriptor(
            uri = Uri.fromFile(largeVideo).toString(),
            fileName = largeVideo.name,
            sizeBytes = largeVideo.length(),
            mimeType = "video/quicktime"
        )
        val peer = DiscoveredMsPeer("p1", "Target", "127.0.0.1", port, TransferTransport.WIFI_DIRECT, token)

        senderManager.sendFilesToPeer(peer, listOf(desc), token)
        approveIncomingWhenArrives()

        waitUntil(20_000L) {
            senderManager.state.value.activeSession.stage == TransferStage.COMPLETED &&
                receiverManager.state.value.activeSession.stage == TransferStage.COMPLETED
        }

        val hist = receiverHistory.single()
        val saved = File(Uri.parse(hist.savedUri).path!!)
        assertEquals(largeVideo.length(), saved.length())
        assertEquals(sha256(largeVideo), sha256(saved))
    }

    @Test
    fun loopbackTransfer_resumesFromExistingPartOffset_andVerifiesFullSha256() {
        val (port, token) = startReceiverAndAwaitPort()
        val fullAudio = createSampleMediaFile("symphony_live.wav", 1_024_000, 19)

        // Pre-populate deterministic `.part` staging file with first 400,000 bytes (simulating mid-transfer drop)
        val stagingDir = File(context.cacheDir, "ms_transfer_staging").apply { mkdirs() }
        val partKey = TransferProtocol.stagingKeyForFile(fullAudio.name, fullAudio.length())
        val partFile = File(stagingDir, "rx_${partKey}.part")
        val prefixLen = 400_000
        partFile.writeBytes(fullAudio.readBytes().copyOfRange(0, prefixLen))

        val desc = TransferItemDescriptor(
            uri = Uri.fromFile(fullAudio).toString(),
            fileName = fullAudio.name,
            sizeBytes = fullAudio.length(),
            mimeType = "audio/wav"
        )
        val peer = DiscoveredMsPeer("p2", "ResumePeer", "127.0.0.1", port, TransferTransport.LOCAL_WIFI, token)

        senderManager.sendFilesToPeer(peer, listOf(desc), token)
        approveIncomingWhenArrives()

        waitUntil(15_000L) {
            senderManager.state.value.activeSession.stage == TransferStage.COMPLETED &&
                receiverManager.state.value.activeSession.stage == TransferStage.COMPLETED
        }

        val txSession = senderManager.state.value.activeSession
        val rxSession = receiverManager.state.value.activeSession
        assertEquals(1, txSession.resumedCount)
        assertEquals(1, rxSession.resumedCount)
        assertEquals(prefixLen.toLong(), txSession.fileItems.single().resumedFromBytes)
        assertEquals(1, rxSession.verifiedCount)

        val saved = File(Uri.parse(receiverHistory.single().savedUri).path!!)
        assertEquals(fullAudio.length(), saved.length())
        assertEquals(sha256(fullAudio), sha256(saved))
    }

    @Test
    fun loopbackTransfer_duplicatePolicies_skipRenameAndReplaceWorkCorrectly() {
        val (port, token) = startReceiverAndAwaitPort()
        val peer = DiscoveredMsPeer("p3", "DupPeer", "127.0.0.1", port, TransferTransport.HOTSPOT, token)

        val originalSong = createSampleMediaFile("duplicate_hit.mp3", 48_000, 5)
        val updatedSong = createSampleMediaFile("duplicate_hit_new.mp3", 64_000, 99)

        // First transfer puts duplicate_hit.mp3 into Music/MS Player Received
        senderManager.sendFilesToPeer(
            peer,
            listOf(TransferItemDescriptor(Uri.fromFile(originalSong).toString(), "duplicate_hit.mp3", originalSong.length(), "audio/mpeg")),
            token
        )
        approveIncomingWhenArrives()
        waitUntil { receiverManager.state.value.activeSession.stage == TransferStage.COMPLETED }
        val originalSavedPath = Uri.parse(receiverHistory.first().savedUri).path!!
        val originalSha = sha256(originalSong)

        // 1) SKIP policy: keep original untouched and skip transfer
        receiverManager.setDuplicatePolicy(DuplicateFilePolicy.SKIP)
        senderManager.sendFilesToPeer(
            peer,
            listOf(TransferItemDescriptor(Uri.fromFile(updatedSong).toString(), "duplicate_hit.mp3", updatedSong.length(), "audio/mpeg")),
            token
        )
        approveIncomingWhenArrives()
        waitUntil { senderManager.state.value.activeSession.stage == TransferStage.COMPLETED }
        assertEquals(1, senderManager.state.value.activeSession.skippedCount)
        assertEquals(originalSha, sha256(File(originalSavedPath)))

        // 2) RENAME policy: save second file as "duplicate_hit (1).mp3"
        receiverManager.setDuplicatePolicy(DuplicateFilePolicy.RENAME)
        senderManager.sendFilesToPeer(
            peer,
            listOf(TransferItemDescriptor(Uri.fromFile(updatedSong).toString(), "duplicate_hit.mp3", updatedSong.length(), "audio/mpeg")),
            token
        )
        approveIncomingWhenArrives()
        waitUntil {
            receiverManager.state.value.activeSession.stage == TransferStage.COMPLETED &&
                receiverHistory.size == 2
        }
        val renamedEntry = receiverHistory.last()
        assertEquals("duplicate_hit (1).mp3", renamedEntry.fileName)
        assertEquals(sha256(updatedSong), sha256(File(Uri.parse(renamedEntry.savedUri).path!!)))
        assertEquals(originalSha, sha256(File(originalSavedPath)))

        // 3) REPLACE policy: overwrite existing duplicate_hit.mp3
        receiverManager.setDuplicatePolicy(DuplicateFilePolicy.REPLACE)
        senderManager.sendFilesToPeer(
            peer,
            listOf(TransferItemDescriptor(Uri.fromFile(updatedSong).toString(), "duplicate_hit.mp3", updatedSong.length(), "audio/mpeg")),
            token
        )
        approveIncomingWhenArrives()
        waitUntil {
            receiverManager.state.value.activeSession.stage == TransferStage.COMPLETED &&
                receiverHistory.size == 3
        }
        assertEquals(sha256(updatedSong), sha256(File(originalSavedPath)))
    }

    @Test
    fun securityAndValidation_rejectsWrongTokenAndUnsupportedExtension_andSupportsDisconnectResume() {
        val (port, token) = startReceiverAndAwaitPort()
        val video = createSampleMediaFile("valid.mp4", 32_768, 12)
        val desc = TransferItemDescriptor(Uri.fromFile(video).toString(), video.name, video.length(), "video/mp4")

        // 1) Wrong pairing code rejected by receiver
        val wrongPeer = DiscoveredMsPeer("p_bad", "Receiver", "127.0.0.1", port, TransferTransport.LOCAL_WIFI, "WRONG1")
        senderManager.sendFilesToPeer(wrongPeer, listOf(desc), "WRONG1")
        waitUntil { senderManager.state.value.activeSession.stage == TransferStage.REJECTED }

        // 2) Unsupported non-media file fails validation immediately with clear error
        val badFile = createSampleMediaFile("payload.apk", 1024, 1)
        val goodPeer = DiscoveredMsPeer("p_ok", "Receiver", "127.0.0.1", port, TransferTransport.LOCAL_WIFI, token)
        senderManager.sendFilesToPeer(
            goodPeer,
            listOf(TransferItemDescriptor(Uri.fromFile(badFile).toString(), badFile.name, badFile.length(), "application/vnd.android.package-archive")),
            token
        )
        assertEquals(TransferStage.FAILED, senderManager.state.value.activeSession.stage)
        assertTrue(senderManager.state.value.activeSession.statusMessage.contains("Unsupported", ignoreCase = true))

        // 3) Unreachable port sets resumableTransfer so user can retry cleanly
        val deadPeer = DiscoveredMsPeer("p_dead", "OfflinePhone", "127.0.0.1", port + 150, TransferTransport.LOCAL_WIFI, token)
        senderManager.sendFilesToPeer(deadPeer, listOf(desc), token)
        waitUntil { senderManager.state.value.activeSession.stage == TransferStage.FAILED }
        assertNotNull(senderManager.state.value.resumableTransfer)
        assertEquals(1, senderManager.state.value.resumableTransfer!!.remainingFiles.size)
    }
}
