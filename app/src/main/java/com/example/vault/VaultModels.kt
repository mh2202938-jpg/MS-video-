package com.example.vault

import android.app.PendingIntent
import android.content.IntentSender

enum class VaultLockMethod(val code: String) {
    PIN("PIN"),
    PATTERN("PATTERN"),
    ALPHABET_PASSWORD("PASSWORD")
}

data class VaultItem(
    val id: String,
    val title: String,
    val originalRelativeFolder: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val originalSha256Hex: String,
    val addedAtEpochMs: Long
) {
    val vaultUri: String
        get() = "$VAULT_URI_SCHEME://$id"

    companion object {
        const val VAULT_URI_SCHEME = "msvault"

        fun isVaultUri(uri: String?): Boolean =
            uri?.startsWith("$VAULT_URI_SCHEME://") == true

        fun extractId(uri: String): String? {
            if (!isVaultUri(uri)) return null
            val id = uri.removePrefix("$VAULT_URI_SCHEME://").substringBefore('?').substringBefore('#')
            return id.takeIf { VALID_ID_REGEX.matches(it) }
        }

        val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_-]{8,64}$")
    }
}

data class VaultConfig(
    val isSetupComplete: Boolean = false,
    val lockMethod: VaultLockMethod = VaultLockMethod.PIN,
    val fingerprintEnabled: Boolean = false,
    val credentialHashBase64: String = "",
    val credentialSaltBase64: String = "",
    val failedAttempts: Int = 0,
    val lockoutUntilEpochMs: Long = 0L
)

data class VaultMoveStageItem(
    val vaultItem: VaultItem,
    val sourceUri: String,
    val deleteTargetUri: String = sourceUri,
    val stagedMediaPath: String,
    val stagedThumbPath: String?
)

data class PendingDeleteConfirmation(
    val intentSender: IntentSender,
    val stagedItems: List<VaultMoveStageItem>,
    val requestId: String = java.util.UUID.randomUUID().toString(),
    val pendingIntent: PendingIntent? = null
)

data class VaultOperationProgress(
    val isActive: Boolean = false,
    val stageLabel: String = "",
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val progressFraction: Float = -1f,
    val canCancel: Boolean = false
)

data class VaultUiState(
    val isConfigured: Boolean = false,
    val isUnlocked: Boolean = false,
    val lockMethod: VaultLockMethod = VaultLockMethod.PIN,
    val fingerprintEnabled: Boolean = false,
    val isBiometricHardwareAvailable: Boolean = false,
    val failedAttempts: Int = 0,
    val lockoutRemainingSeconds: Int = 0,
    val items: List<VaultItem> = emptyList(),
    val storedItemCount: Int = 0,
    val operationProgress: VaultOperationProgress = VaultOperationProgress(),
    val pendingDeleteConfirmation: PendingDeleteConfirmation? = null
)

object VaultCredentialValidator {

    fun validatePin(pin: String): String? {
        if (pin.length < 6) return "PIN must be at least 6 digits."
        if (pin.length > 16) return "PIN cannot exceed 16 digits."
        if (!pin.all { it.isDigit() }) return "PIN must contain digits 0-9 only."
        return null
    }

    fun validatePattern(nodes: List<Int>): String? {
        if (nodes.size < 4) return "Connect at least 4 dots for your pattern."
        if (nodes.any { it !in 0..8 }) return "Invalid pattern nodes."
        if (nodes.distinct().size != nodes.size) return "Pattern cannot repeat the same dot."
        return null
    }

    fun encodePattern(nodes: List<Int>): String = nodes.joinToString("-")

    fun validateAlphabetPassword(password: String): String? {
        if (password.length < 6) return "Password must be at least 6 characters."
        if (password.length > 64) return "Password is too long (max 64 characters)."
        val hasLetter = password.any { it in 'A'..'Z' || it in 'a'..'z' }
        if (!hasLetter) return "Password must include at least one alphabet letter (A-Z or a-z)."
        val validChars = password.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' }
        if (!validChars) return "Use alphabet letters (A-Z, a-z) and optional numbers (0-9)."
        return null
    }
}
