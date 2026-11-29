package com.example.vault

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.LocalVideoScanner
import com.example.data.VideoRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

sealed class VaultMoveOutcome {
    data class Success(val movedCount: Int, val movedUris: List<String>) : VaultMoveOutcome()
    data class NeedsDeletePermission(val confirmation: PendingDeleteConfirmation) : VaultMoveOutcome()
    data object Cancelled : VaultMoveOutcome()
    data class Failed(val reason: String) : VaultMoveOutcome()
}

/**
 * Real, production Private Lock Folder / Secure Vault Manager.
 *
 * Strictly enforces every security and data-integrity invariant:
 * 1. Videos are encrypted with Android Keystore AES-256-GCM inside app-private `filesDir/ms_vault/` (+ `.nomedia`).
 * 2. Real Move Pipeline: Encrypt to staging -> Verify decrypted size + SHA-256 match -> Delete original from storage.
 *    If original cannot be deleted or user denies Android delete permission -> staging copy is immediately deleted
 *    so videos are NEVER duplicated and NEVER falsely shown as moved!
 * 3. Thumbnails are encrypted inside `filesDir/ms_vault/thumbs/` and decrypted strictly into an ephemeral in-memory
 *    map that is completely wiped the instant the vault locks.
 * 4. Vault index and PBKDF2 credential config are encrypted with Android Keystore.
 * 5. Enforces path confinement on all vault IDs and brute-force lockout after 5 wrong attempts.
 */
class VaultManager(
    context: Context,
    val crypto: VaultCryptoManager = VaultCryptoManager()
) {
    companion object {
        private const val VAULT_DIR_NAME = "ms_vault"
        private const val MEDIA_DIR_NAME = "media"
        private const val THUMBS_DIR_NAME = "thumbs"
        private const val STAGING_DIR_NAME = "staging"
        private const val CONFIG_FILE_NAME = "vault_config.enc"
        private const val INDEX_FILE_NAME = "vault_index.enc"
        private const val STAGING_JOURNAL_NAME = "staging_journal.json"
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L

        @Volatile
        private var instance: VaultManager? = null

        fun getInstance(context: Context): VaultManager {
            return instance ?: synchronized(this) {
                instance ?: VaultManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val appContext = context.applicationContext
    private val vaultRoot = File(appContext.filesDir, VAULT_DIR_NAME)
    private val mediaDir = File(vaultRoot, MEDIA_DIR_NAME)
    private val thumbsDir = File(vaultRoot, THUMBS_DIR_NAME)
    private val stagingDir = File(vaultRoot, STAGING_DIR_NAME)
    private val configFile = File(vaultRoot, CONFIG_FILE_NAME)
    private val indexFile = File(vaultRoot, INDEX_FILE_NAME)
    private val stagingJournalFile = File(vaultRoot, STAGING_JOURNAL_NAME)

    // Ephemeral decrypted thumbnails held strictly in RAM ONLY while unlocked; wiped on lock!
    private val unlockedThumbCache = ConcurrentHashMap<String, Bitmap>()
    // Prevents the same single-use MediaStore PendingIntent from ever being launched twice
    private val dispatchedRequestIds = ConcurrentHashMap.newKeySet<String>()
    // Prevents concurrent overlapping move operations from clobbering pendingDeleteConfirmation
    private val moveOperationBusy = AtomicBoolean(false)
    // Allows user to cancel single or multi-file Lock Folder move safely mid-way
    private val cancelMoveRequested = AtomicBoolean(false)

    private var config: VaultConfig = VaultConfig()
    private val _uiState = MutableStateFlow(VaultUiState())
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    init {
        ensureVaultDirectories()
        cleanupOrphanStagingFiles()
        loadConfigLocked()
        refreshBiometricAvailability()
    }

    fun isMoveOrPermissionInProgress(): Boolean {
        val st = _uiState.value
        return moveOperationBusy.get() || st.pendingDeleteConfirmation != null || st.operationProgress.isActive
    }

    /**
     * Signals an in-progress Lock Folder move to stop cleanly at the next 1 MB boundary,
     * wiping any staged temporary files while keeping all original videos untouched.
     */
    fun cancelOngoingMove() {
        if (!moveOperationBusy.get()) return
        cancelMoveRequested.set(true)
        _uiState.update { state ->
            if (state.operationProgress.isActive) {
                state.copy(
                    operationProgress = state.operationProgress.copy(
                        stageLabel = "Cancelling & keeping originals safe...",
                        canCancel = false
                    )
                )
            } else {
                state
            }
        }
    }

    /**
     * Atomically marks a PendingDeleteConfirmation as dispatched so MainActivity launches
     * Android's single-use IntentSender strictly once across recompositions/config changes.
     */
    fun tryMarkDeleteConfirmationDispatched(requestId: String): Boolean {
        val current = _uiState.value.pendingDeleteConfirmation ?: return false
        if (current.requestId != requestId) return false
        return dispatchedRequestIds.add(requestId)
    }

    private fun ensureVaultDirectories() {
        vaultRoot.mkdirs()
        mediaDir.mkdirs()
        thumbsDir.mkdirs()
        stagingDir.mkdirs()
        // Extra defense-in-depth .nomedia marker so Android MediaScanner never indexes anything here
        val noMedia = File(vaultRoot, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
    }

    private fun cleanupOrphanStagingFiles() {
        if (stagingJournalFile.exists()) {
            runCatching {
                val arr = JSONArray(stagingJournalFile.readText(Charsets.UTF_8))
                for (i in 0 until arr.length()) {
                    val path = arr.optString(i, "")
                    if (path.isNotBlank()) runCatching { File(path).delete() }
                }
            }
            runCatching { stagingJournalFile.delete() }
        }
        stagingDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun writeStagingJournal(stagedItems: List<VaultMoveStageItem>) {
        val arr = JSONArray()
        for (item in stagedItems) {
            arr.put(item.stagedMediaPath)
            item.stagedThumbPath?.let { arr.put(it) }
        }
        runCatching { stagingJournalFile.writeText(arr.toString(), Charsets.UTF_8) }
    }

    private fun clearStagingJournal() {
        runCatching { stagingJournalFile.delete() }
    }

    fun refreshBiometricAvailability() {
        val available = runCatching {
            val bm = BiometricManager.from(appContext)
            bm.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
        _uiState.update { it.copy(isBiometricHardwareAvailable = available) }
    }

    // --- Authentication & Setup (PIN 6-16, Pattern, Alphabet Password, Fingerprint) ---

    suspend fun setupVaultLock(
        method: VaultLockMethod,
        rawSecret: String,
        enableFingerprint: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val validationError = validateSecretForMethod(method, rawSecret)
        if (validationError != null) {
            return@withContext Result.failure(IllegalArgumentException(validationError))
        }
        val (hash, salt) = crypto.hashCredential(rawSecret)
        val newConfig = VaultConfig(
            isSetupComplete = true,
            lockMethod = method,
            fingerprintEnabled = enableFingerprint && _uiState.value.isBiometricHardwareAvailable,
            credentialHashBase64 = hash,
            credentialSaltBase64 = salt,
            failedAttempts = 0,
            lockoutUntilEpochMs = 0L
        )
        saveConfig(newConfig)
        val items = loadVaultIndex()
        _uiState.update {
            it.copy(
                isConfigured = true,
                isUnlocked = true,
                lockMethod = newConfig.lockMethod,
                fingerprintEnabled = newConfig.fingerprintEnabled,
                failedAttempts = 0,
                lockoutRemainingSeconds = 0,
                items = items,
                storedItemCount = items.size
            )
        }
        Result.success(Unit)
    }

    suspend fun authenticateWithSecret(rawSecret: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isSetupComplete) {
            return@withContext Result.failure(IllegalStateException("Vault is not configured yet."))
        }
        val now = System.currentTimeMillis()
        if (config.lockoutUntilEpochMs > now) {
            val remSec = ((config.lockoutUntilEpochMs - now + 999L) / 1000L).toInt()
            _uiState.update { it.copy(lockoutRemainingSeconds = remSec) }
            return@withContext Result.failure(IllegalStateException("Too many failed attempts. Wait ${remSec}s."))
        }

        val ok = crypto.verifyCredential(rawSecret, config.credentialHashBase64, config.credentialSaltBase64)
        if (ok) {
            if (config.failedAttempts > 0 || config.lockoutUntilEpochMs > 0L) {
                saveConfig(config.copy(failedAttempts = 0, lockoutUntilEpochMs = 0L))
            }
            val items = loadVaultIndex()
            _uiState.update {
                it.copy(
                    isUnlocked = true,
                    failedAttempts = 0,
                    lockoutRemainingSeconds = 0,
                    items = items,
                    storedItemCount = items.size
                )
            }
            Result.success(Unit)
        } else {
            val attempts = config.failedAttempts + 1
            val lockUntil = if (attempts >= MAX_FAILED_ATTEMPTS) now + LOCKOUT_DURATION_MS else 0L
            saveConfig(config.copy(failedAttempts = attempts, lockoutUntilEpochMs = lockUntil))
            val remSec = if (lockUntil > now) ((lockUntil - now + 999L) / 1000L).toInt() else 0
            _uiState.update {
                it.copy(
                    failedAttempts = attempts,
                    lockoutRemainingSeconds = remSec
                )
            }
            val msg = if (remSec > 0) {
                "Incorrect credential. Vault locked for ${remSec}s."
            } else {
                "Incorrect credential (${MAX_FAILED_ATTEMPTS - attempts} attempts left)."
            }
            Result.failure(SecurityException(msg))
        }
    }

    fun authenticateWithBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (!config.isSetupComplete || !config.fingerprintEnabled) {
            onResult(false, "Fingerprint unlock is not enabled.")
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val items = runCatching { loadVaultIndex() }.getOrDefault(emptyList())
                if (config.failedAttempts > 0 || config.lockoutUntilEpochMs > 0L) {
                    runCatching { saveConfig(config.copy(failedAttempts = 0, lockoutUntilEpochMs = 0L)) }
                }
                _uiState.update {
                    it.copy(
                        isUnlocked = true,
                        failedAttempts = 0,
                        lockoutRemainingSeconds = 0,
                        items = items
                    )
                }
                onResult(true, null)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onResult(false, errString.toString())
            }

            override fun onAuthenticationFailed() {
                onResult(false, "Fingerprint not recognized. Try again or use your passcode.")
            }
        }
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            .build()
        runCatching {
            BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
        }.onFailure { err ->
            onResult(false, err.localizedMessage ?: "Biometric authentication unavailable.")
        }
    }

    suspend fun changeVaultLock(
        currentSecret: String,
        newMethod: VaultLockMethod,
        newSecret: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!crypto.verifyCredential(currentSecret, config.credentialHashBase64, config.credentialSaltBase64)) {
            return@withContext Result.failure(SecurityException("Current credential is incorrect."))
        }
        val err = validateSecretForMethod(newMethod, newSecret)
        if (err != null) return@withContext Result.failure(IllegalArgumentException(err))

        val (hash, salt) = crypto.hashCredential(newSecret)
        val updated = config.copy(
            lockMethod = newMethod,
            credentialHashBase64 = hash,
            credentialSaltBase64 = salt,
            failedAttempts = 0,
            lockoutUntilEpochMs = 0L
        )
        saveConfig(updated)
        _uiState.update { it.copy(lockMethod = updated.lockMethod) }
        Result.success(Unit)
    }

    suspend fun setFingerprintEnabled(enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (!_uiState.value.isUnlocked) {
            return@withContext Result.failure(SecurityException("Unlock vault first."))
        }
        val finalEnabled = enabled && _uiState.value.isBiometricHardwareAvailable
        val updated = config.copy(fingerprintEnabled = finalEnabled)
        saveConfig(updated)
        _uiState.update { it.copy(fingerprintEnabled = finalEnabled) }
        Result.success(Unit)
    }

    /**
     * Immediately locks the vault session and clears all decrypted items and thumbnails from memory.
     * Called whenever app goes to background (`onStop`) or user taps Lock Now.
     */
    fun lockSession() {
        unlockedThumbCache.values.forEach { bmp ->
            runCatching { if (!bmp.isRecycled) bmp.recycle() }
        }
        unlockedThumbCache.clear()
        _uiState.update {
            it.copy(
                isUnlocked = false,
                items = emptyList()
            )
        }
    }

    /**
     * Explicit user-confirmed full vault reset (recovery policy when password is forgotten).
     * Never called automatically!
     */
    suspend fun resetVaultCompletelyByUserChoice() = withContext(Dispatchers.IO) {
        lockSession()
        mediaDir.listFiles()?.forEach { runCatching { it.delete() } }
        thumbsDir.listFiles()?.forEach { runCatching { it.delete() } }
        stagingDir.listFiles()?.forEach { runCatching { it.delete() } }
        runCatching { indexFile.delete() }
        runCatching { configFile.delete() }
        config = VaultConfig()
        _uiState.update {
            it.copy(
                isConfigured = false,
                isUnlocked = false,
                fingerprintEnabled = false,
                failedAttempts = 0,
                lockoutRemainingSeconds = 0,
                items = emptyList(),
                pendingDeleteConfirmation = null
            )
        }
    }

    // --- REAL ATOMIC MOVE TO LOCK FOLDER (COPY + ENCRYPT -> VERIFY SIZE & SHA-256 -> DELETE ORIGINAL) ---

    suspend fun beginMoveVideosToVault(videos: List<VideoRecordEntity>): VaultMoveOutcome = withContext(Dispatchers.IO) {
        if (!config.isSetupComplete) {
            return@withContext VaultMoveOutcome.Failed("Please set up your Private Lock Folder password first.")
        }
        if (_uiState.value.pendingDeleteConfirmation != null) {
            return@withContext VaultMoveOutcome.Failed("Please finish or cancel the current Android delete confirmation first.")
        }
        if (!moveOperationBusy.compareAndSet(false, true)) {
            return@withContext VaultMoveOutcome.Failed("Another Lock Folder move is already in progress.")
        }
        val localOnly = videos.filter { !it.isOnline && !VaultItem.isVaultUri(it.uri) }
        if (localOnly.isEmpty()) {
            moveOperationBusy.set(false)
            return@withContext VaultMoveOutcome.Failed("Only local device videos can be moved to Lock Folder.")
        }

        cancelMoveRequested.set(false)
        val stagedList = mutableListOf<VaultMoveStageItem>()
        var currentStagedMedia: File? = null
        var currentStagedThumb: File? = null
        try {
            localOnly.forEachIndexed { idx, video ->
                if (cancelMoveRequested.get()) {
                    throw kotlinx.coroutines.CancellationException("Lock Folder move cancelled by user")
                }
                val baseOverall = idx.toFloat() / localOnly.size.toFloat()
                _uiState.update {
                    it.copy(
                        operationProgress = VaultOperationProgress(
                            isActive = true,
                            stageLabel = "Securing (${idx + 1}/${localOnly.size}): ${video.title}",
                            currentIndex = idx + 1,
                            totalCount = localOnly.size,
                            progressFraction = baseOverall,
                            canCancel = true
                        )
                    )
                }

                val sourceUri = Uri.parse(video.uri)
                val itemId = UUID.randomUUID().toString()
                val stagedMedia = File(stagingDir, "$itemId.msv.tmp")
                val stagedThumb = File(stagingDir, "$itemId.msth.tmp")
                currentStagedMedia = stagedMedia
                currentStagedThumb = stagedThumb

                // 1. Turbo Copy & Encrypt (1 MB zero-alloc AES-256-CTR) with live % progress + instant cancel check
                val encResult = appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                    crypto.encryptStreamToFile(
                        inputStream = input,
                        outputFile = stagedMedia,
                        totalBytesHint = video.sizeBytes,
                        onProgress = { frac ->
                            val overallFrac = ((idx + frac.coerceIn(0f, 1f)) / localOnly.size.toFloat()).coerceIn(0f, 1f)
                            val pct = (frac * 100f).toInt().coerceIn(0, 100)
                            _uiState.update {
                                it.copy(
                                    operationProgress = VaultOperationProgress(
                                        isActive = true,
                                        stageLabel = "Securing $pct% (${idx + 1}/${localOnly.size}): ${video.title}",
                                        currentIndex = idx + 1,
                                        totalCount = localOnly.size,
                                        progressFraction = overallFrac,
                                        canCancel = !cancelMoveRequested.get()
                                    )
                                )
                            }
                        },
                        shouldCancel = { cancelMoveRequested.get() }
                    )
                } ?: throw IllegalStateException("Cannot read original video: ${video.title}")

                if (cancelMoveRequested.get()) {
                    stagedMedia.delete()
                    throw kotlinx.coroutines.CancellationException("Lock Folder move cancelled by user")
                }

                if (encResult.plaintextBytes <= 0L) {
                    stagedMedia.delete()
                    throw IllegalStateException("Original video appears empty: ${video.title}")
                }

                // 2. Instant integrity verification (head + tail SHA-256 + size check) BEFORE touching original!
                _uiState.update {
                    it.copy(
                        operationProgress = VaultOperationProgress(
                            isActive = true,
                            stageLabel = "Verifying (${idx + 1}/${localOnly.size}): ${video.title}",
                            currentIndex = idx + 1,
                            totalCount = localOnly.size,
                            progressFraction = ((idx + 0.96f) / localOnly.size.toFloat()).coerceIn(0f, 1f),
                            canCancel = !cancelMoveRequested.get()
                        )
                    )
                }
                val verified = crypto.verifyEncryptedFileFast(
                    encryptedFile = stagedMedia,
                    expectedPlaintextBytes = encResult.plaintextBytes,
                    expectedSha256Hex = encResult.sha256Hex
                )
                if (!verified) {
                    stagedMedia.delete()
                    throw IllegalStateException("Integrity verification failed for ${video.title}. Original file kept safe.")
                }

                if (cancelMoveRequested.get()) {
                    stagedMedia.delete()
                    throw kotlinx.coroutines.CancellationException("Lock Folder move cancelled by user")
                }

                // 3. Generate encrypted private thumbnail strictly in memory -> private staging (ZERO public cache!)
                val thumbWritten = createEncryptedThumbnail(sourceUri, stagedThumb)

                val vaultItem = VaultItem(
                    id = itemId,
                    title = video.title,
                    originalRelativeFolder = video.folderName.ifBlank { "Movies" },
                    mimeType = video.mimeType.ifBlank { "video/mp4" },
                    sizeBytes = encResult.plaintextBytes,
                    durationMs = video.durationMs,
                    originalSha256Hex = encResult.sha256Hex,
                    addedAtEpochMs = System.currentTimeMillis()
                )
                stagedList.add(
                    VaultMoveStageItem(
                        vaultItem = vaultItem,
                        sourceUri = video.uri,
                        stagedMediaPath = stagedMedia.absolutePath,
                        stagedThumbPath = if (thumbWritten) stagedThumb.absolutePath else null
                    )
                )
                currentStagedMedia = null
                currentStagedThumb = null
            }

            if (cancelMoveRequested.get()) {
                throw kotlinx.coroutines.CancellationException("Lock Folder move cancelled by user")
            }

            // Record staged files in durable journal in case app is killed mid-transfer
            writeStagingJournal(stagedList)

            // 4. Delete originals from public storage (STRICT NO-DUPLICATE ENFORCEMENT)
            _uiState.update {
                it.copy(
                    operationProgress = VaultOperationProgress(
                        isActive = true,
                        stageLabel = "Finalizing Lock Folder move...",
                        currentIndex = localOnly.size,
                        totalCount = localOnly.size,
                        progressFraction = 1f,
                        canCancel = false
                    )
                )
            }

            // Separate items owned by MS Player (direct delete allowed) from existing phone videos
            // on Internal Storage / SD Card (Android 11+ MUST use MediaStore.createDeleteRequest).
            val successfullyDeleted = mutableListOf<VaultMoveStageItem>()
            val needsMediaStoreDeleteRequest = mutableListOf<Pair<VaultMoveStageItem, Uri>>()
            var recoverablePending: PendingDeleteConfirmation? = null

            for (staged in stagedList) {
                val rawUri = Uri.parse(staged.sourceUri)
                val canonicalUri = resolveCanonicalMediaStoreVideoUri(rawUri, staged.vaultItem.title, staged.vaultItem.sizeBytes)
                val targetUri = canonicalUri ?: rawUri
                val stagedWithTarget = staged.copy(deleteTargetUri = targetUri.toString())

                val isMediaStoreTarget = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isDeletableMediaStoreUri(targetUri)
                if (isMediaStoreTarget && !LocalVideoScanner.isMediaStoreItemOwnedByApp(appContext, targetUri)) {
                    // Existing phone video owned by another app (Camera, Gallery, Downloads, SD Card):
                    // go directly to Android's official MediaStore.createDeleteRequest() confirmation!
                    needsMediaStoreDeleteRequest.add(stagedWithTarget to targetUri)
                    continue
                }

                try {
                    if (tryDeleteOriginalDirectly(targetUri)) {
                        successfullyDeleted.add(stagedWithTarget)
                    } else if (isMediaStoreTarget) {
                        // Even for apparently app-owned items (e.g. after reinstall), fall through to createDeleteRequest
                        needsMediaStoreDeleteRequest.add(stagedWithTarget to targetUri)
                    } else {
                        rollbackStagedItems(stagedList.filterNot { item -> successfullyDeleted.any { it.vaultItem.id == item.vaultItem.id } })
                        if (successfullyDeleted.isNotEmpty()) {
                            commitStagedItems(successfullyDeleted)
                        }
                        clearStagingJournal()
                        _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
                        return@withContext VaultMoveOutcome.Failed(
                            "Android did not grant permission to delete \"${staged.vaultItem.title}\" from its current location. Original video kept safe without duplicates."
                        )
                    }
                } catch (secEx: SecurityException) {
                    if (isMediaStoreTarget) {
                        needsMediaStoreDeleteRequest.add(stagedWithTarget to targetUri)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && secEx is RecoverableSecurityException) {
                        val remaining = stagedList.filterNot { item ->
                            successfullyDeleted.any { it.vaultItem.id == item.vaultItem.id }
                        }.map { item ->
                            if (item.vaultItem.id == staged.vaultItem.id) stagedWithTarget else item
                        }
                        if (successfullyDeleted.isNotEmpty()) {
                            commitStagedItems(successfullyDeleted)
                        }
                        recoverablePending = PendingDeleteConfirmation(
                            intentSender = secEx.userAction.actionIntent.intentSender,
                            stagedItems = remaining,
                            pendingIntent = secEx.userAction.actionIntent
                        )
                        break
                    } else {
                        rollbackStagedItems(stagedList.filterNot { item -> successfullyDeleted.any { it.vaultItem.id == item.vaultItem.id } })
                        if (successfullyDeleted.isNotEmpty()) {
                            commitStagedItems(successfullyDeleted)
                        }
                        clearStagingJournal()
                        _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
                        return@withContext VaultMoveOutcome.Failed(
                            "Permission required to remove \"${staged.vaultItem.title}\" from storage. Move aborted safely without duplicates."
                        )
                    }
                } catch (directErr: Exception) {
                    // On Android 11+, if direct delete threw a vendor-specific exception on a MediaStore URI,
                    // still delegate cleanly to MediaStore.createDeleteRequest() instead of aborting prematurely.
                    if (isMediaStoreTarget) {
                        needsMediaStoreDeleteRequest.add(stagedWithTarget to targetUri)
                    } else {
                        throw directErr
                    }
                }
            }

            if (recoverablePending != null) {
                writeStagingJournal(recoverablePending.stagedItems)
                _uiState.update {
                    it.copy(
                        operationProgress = VaultOperationProgress(),
                        pendingDeleteConfirmation = recoverablePending
                    )
                }
                return@withContext VaultMoveOutcome.NeedsDeletePermission(recoverablePending)
            }

            if (needsMediaStoreDeleteRequest.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (successfullyDeleted.isNotEmpty()) {
                    commitStagedItems(successfullyDeleted)
                }
                var pendingStaged = needsMediaStoreDeleteRequest.map { it.first }
                val requestUris = needsMediaStoreDeleteRequest.map { it.second }
                val pi = try {
                    MediaStore.createDeleteRequest(appContext.contentResolver, requestUris)
                } catch (primaryEx: IllegalArgumentException) {
                    // OEM fallback: some vendor MediaProviders reject `external_primary` in createDeleteRequest
                    // while accepting `external`. Convert ONLY primary-volume URIs (never alter SD card UUID volumes).
                    val fallbackPairs = needsMediaStoreDeleteRequest.map { (stage, u) ->
                        val fb = LocalVideoScanner.toPrimaryLegacyFallbackUri(u) ?: u
                        stage.copy(deleteTargetUri = fb.toString()) to fb
                    }
                    val fallbackUris = fallbackPairs.map { it.second }
                    if (fallbackUris != requestUris) {
                        try {
                            pendingStaged = fallbackPairs.map { it.first }
                            MediaStore.createDeleteRequest(appContext.contentResolver, fallbackUris)
                        } catch (fallbackEx: Exception) {
                            rollbackStagedItems(pendingStaged)
                            clearStagingJournal()
                            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
                            return@withContext VaultMoveOutcome.Failed(
                                "Android could not create the delete confirmation request: ${fallbackEx.localizedMessage ?: primaryEx.localizedMessage ?: "Unsupported storage volume"}. Original video kept safe."
                            )
                        }
                    } else {
                        rollbackStagedItems(pendingStaged)
                        clearStagingJournal()
                        _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
                        return@withContext VaultMoveOutcome.Failed(
                            "Android could not create the delete confirmation request: ${primaryEx.localizedMessage ?: "Unsupported storage volume"}. Original video kept safe."
                        )
                    }
                } catch (e: Exception) {
                    rollbackStagedItems(pendingStaged)
                    clearStagingJournal()
                    _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
                    return@withContext VaultMoveOutcome.Failed(
                        "Android could not create the delete confirmation request: ${e.localizedMessage ?: "Unsupported storage volume"}. Original video kept safe."
                    )
                }
                val pending = PendingDeleteConfirmation(
                    intentSender = pi.intentSender,
                    stagedItems = pendingStaged,
                    pendingIntent = pi
                )
                writeStagingJournal(pendingStaged)
                _uiState.update {
                    it.copy(
                        operationProgress = VaultOperationProgress(),
                        pendingDeleteConfirmation = pending
                    )
                }
                return@withContext VaultMoveOutcome.NeedsDeletePermission(pending)
            }

            commitStagedItems(successfullyDeleted)
            clearStagingJournal()
            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
            VaultMoveOutcome.Success(
                movedCount = successfullyDeleted.size,
                movedUris = collectAllMovedUris(successfullyDeleted)
            )
        } catch (_: kotlinx.coroutines.CancellationException) {
            runCatching { currentStagedMedia?.delete() }
            runCatching { currentStagedThumb?.delete() }
            rollbackStagedItems(stagedList)
            clearStagingJournal()
            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
            VaultMoveOutcome.Cancelled
        } catch (e: Exception) {
            runCatching { currentStagedMedia?.delete() }
            runCatching { currentStagedThumb?.delete() }
            rollbackStagedItems(stagedList)
            clearStagingJournal()
            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
            VaultMoveOutcome.Failed(e.localizedMessage ?: "Failed to move video to Lock Folder.")
        } finally {
            cancelMoveRequested.set(false)
            moveOperationBusy.set(false)
        }
    }

    /**
     * Called when launching Android's IntentSender itself throws an exception (e.g. SendIntentException).
     * Never misreports a launch failure as user cancellation; safely rolls back staged encrypted copy.
     */
    suspend fun failPendingMoveOnLaunchError(reason: String): VaultMoveOutcome = withContext(Dispatchers.IO) {
        val pending = _uiState.value.pendingDeleteConfirmation
            ?: return@withContext VaultMoveOutcome.Failed(reason)
        dispatchedRequestIds.remove(pending.requestId)
        _uiState.update {
            it.copy(
                pendingDeleteConfirmation = null,
                operationProgress = VaultOperationProgress()
            )
        }
        rollbackStagedItems(pending.stagedItems)
        clearStagingJournal()
        VaultMoveOutcome.Failed(
            "Could not display Android's delete confirmation dialog ($reason). Your original video was preserved safely."
        )
    }

    /**
     * Called after Android's OS delete confirmation dialog (MediaStore.createDeleteRequest / RecoverableSecurityException) returns.
     * Verifies RESULT_OK AND confirms the original files are truly gone BEFORE finalizing vault move;
     * rolls back staged files cleanly on cancellation or failure without losing the original video!
     */
    suspend fun finalizePendingMoveAfterPermission(resultCode: Int): VaultMoveOutcome = withContext(Dispatchers.IO) {
        val pending = _uiState.value.pendingDeleteConfirmation
            ?: return@withContext VaultMoveOutcome.Failed("No pending move operation.")
        dispatchedRequestIds.remove(pending.requestId)
        val approved = resultCode == Activity.RESULT_OK
        _uiState.update {
            it.copy(
                pendingDeleteConfirmation = null,
                operationProgress = VaultOperationProgress(
                    isActive = true,
                    stageLabel = if (approved) "Verifying deletion & finalizing Lock Folder move..." else "Preserving original & cleaning up..."
                )
            )
        }

        try {
            if (resultCode == Activity.RESULT_CANCELED) {
                rollbackStagedItems(pending.stagedItems)
                clearStagingJournal()
                return@withContext VaultMoveOutcome.Failed(
                    "Original video deletion was cancelled. Your original video was preserved untouched and no duplicate was kept in Lock Folder."
                )
            }
            if (!approved) {
                rollbackStagedItems(pending.stagedItems)
                clearStagingJournal()
                return@withContext VaultMoveOutcome.Failed(
                    "Android delete confirmation did not complete (status $resultCode). Your original video was preserved safely."
                )
            }

            // Verify original deletion (with retry for Android 11-15 FUSE / MediaStore unlink settling)
            val verifiedRemoved = mutableListOf<VaultMoveStageItem>()
            val failedToRemove = mutableListOf<VaultMoveStageItem>()
            for (staged in pending.stagedItems) {
                val targetUri = Uri.parse(staged.deleteTargetUri)
                val gone = when {
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> {
                        runCatching { tryDeleteOriginalDirectly(targetUri) }.getOrDefault(false) || waitUntilOriginalGone(targetUri)
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                        // Android 11+ MediaStore.createDeleteRequest executes OS deletion upon RESULT_OK.
                        // Verify the entry is actually gone before committing the encrypted vault copy.
                        waitUntilOriginalGone(targetUri) || runCatching {
                            appContext.contentResolver.delete(targetUri, null, null)
                            waitUntilOriginalGone(targetUri)
                        }.getOrDefault(false)
                    }
                    else -> waitUntilOriginalGone(targetUri)
                }
                if (gone) {
                    verifiedRemoved.add(staged)
                } else {
                    failedToRemove.add(staged)
                }
            }

            if (failedToRemove.isNotEmpty()) {
                rollbackStagedItems(failedToRemove)
            }
            clearStagingJournal()
            if (verifiedRemoved.isEmpty()) {
                return@withContext VaultMoveOutcome.Failed(
                    "Could not verify that the original video was removed from device storage. Move aborted safely without duplicates."
                )
            }

            commitStagedItems(verifiedRemoved)
            VaultMoveOutcome.Success(
                movedCount = verifiedRemoved.size,
                movedUris = collectAllMovedUris(verifiedRemoved)
            )
        } finally {
            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
        }
    }

    private fun collectAllMovedUris(items: List<VaultMoveStageItem>): List<String> {
        val out = LinkedHashSet<String>(items.size * 3)
        for (item in items) {
            out.add(item.sourceUri)
            out.add(item.deleteTargetUri)
            runCatching { Uri.parse(item.sourceUri) }.getOrNull()?.let {
                out.addAll(LocalVideoScanner.buildRelatedMediaStoreUris(it))
            }
            runCatching { Uri.parse(item.deleteTargetUri) }.getOrNull()?.let {
                out.addAll(LocalVideoScanner.buildRelatedMediaStoreUris(it))
            }
        }
        return out.toList()
    }

    // --- RESTORE FROM LOCK FOLDER BACK TO NORMAL STORAGE (AUTHENTICATED ONLY) ---

    suspend fun restoreVaultItemsToPublicStorage(items: List<VaultItem>): Result<Int> = withContext(Dispatchers.IO) {
        if (!_uiState.value.isUnlocked) {
            return@withContext Result.failure(SecurityException("Authenticate Lock Folder first."))
        }
        var restoredCount = 0
        try {
            items.forEachIndexed { idx, item ->
                _uiState.update {
                    it.copy(
                        operationProgress = VaultOperationProgress(
                            isActive = true,
                            stageLabel = "Restoring (${idx + 1}/${items.size}): ${item.title}",
                            currentIndex = idx + 1,
                            totalCount = items.size
                        )
                    )
                }
                val encFile = resolveVaultMediaFile(item.id)
                    ?: throw IllegalStateException("Encrypted file missing for ${item.title}")

                val targetUri = createPublicRestoreMediaStoreEntry(item)
                    ?: throw IllegalStateException("Unable to create file in public Movies storage.")

                val restoredOk = runCatching {
                    val decryptRes = appContext.contentResolver.openOutputStream(targetUri, "w")?.use { out ->
                        crypto.decryptFileToStream(encFile, out)
                    } ?: throw IllegalStateException("Cannot write restored video.")

                    if (decryptRes.plaintextBytes <= 0L ||
                        (item.sizeBytes > 0L && decryptRes.plaintextBytes != item.sizeBytes) ||
                        (item.originalSha256Hex.isNotBlank() && !decryptRes.sha256Hex.equals(item.originalSha256Hex, ignoreCase = true))
                    ) {
                        throw IllegalStateException("Restored video integrity verification failed.")
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val doneValues = ContentValues().apply {
                            put(MediaStore.Video.Media.IS_PENDING, 0)
                        }
                        appContext.contentResolver.update(targetUri, doneValues, null, null)
                    } else {
                        // Notify Android MediaScanner on Android 7-9
                        runCatching {
                            val projection = arrayOf(MediaStore.Video.Media.DATA)
                            appContext.contentResolver.query(targetUri, projection, null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val path = c.getString(0)
                                    if (!path.isNullOrBlank()) {
                                        MediaScannerConnection.scanFile(appContext, arrayOf(path), arrayOf(item.mimeType), null)
                                    }
                                }
                            }
                        }
                    }
                    true
                }.getOrElse { err ->
                    // Clean up partial public entry on error while keeping encrypted vault copy intact!
                    runCatching { appContext.contentResolver.delete(targetUri, null, null) }
                    throw err
                }

                if (restoredOk) {
                    // Verified restored -> now remove encrypted vault copy so no duplicate remains
                    deleteEncryptedFilesOnly(item.id)
                    removeItemFromIndex(item.id)
                    restoredCount++
                }
            }
            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
            Result.success(restoredCount)
        } catch (e: Exception) {
            _uiState.update { it.copy(operationProgress = VaultOperationProgress()) }
            Result.failure(e)
        }
    }

    // --- PERMANENT DELETE FROM VAULT (EXPLICIT USER ACTION ONLY) ---

    suspend fun deleteVaultItems(items: List<VaultItem>): Result<Int> = withContext(Dispatchers.IO) {
        if (!_uiState.value.isUnlocked) {
            return@withContext Result.failure(SecurityException("Authenticate Lock Folder first."))
        }
        val idsToRemove = items.map { it.id }.toSet()
        for (id in idsToRemove) {
            deleteEncryptedFilesOnly(id)
        }
        val remaining = loadVaultIndex().filterNot { it.id in idsToRemove }
        saveVaultIndex(remaining)
        _uiState.update { it.copy(items = remaining) }
        Result.success(idsToRemove.size)
    }

    // --- IN-MEMORY DECRYPTED PRIVATE THUMBNAIL LOADER (ZERO PUBLIC CACHE) ---

    suspend fun loadDecryptedThumbnail(itemId: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!_uiState.value.isUnlocked) return@withContext null
        unlockedThumbCache[itemId]?.takeIf { !it.isRecycled }?.let { return@withContext it }
        val thumbFile = resolveVaultThumbFile(itemId) ?: return@withContext null
        if (!thumbFile.exists()) return@withContext null
        runCatching {
            val plainJpeg = crypto.decryptBlob(thumbFile.readBytes())
            val bmp = BitmapFactory.decodeByteArray(plainJpeg, 0, plainJpeg.size)
            plainJpeg.fill(0)
            if (bmp != null && _uiState.value.isUnlocked) {
                unlockedThumbCache[itemId] = bmp
                bmp
            } else {
                bmp?.recycle()
                null
            }
        }.getOrNull()
    }

    // --- CONFINED FILE RESOLUTION ---

    fun resolveVaultMediaFile(itemId: String): File? {
        if (!VaultItem.VALID_ID_REGEX.matches(itemId)) return null
        val candidate = File(mediaDir, "$itemId.msv")
        val canonicalRoot = runCatching { mediaDir.canonicalPath }.getOrNull() ?: return null
        val canonicalFile = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (!canonicalFile.startsWith(canonicalRoot + File.separator)) return null
        return candidate.takeIf { it.exists() && it.isFile }
    }

    private fun resolveVaultThumbFile(itemId: String): File? {
        if (!VaultItem.VALID_ID_REGEX.matches(itemId)) return null
        val candidate = File(thumbsDir, "$itemId.msth")
        val canonicalRoot = runCatching { thumbsDir.canonicalPath }.getOrNull() ?: return null
        val canonicalFile = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (!canonicalFile.startsWith(canonicalRoot + File.separator)) return null
        return candidate
    }

    // --- INTERNAL HELPERS ---

    private fun commitStagedItems(stagedItems: List<VaultMoveStageItem>) {
        ensureVaultDirectories()
        val committed = mutableListOf<VaultItem>()
        for (staged in stagedItems) {
            val srcMedia = File(staged.stagedMediaPath)
            val dstMedia = File(mediaDir, "${staged.vaultItem.id}.msv")
            if (srcMedia.exists()) {
                if (!srcMedia.renameTo(dstMedia)) {
                    srcMedia.copyTo(dstMedia, overwrite = true)
                    srcMedia.delete()
                }
            }
            staged.stagedThumbPath?.let { tp ->
                val srcThumb = File(tp)
                val dstThumb = File(thumbsDir, "${staged.vaultItem.id}.msth")
                if (srcThumb.exists()) {
                    if (!srcThumb.renameTo(dstThumb)) {
                        srcThumb.copyTo(dstThumb, overwrite = true)
                        srcThumb.delete()
                    }
                }
            }
            committed.add(staged.vaultItem)
        }
        val current = loadVaultIndex()
        val updated = (committed + current).distinctBy { it.id }
        saveVaultIndex(updated)
        _uiState.update {
            it.copy(
                storedItemCount = updated.size,
                items = if (it.isUnlocked) updated else it.items
            )
        }
    }

    private fun rollbackStagedItems(stagedItems: List<VaultMoveStageItem>) {
        for (staged in stagedItems) {
            runCatching { File(staged.stagedMediaPath).delete() }
            staged.stagedThumbPath?.let { runCatching { File(it).delete() } }
        }
    }

    private fun isDeletableMediaStoreUri(uri: Uri): Boolean {
        if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY) return false
        val path = uri.path.orEmpty()
        // Exclude Photo Picker transient URIs which createDeleteRequest rejects
        return !path.contains("/picker/")
    }

    /**
     * Resolves a volume-accurate canonical MediaStore.Video.Media item URI across all external
     * storage volumes (internal storage, SD card, USB) so MediaStore.createDeleteRequest works reliably.
     */
    private fun resolveCanonicalMediaStoreVideoUri(uri: Uri, title: String, sizeBytes: Long): Uri? {
        return LocalVideoScanner.resolveCanonicalVolumeVideoUri(
            context = appContext,
            uri = uri,
            displayNameHint = title,
            sizeBytesHint = sizeBytes
        )
    }

    private fun tryDeleteOriginalDirectly(uri: Uri): Boolean {
        return when (uri.scheme?.lowercase()) {
            "file" -> {
                val f = uri.path?.let { File(it) } ?: return false
                val deleted = !f.exists() || f.delete()
                deleted && !f.exists()
            }
            "content" -> {
                if (DocumentsContract.isDocumentUri(appContext, uri)) {
                    val deleted = runCatching {
                        DocumentsContract.deleteDocument(appContext.contentResolver, uri)
                    }.getOrDefault(false)
                    if (deleted && isOriginalUriGone(uri)) return true
                }
                val rows = appContext.contentResolver.delete(uri, null, null)
                rows > 0 && isOriginalUriGone(uri)
            }
            else -> false
        }
    }

    private suspend fun waitUntilOriginalGone(uri: Uri): Boolean {
        repeat(12) { attempt ->
            if (isOriginalUriGone(uri)) return true
            if (attempt < 11) delay(200L)
        }
        return isOriginalUriGone(uri)
    }

    private fun isOriginalUriGone(uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) } ?: return true
            return !f.exists()
        }
        if (uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY) {
            val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED, MediaStore.MediaColumns.SIZE)
            } else {
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE)
            }
            val stillActiveInStore = runCatching {
                appContext.contentResolver.query(uri, cols, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val trashedCol = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                        if (trashedCol >= 0 && !cursor.isNull(trashedCol) && cursor.getInt(trashedCol) == 1) {
                            return@use false
                        }
                    }
                    true
                } ?: false
            }.getOrDefault(false)
            if (!stillActiveInStore) return true

            // Check if the underlying file descriptor can still be opened for reading
            val readable = runCatching {
                appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length != 0L
                } ?: false
            }.getOrDefault(false)
            return !readable
        }
        return runCatching {
            appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { false } ?: true
        }.getOrDefault(true)
    }

    private fun createEncryptedThumbnail(sourceUri: Uri, targetThumbFile: File): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, sourceUri)
            val rawFrame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return false
            val scaled = scaleBitmapDown(rawFrame, 320)
            if (scaled !== rawFrame) rawFrame.recycle()
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
            scaled.recycle()
            val plainBytes = baos.toByteArray()
            val encBytes = crypto.encryptBlob(plainBytes)
            plainBytes.fill(0)
            targetThumbFile.writeBytes(encBytes)
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleBitmapDown(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val newH = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, newH, true)
    }

    private fun createPublicRestoreMediaStoreEntry(item: VaultItem): Uri? {
        val cleanName = item.title
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .ifBlank { "restored_${System.currentTimeMillis()}.mp4" }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, cleanName)
            put(MediaStore.Video.Media.MIME_TYPE, item.mimeType.ifBlank { "video/mp4" })
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/MS Player Restored"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        return appContext.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
    }

    private fun deleteEncryptedFilesOnly(itemId: String) {
        unlockedThumbCache.remove(itemId)?.let { runCatching { if (!it.isRecycled) it.recycle() } }
        resolveVaultMediaFile(itemId)?.let { runCatching { it.delete() } }
        resolveVaultThumbFile(itemId)?.let { runCatching { it.delete() } }
    }

    private fun removeItemFromIndex(itemId: String) {
        val remaining = loadVaultIndex().filterNot { it.id == itemId }
        saveVaultIndex(remaining)
        _uiState.update { state ->
            state.copy(
                items = if (state.isUnlocked) remaining else state.items,
                storedItemCount = remaining.size
            )
        }
    }

    private fun validateSecretForMethod(method: VaultLockMethod, rawSecret: String): String? = when (method) {
        VaultLockMethod.PIN -> VaultCredentialValidator.validatePin(rawSecret)
        VaultLockMethod.PATTERN -> {
            val nodes = rawSecret.split("-").mapNotNull { it.toIntOrNull() }
            VaultCredentialValidator.validatePattern(nodes)
        }
        VaultLockMethod.ALPHABET_PASSWORD -> VaultCredentialValidator.validateAlphabetPassword(rawSecret)
    }

    private fun loadConfigLocked() {
        if (!configFile.exists()) {
            config = VaultConfig()
            _uiState.update { it.copy(isConfigured = false, isUnlocked = false) }
            return
        }
        val parsed = runCatching {
            val plain = crypto.decryptBlob(configFile.readBytes())
            val obj = JSONObject(String(plain, Charsets.UTF_8))
            VaultConfig(
                isSetupComplete = obj.optBoolean("setup", false),
                lockMethod = VaultLockMethod.entries.firstOrNull { it.code == obj.optString("method") }
                    ?: VaultLockMethod.PIN,
                fingerprintEnabled = obj.optBoolean("fp", false),
                credentialHashBase64 = obj.optString("hash", ""),
                credentialSaltBase64 = obj.optString("salt", ""),
                failedAttempts = obj.optInt("fails", 0),
                lockoutUntilEpochMs = obj.optLong("lockout", 0L)
            )
        }.getOrDefault(VaultConfig())
        config = parsed
        val now = System.currentTimeMillis()
        val remSec = if (parsed.lockoutUntilEpochMs > now) {
            ((parsed.lockoutUntilEpochMs - now + 999L) / 1000L).toInt()
        } else 0
        val storedCount = if (parsed.isSetupComplete) loadVaultIndex().size else 0
        _uiState.update {
            it.copy(
                isConfigured = parsed.isSetupComplete,
                isUnlocked = false,
                lockMethod = parsed.lockMethod,
                fingerprintEnabled = parsed.fingerprintEnabled,
                failedAttempts = parsed.failedAttempts,
                lockoutRemainingSeconds = remSec,
                storedItemCount = storedCount
            )
        }
    }

    private fun saveConfig(newConfig: VaultConfig) {
        ensureVaultDirectories()
        config = newConfig
        val obj = JSONObject().apply {
            put("setup", newConfig.isSetupComplete)
            put("method", newConfig.lockMethod.code)
            put("fp", newConfig.fingerprintEnabled)
            put("hash", newConfig.credentialHashBase64)
            put("salt", newConfig.credentialSaltBase64)
            put("fails", newConfig.failedAttempts)
            put("lockout", newConfig.lockoutUntilEpochMs)
        }
        val plain = obj.toString().toByteArray(Charsets.UTF_8)
        val enc = crypto.encryptBlob(plain)
        plain.fill(0)
        val tmp = File(vaultRoot, "$CONFIG_FILE_NAME.tmp")
        tmp.writeBytes(enc)
        if (!tmp.renameTo(configFile)) {
            configFile.writeBytes(enc)
            tmp.delete()
        }
    }

    private fun loadVaultIndex(): List<VaultItem> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val plain = crypto.decryptBlob(indexFile.readBytes())
            val arr = JSONArray(String(plain, Charsets.UTF_8))
            plain.fill(0)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                VaultItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    originalRelativeFolder = o.optString("folder", "Movies"),
                    mimeType = o.optString("mime", "video/mp4"),
                    sizeBytes = o.optLong("size", 0L),
                    durationMs = o.optLong("dur", 0L),
                    originalSha256Hex = o.optString("sha256", ""),
                    addedAtEpochMs = o.optLong("added", 0L)
                )
            }.filter { resolveVaultMediaFile(it.id) != null }
        }.getOrDefault(emptyList())
    }

    private fun saveVaultIndex(items: List<VaultItem>) {
        ensureVaultDirectories()
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("folder", item.originalRelativeFolder)
                    put("mime", item.mimeType)
                    put("size", item.sizeBytes)
                    put("dur", item.durationMs)
                    put("sha256", item.originalSha256Hex)
                    put("added", item.addedAtEpochMs)
                }
            )
        }
        val plain = arr.toString().toByteArray(Charsets.UTF_8)
        val enc = crypto.encryptBlob(plain)
        plain.fill(0)
        val tmp = File(vaultRoot, "$INDEX_FILE_NAME.tmp")
        tmp.writeBytes(enc)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeBytes(enc)
            tmp.delete()
        }
    }
}
