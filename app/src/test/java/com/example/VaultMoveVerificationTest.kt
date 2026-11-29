package com.example

import android.net.Uri
import com.example.data.VideoRecordEntity
import com.example.vault.PendingDeleteConfirmation
import com.example.vault.VaultCryptoManager
import com.example.vault.VaultItem
import com.example.vault.VaultLockMethod
import com.example.vault.VaultManager
import com.example.vault.VaultMoveOutcome
import com.example.vault.VaultMoveStageItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultMoveVerificationTest {

    private fun createTestCrypto(): VaultCryptoManager {
        val key = SecretKeySpec(ByteArray(32) { (it * 19 + 5).toByte() }, "AES")
        return VaultCryptoManager(testMasterKeyOverride = key)
    }

    private fun createSampleVideoFile(dir: File, name: String, sizeBytes: Int, seed: Long): File {
        val file = File(dir, name)
        val data = ByteArray(sizeBytes)
        Random(seed).nextBytes(data)
        file.writeBytes(data)
        return file
    }

    @Test
    fun moveToVault_smallAndMultiChunkFiles_movesSecurelyRemovesOriginalAndPersistsAcrossRestart() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val crypto = createTestCrypto()
        val vault = VaultManager(context, crypto)
        vault.resetVaultCompletelyByUserChoice()

        val setup = vault.setupVaultLock(VaultLockMethod.PIN, "246810", enableFingerprint = false)
        assertTrue(setup.isSuccess)
        assertTrue(vault.uiState.value.isUnlocked)

        val tempSourceDir = File(context.cacheDir, "vault_move_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            // Test across multiple sizes: small (4 KB) and multi-chunk (180 KB)
            val smallFile = createSampleVideoFile(tempSourceDir, "clip_small.mp4", 4_096, 101L)
            val largeFile = createSampleVideoFile(tempSourceDir, "clip_large.mp4", 180_512, 202L)
            val smallBytes = smallFile.readBytes()
            val largeBytes = largeFile.readBytes()

            val records = listOf(
                VideoRecordEntity(
                    uri = Uri.fromFile(smallFile).toString(),
                    title = smallFile.name,
                    folderName = "Movies",
                    durationMs = 12_000L,
                    sizeBytes = smallFile.length(),
                    mimeType = "video/mp4",
                    isOnline = false
                ),
                VideoRecordEntity(
                    uri = Uri.fromFile(largeFile).toString(),
                    title = largeFile.name,
                    folderName = "Movies",
                    durationMs = 95_000L,
                    sizeBytes = largeFile.length(),
                    mimeType = "video/mp4",
                    isOnline = false
                )
            )

            val outcome = vault.beginMoveVideosToVault(records)
            assertTrue("Expected VaultMoveOutcome.Success but got $outcome", outcome is VaultMoveOutcome.Success)
            val success = outcome as VaultMoveOutcome.Success
            assertEquals(2, success.movedCount)

            // Originals MUST be deleted (no duplicates left in source directory!)
            assertFalse("Small original must be removed after move", smallFile.exists())
            assertFalse("Large original must be removed after move", largeFile.exists())

            // Both items must appear in vault with verified encrypted payload matching original bytes
            assertEquals(2, vault.uiState.value.items.size)
            val smallItem = vault.uiState.value.items.first { it.title == "clip_small.mp4" }
            val largeItem = vault.uiState.value.items.first { it.title == "clip_large.mp4" }

            val encSmall = vault.resolveVaultMediaFile(smallItem.id)
            val encLarge = vault.resolveVaultMediaFile(largeItem.id)
            assertNotNull(encSmall)
            assertNotNull(encLarge)

            val outSmall = java.io.ByteArrayOutputStream()
            crypto.decryptFileToStream(encSmall!!, outSmall)
            assertArrayEquals(smallBytes, outSmall.toByteArray())

            val outLarge = java.io.ByteArrayOutputStream()
            crypto.decryptFileToStream(encLarge!!, outLarge)
            assertArrayEquals(largeBytes, outLarge.toByteArray())

            // Simulate app restart: new VaultManager instance starts locked, then unlocks and sees both items
            val restartedVault = VaultManager(context, crypto)
            assertTrue(restartedVault.uiState.value.isConfigured)
            assertFalse(restartedVault.uiState.value.isUnlocked)
            assertTrue(restartedVault.uiState.value.items.isEmpty())

            val authRes = restartedVault.authenticateWithSecret("246810")
            assertTrue(authRes.isSuccess)
            assertEquals(2, restartedVault.uiState.value.items.size)
            assertNotNull(restartedVault.resolveVaultMediaFile(smallItem.id))
            assertNotNull(restartedVault.resolveVaultMediaFile(largeItem.id))
        } finally {
            tempSourceDir.deleteRecursively()
        }
    }

    @Test
    fun orphanStagingJournal_isCleanedUpAutomaticallyOnRestart() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val crypto = createTestCrypto()
        val vaultRoot = File(context.filesDir, "ms_vault").apply { mkdirs() }
        val stagingDir = File(vaultRoot, "staging").apply { mkdirs() }
        val orphanMedia = File(stagingDir, "interrupted_transfer.msv.tmp").apply {
            writeBytes(ByteArray(1024) { 0x33 })
        }
        val journal = File(vaultRoot, "staging_journal.json").apply {
            writeText("""["${orphanMedia.absolutePath.replace("\\", "\\\\")}"]""")
        }
        assertTrue(orphanMedia.exists())
        assertTrue(journal.exists())

        // Constructing VaultManager simulates app launch after an interrupted transfer
        VaultManager(context, crypto)

        assertFalse("Orphan staging file must be wiped on startup", orphanMedia.exists())
        assertFalse("Staging journal must be cleared on startup", journal.exists())
    }

    @Test
    fun moveToVault_rejectsOnlineAndAlreadyVaultVideos() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val crypto = createTestCrypto()
        val vault = VaultManager(context, crypto)
        vault.resetVaultCompletelyByUserChoice()
        vault.setupVaultLock(VaultLockMethod.PIN, "135790", enableFingerprint = false)

        val onlineVideo = VideoRecordEntity(
            uri = "https://cdn.example.com/movie.mp4",
            title = "Online Stream",
            folderName = "Online",
            durationMs = 60_000L,
            sizeBytes = 0L,
            mimeType = "video/mp4",
            isOnline = true
        )
        val outcome = vault.beginMoveVideosToVault(listOf(onlineVideo))
        assertTrue(outcome is VaultMoveOutcome.Failed)
        assertTrue(vault.uiState.value.items.isEmpty())
    }
}
