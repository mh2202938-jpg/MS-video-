package com.example

import com.example.sleepguard.SleepGuardManager
import com.example.sleepguard.SleepGuardState
import com.example.sleepguard.SleepGuardTimeFormatter
import com.example.vault.VaultCredentialValidator
import com.example.vault.VaultCryptoManager
import com.example.vault.VaultItem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.Random
import javax.crypto.spec.SecretKeySpec

class SleepGuardAndVaultTest {

    // --- 1. Smart Auto Pause & Sleep Guard State Machine ---

    @Test
    fun sleepGuard_intervalTicksOnlyWhilePlaying_andTriggersAutoPause() {
        SleepGuardManager.resetForTest(
            SleepGuardState(
                isEnabled = true,
                activeDurationHours = 2,
                intervalMinutes = 5,
                activeRemainingMs = 60_000L,
                intervalRemainingMs = 3_000L,
                isTimerPaused = false,
                isSleepGuardLocked = false,
                autoLockPlayerOnPause = true
            )
        )

        // When video is paused, active duration ticks down, but auto-pause interval MUST NOT tick!
        val pausedTick = SleepGuardManager.advanceTick(deltaMs = 1_000L, isPlayingNow = false)
        assertEquals(SleepGuardManager.TickOutcome.TICKED, pausedTick)
        assertEquals(59_000L, SleepGuardManager.state.value.activeRemainingMs)
        assertEquals(3_000L, SleepGuardManager.state.value.intervalRemainingMs)

        // When video is playing, both active duration and auto-pause interval count down
        assertEquals(SleepGuardManager.TickOutcome.TICKED, SleepGuardManager.advanceTick(1_000L, isPlayingNow = true))
        assertEquals(2_000L, SleepGuardManager.state.value.intervalRemainingMs)

        assertEquals(SleepGuardManager.TickOutcome.TICKED, SleepGuardManager.advanceTick(1_000L, isPlayingNow = true))
        assertEquals(1_000L, SleepGuardManager.state.value.intervalRemainingMs)

        // Reaching 0 triggers auto-pause immediately
        assertEquals(
            SleepGuardManager.TickOutcome.INTERVAL_TRIGGERED,
            SleepGuardManager.advanceTick(1_000L, isPlayingNow = true)
        )
        assertEquals(0L, SleepGuardManager.state.value.intervalRemainingMs)
    }

    @Test
    fun sleepGuard_activeDurationExpiryTurnsFeatureOff() {
        SleepGuardManager.resetForTest(
            SleepGuardState(
                isEnabled = true,
                activeDurationHours = 1,
                intervalMinutes = 30,
                activeRemainingMs = 2_000L,
                intervalRemainingMs = 60_000L,
                isTimerPaused = false,
                isSleepGuardLocked = true
            )
        )

        // While Sleep Guard locked, interval does not tick, active duration continues
        assertEquals(SleepGuardManager.TickOutcome.TICKED, SleepGuardManager.advanceTick(1_000L, isPlayingNow = true))
        assertEquals(60_000L, SleepGuardManager.state.value.intervalRemainingMs)
        assertEquals(1_000L, SleepGuardManager.state.value.activeRemainingMs)

        // When active duration expires, feature turns OFF automatically
        assertEquals(SleepGuardManager.TickOutcome.ACTIVE_EXPIRED, SleepGuardManager.advanceTick(1_000L, isPlayingNow = false))
        assertFalse(SleepGuardManager.state.value.isEnabled)
        assertFalse(SleepGuardManager.state.value.isSleepGuardLocked)
    }

    @Test
    fun sleepGuard_pausedTimerDoesNotTick() {
        SleepGuardManager.resetForTest(
            SleepGuardState(
                isEnabled = true,
                activeRemainingMs = 10_000L,
                intervalRemainingMs = 5_000L,
                isTimerPaused = true
            )
        )
        assertEquals(SleepGuardManager.TickOutcome.IDLE, SleepGuardManager.advanceTick(1_000L, isPlayingNow = true))
        assertEquals(10_000L, SleepGuardManager.state.value.activeRemainingMs)
        assertEquals(5_000L, SleepGuardManager.state.value.intervalRemainingMs)
        assertEquals("01:05:09", SleepGuardTimeFormatter.formatHms(3_909_000L))
    }

    // --- 2. Vault Credential Validators & Path Traversal Defense ---

    @Test
    fun vaultValidators_enforcePinPatternAndAlphabetPasswordRules() {
        // PIN: 6 to 16 digits
        assertNotNull(VaultCredentialValidator.validatePin("12345"))
        assertNotNull(VaultCredentialValidator.validatePin("12345678901234567"))
        assertNotNull(VaultCredentialValidator.validatePin("1234ab"))
        assertNull(VaultCredentialValidator.validatePin("123456"))
        assertNull(VaultCredentialValidator.validatePin("1234567890123456"))

        // Pattern: 4 to 9 unique dots (0..8)
        assertNotNull(VaultCredentialValidator.validatePattern(listOf(0, 1, 2)))
        assertNotNull(VaultCredentialValidator.validatePattern(listOf(0, 1, 1, 2)))
        assertNotNull(VaultCredentialValidator.validatePattern(listOf(0, 1, 2, 9)))
        assertNull(VaultCredentialValidator.validatePattern(listOf(0, 1, 4, 7, 8)))
        assertEquals("0-1-4-7", VaultCredentialValidator.encodePattern(listOf(0, 1, 4, 7)))

        // Alphabet Password: A-Z, a-z, optional 0-9, min 6 chars, at least 1 letter
        assertNotNull(VaultCredentialValidator.validateAlphabetPassword("Abc12"))
        assertNotNull(VaultCredentialValidator.validateAlphabetPassword("12345678"))
        assertNotNull(VaultCredentialValidator.validateAlphabetPassword("Secret!@"))
        assertNull(VaultCredentialValidator.validateAlphabetPassword("SecureVault"))
        assertNull(VaultCredentialValidator.validateAlphabetPassword("MyVault2026"))
    }

    @Test
    fun vaultUriIdExtractor_blocksPathTraversal() {
        assertNull(VaultItem.extractId("msvault://../secret"))
        assertNull(VaultItem.extractId("msvault://../../etc/passwd"))
        assertNull(VaultItem.extractId("msvault://a/b/c/d/e/f"))
        assertNull(VaultItem.extractId("msvault://short"))
        assertNull(VaultItem.extractId("content://media/external/video/1"))
        assertEquals("vid_a1b2c3d4e5f6", VaultItem.extractId("msvault://vid_a1b2c3d4e5f6"))
    }

    // --- 3. Vault Cryptographic Integrity (AES-256-GCM Chunked Streaming + PBKDF2) ---

    @Test
    fun vaultCrypto_pbkdf2Hashing_usesUniqueSaltAndVerifiesCorrectly() {
        val testKey = SecretKeySpec(ByteArray(32) { (it * 7 + 3).toByte() }, "AES")
        val crypto = VaultCryptoManager(testMasterKeyOverride = testKey)

        val (hash1, salt1) = crypto.hashCredential("MyVault2026")
        val (hash2, salt2) = crypto.hashCredential("MyVault2026")

        assertNotEquals(salt1, salt2)
        assertNotEquals(hash1, hash2)
        assertTrue(crypto.verifyCredential("MyVault2026", hash1, salt1))
        assertTrue(crypto.verifyCredential("MyVault2026", hash2, salt2))
        assertFalse(crypto.verifyCredential("WrongPass123", hash1, salt1))
    }

    @Test
    fun vaultCrypto_multiChunkEncryptVerifySeekRestore_andDetectTamper() {
        val testKey = SecretKeySpec(ByteArray(32) { (it * 13 + 11).toByte() }, "AES")
        val crypto = VaultCryptoManager(testMasterKeyOverride = testKey)

        // Generate 210 KB deterministic payload spanning 4 chunks (3 full 64 KB chunks + 1 partial chunk)
        val originalBytes = ByteArray(210_321)
        Random(42L).nextBytes(originalBytes)

        val tempDir = kotlin.io.path.createTempDirectory("ms_vault_test_").toFile()
        try {
            val encFile = File(tempDir, "sample.msv")
            val encResult = crypto.encryptStreamToFile(
                inputStream = ByteArrayInputStream(originalBytes),
                outputFile = encFile,
                chunkSize = VaultCryptoManager.DEFAULT_CHUNK_SIZE
            )

            assertEquals(originalBytes.size.toLong(), encResult.plaintextBytes)
            assertTrue(encFile.exists())
            assertTrue(
                crypto.verifyEncryptedFileIntegrity(
                    encryptedFile = encFile,
                    expectedPlaintextBytes = encResult.plaintextBytes,
                    expectedSha256Hex = encResult.sha256Hex
                )
            )

            // Random-access O(1) seek check: decrypt slice at 2 * DEFAULT_CHUNK_SIZE and compare exact bytes
            RandomAccessFile(encFile, "r").use { raf ->
                val header = crypto.readHeaderFromRaf(raf)
                val sliceOffset = 2L * VaultCryptoManager.DEFAULT_CHUNK_SIZE
                val sliceLen = VaultCryptoManager.DEFAULT_CHUNK_SIZE
                val chunk2 = if (header.isV2Ctr) {
                    crypto.decryptV2Range(raf, header, sliceOffset, sliceLen)
                } else {
                    crypto.decryptChunk(raf, header, chunkIndex = 2)
                }
                val expectedSlice = originalBytes.copyOfRange(
                    sliceOffset.toInt(),
                    sliceOffset.toInt() + sliceLen
                )
                assertArrayEquals(expectedSlice, chunk2)
            }

            // Full stream restore back to public storage matches byte-for-byte & SHA-256
            val restoredOut = ByteArrayOutputStream()
            val restoreRes = crypto.decryptFileToStream(encFile, restoredOut)
            assertEquals(encResult.plaintextBytes, restoreRes.plaintextBytes)
            assertEquals(encResult.sha256Hex, restoreRes.sha256Hex)
            assertArrayEquals(originalBytes, restoredOut.toByteArray())

            // Tamper 1 byte in encrypted payload -> GCM authentication MUST detect & fail verification!
            RandomAccessFile(encFile, "rw").use { raf ->
                val targetPos = encFile.length() - 32L
                raf.seek(targetPos)
                val orig = raf.readByte().toInt()
                raf.seek(targetPos)
                raf.writeByte(orig xor 0x5A)
            }
            assertFalse(
                crypto.verifyEncryptedFileIntegrity(
                    encryptedFile = encFile,
                    expectedPlaintextBytes = encResult.plaintextBytes,
                    expectedSha256Hex = encResult.sha256Hex
                )
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
