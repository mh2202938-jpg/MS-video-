package com.example.admin

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AdminPasswordLength(val length: Int, val label: String) {
    LEN_4(4, "4 Characters"),
    LEN_6(6, "6 Characters"),
    LEN_8(8, "8 Characters");

    companion object {
        fun fromLength(length: Int): AdminPasswordLength {
            return entries.firstOrNull { it.length == length } ?: LEN_6
        }
    }
}

enum class AdminSessionTimeout(val durationMs: Long, val label: String) {
    MIN_5(5L * 60_000L, "5 Minutes"),
    MIN_15(15L * 60_000L, "15 Minutes"),
    MIN_30(30L * 60_000L, "30 Minutes"),
    MIN_60(60L * 60_000L, "60 Minutes"),
    LOCK_ON_EXIT(0L, "Lock on Exit");

    companion object {
        fun fromName(raw: String?): AdminSessionTimeout {
            return entries.firstOrNull { it.name == raw } ?: MIN_15
        }
    }
}

data class AdminSecurityState(
    val isPasswordConfigured: Boolean = false,
    val isAuthenticated: Boolean = false,
    val passwordLength: AdminPasswordLength = AdminPasswordLength.LEN_6,
    val sessionTimeout: AdminSessionTimeout = AdminSessionTimeout.MIN_15,
    val failedAttempts: Int = 0,
    val cooldownUntilMs: Long = 0L,
    val sessionExpiresAtMs: Long = 0L,
    val hasCustomKeyword: Boolean = false
)

sealed class AdminAuthResult {
    data object Success : AdminAuthResult()
    data class Error(val message: String, val cooldownRemainingSec: Long = 0L) : AdminAuthResult()
}

/**
 * Owner-controlled, zero-plaintext Admin Authentication & Hidden Search Trigger manager.
 *
 * Security guarantees:
 * - Zero hardcoded default PIN or password; owner sets their own alphanumeric credential on first setup.
 * - Mandatory Alphabet + Number validation with configurable 4, 6, or 8 character length.
 * - Both Admin Password and Search Trigger Keyword are stored exclusively as salted PBKDF2WithHmacSHA256 hashes.
 * - Progressive lockout cooldown on repeated failed login attempts (persisted across app restarts).
 * - Session timeout enforcement (5m, 15m, 30m, 60m, or Lock on Exit) and instant manual logout.
 */
class AdminSecurityManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "ms_player_admin_security_vault"
        private const val KEY_PWD_HASH = "pwd_hash"
        private const val KEY_PWD_SALT = "pwd_salt"
        private const val KEY_PWD_LEN = "pwd_len"
        private const val KEY_KEYWORD_HASH = "kw_hash"
        private const val KEY_KEYWORD_SALT = "kw_salt"
        private const val KEY_HAS_CUSTOM_KEYWORD = "has_custom_kw"
        private const val KEY_SESSION_TIMEOUT = "session_timeout"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_COOLDOWN_UNTIL = "cooldown_until"

        private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
        private const val PBKDF2_ITERATIONS = 65_536
        private const val HASH_KEY_BITS = 256
        private const val SALT_BYTES = 16

        private const val MAX_ATTEMPTS_BEFORE_COOLDOWN = 3

        // Normalized initial search trigger phrase ("admin dashboard") salted & hashed on first bootstrap
        // so plaintext is never persisted to disk and can be replaced anytime by the owner.
        private const val INITIAL_TRIGGER_PHRASE = "admin dashboard"

        /**
         * Validates that [rawPassword] has the exact required [requiredLength] (4, 6, or 8),
         * contains ONLY ASCII letters and digits, and includes BOTH at least one letter AND at least one number.
         */
        fun validatePasswordPolicy(rawPassword: String, requiredLength: AdminPasswordLength): String? {
            if (rawPassword.length != requiredLength.length) {
                return "Password must be exactly ${requiredLength.length} characters."
            }
            if (!rawPassword.all { it.isLetterOrDigit() && it.code < 128 }) {
                return "Use only English letters (A-Z) and numbers (0-9)."
            }
            val hasLetter = rawPassword.any { it in 'a'..'z' || it in 'A'..'Z' }
            val hasDigit = rawPassword.any { it in '0'..'9' }
            if (!hasLetter || !hasDigit) {
                return "Password must combine both letters and numbers (e.g., MS2026)."
            }
            return null
        }

        fun normalizeKeyword(rawKeyword: String): String {
            return rawKeyword.trim().replace(Regex("\\s+"), " ").lowercase(Locale.US)
        }

        fun validateKeyword(rawKeyword: String): String? {
            val normalized = normalizeKeyword(rawKeyword)
            if (normalized.length < 4) {
                return "Search trigger keyword must be at least 4 characters."
            }
            if (normalized.length > 48) {
                return "Search trigger keyword must be 48 characters or fewer."
            }
            return null
        }

        fun computeCooldownSeconds(failedAttempts: Int): Long {
            if (failedAttempts < MAX_ATTEMPTS_BEFORE_COOLDOWN) return 0L
            return when (failedAttempts) {
                3 -> 30L
                4 -> 60L
                5 -> 120L
                else -> 300L
            }
        }

        internal fun generateSalt(): ByteArray {
            val bytes = ByteArray(SALT_BYTES)
            SecureRandom().nextBytes(bytes)
            return bytes
        }

        internal fun deriveHash(secret: String, salt: ByteArray): ByteArray {
            val spec = PBEKeySpec(secret.toCharArray(), salt, PBKDF2_ITERATIONS, HASH_KEY_BITS)
            return try {
                SecretKeyFactory.getInstance(PBKDF2_ALGO).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<AdminSecurityState> = _state.asStateFlow()

    init {
        ensureInitialTriggerHashSeeded()
    }

    private fun loadInitialState(): AdminSecurityState {
        val isConfigured = !prefs.getString(KEY_PWD_HASH, null).isNullOrBlank() &&
            !prefs.getString(KEY_PWD_SALT, null).isNullOrBlank()
        val length = AdminPasswordLength.fromLength(prefs.getInt(KEY_PWD_LEN, AdminPasswordLength.LEN_6.length))
        val timeout = AdminSessionTimeout.fromName(prefs.getString(KEY_SESSION_TIMEOUT, null))
        val failed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
        val cooldown = prefs.getLong(KEY_COOLDOWN_UNTIL, 0L)
        val hasCustomKw = prefs.getBoolean(KEY_HAS_CUSTOM_KEYWORD, false)
        return AdminSecurityState(
            isPasswordConfigured = isConfigured,
            isAuthenticated = false,
            passwordLength = length,
            sessionTimeout = timeout,
            failedAttempts = failed,
            cooldownUntilMs = cooldown,
            sessionExpiresAtMs = 0L,
            hasCustomKeyword = hasCustomKw
        )
    }

    private fun ensureInitialTriggerHashSeeded() {
        val existingHash = prefs.getString(KEY_KEYWORD_HASH, null)
        val existingSalt = prefs.getString(KEY_KEYWORD_SALT, null)
        if (existingHash.isNullOrBlank() || existingSalt.isNullOrBlank()) {
            val salt = generateSalt()
            val hash = deriveHash(normalizeKeyword(INITIAL_TRIGGER_PHRASE), salt)
            prefs.edit()
                .putString(KEY_KEYWORD_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
                .putString(KEY_KEYWORD_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putBoolean(KEY_HAS_CUSTOM_KEYWORD, false)
                .apply()
        }
    }

    /**
     * Checks if [rawQuery] exactly matches the hashed hidden search trigger keyword.
     * Should ONLY be invoked when the user explicitly clicks the Search submit button.
     */
    fun matchesSearchTrigger(rawQuery: String): Boolean {
        val normalized = normalizeKeyword(rawQuery)
        if (normalized.isEmpty()) return false
        ensureInitialTriggerHashSeeded()
        val storedHashB64 = prefs.getString(KEY_KEYWORD_HASH, null) ?: return false
        val storedSaltB64 = prefs.getString(KEY_KEYWORD_SALT, null) ?: return false
        return runCatching {
            val storedHash = Base64.decode(storedHashB64, Base64.NO_WRAP)
            val salt = Base64.decode(storedSaltB64, Base64.NO_WRAP)
            val candidateHash = deriveHash(normalized, salt)
            MessageDigest.isEqual(storedHash, candidateHash)
        }.getOrDefault(false)
    }

    /**
     * First-time owner password creation (no hardcoded default password).
     */
    fun setupInitialPassword(
        password: String,
        confirmPassword: String,
        length: AdminPasswordLength,
        nowMs: Long = System.currentTimeMillis()
    ): AdminAuthResult {
        if (_state.value.isPasswordConfigured) {
            return AdminAuthResult.Error("Admin password is already configured. Please sign in.")
        }
        val validationError = validatePasswordPolicy(password, length)
        if (validationError != null) {
            return AdminAuthResult.Error(validationError)
        }
        if (password != confirmPassword) {
            return AdminAuthResult.Error("Passwords do not match.")
        }

        val salt = generateSalt()
        val hash = deriveHash(password, salt)
        prefs.edit()
            .putString(KEY_PWD_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putString(KEY_PWD_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putInt(KEY_PWD_LEN, length.length)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_COOLDOWN_UNTIL, 0L)
            .apply()

        val timeout = _state.value.sessionTimeout
        val expiresAt = if (timeout.durationMs > 0L) nowMs + timeout.durationMs else Long.MAX_VALUE
        _state.update {
            it.copy(
                isPasswordConfigured = true,
                isAuthenticated = true,
                passwordLength = length,
                failedAttempts = 0,
                cooldownUntilMs = 0L,
                sessionExpiresAtMs = expiresAt
            )
        }
        return AdminAuthResult.Success
    }

    /**
     * Verifies admin credentials when the user manually clicks the Search button on Admin Login.
     */
    fun verifyLogin(password: String, nowMs: Long = System.currentTimeMillis()): AdminAuthResult {
        val current = _state.value
        if (!current.isPasswordConfigured) {
            return AdminAuthResult.Error("No admin password set yet. Complete initial setup first.")
        }

        if (current.cooldownUntilMs > nowMs) {
            val remainSec = ((current.cooldownUntilMs - nowMs) + 999L) / 1000L
            return AdminAuthResult.Error(
                message = "Too many wrong attempts. Try again in ${remainSec}s.",
                cooldownRemainingSec = remainSec
            )
        }

        val validationError = validatePasswordPolicy(password, current.passwordLength)
        if (validationError != null) {
            return recordFailedAttempt(nowMs, validationError)
        }

        val storedHashB64 = prefs.getString(KEY_PWD_HASH, null)
        val storedSaltB64 = prefs.getString(KEY_PWD_SALT, null)
        if (storedHashB64.isNullOrBlank() || storedSaltB64.isNullOrBlank()) {
            return AdminAuthResult.Error("Admin security store missing. Please set up again.")
        }

        val matched = runCatching {
            val storedHash = Base64.decode(storedHashB64, Base64.NO_WRAP)
            val salt = Base64.decode(storedSaltB64, Base64.NO_WRAP)
            val candidateHash = deriveHash(password, salt)
            MessageDigest.isEqual(storedHash, candidateHash)
        }.getOrDefault(false)

        if (!matched) {
            return recordFailedAttempt(nowMs, "Incorrect Admin Password.")
        }

        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_COOLDOWN_UNTIL, 0L)
            .apply()

        val timeout = current.sessionTimeout
        val expiresAt = if (timeout.durationMs > 0L) nowMs + timeout.durationMs else Long.MAX_VALUE
        _state.update {
            it.copy(
                isAuthenticated = true,
                failedAttempts = 0,
                cooldownUntilMs = 0L,
                sessionExpiresAtMs = expiresAt
            )
        }
        return AdminAuthResult.Success
    }

    private fun recordFailedAttempt(nowMs: Long, baseMessage: String): AdminAuthResult.Error {
        val nextAttempts = _state.value.failedAttempts + 1
        val cooldownSec = computeCooldownSeconds(nextAttempts)
        val cooldownUntil = if (cooldownSec > 0L) nowMs + cooldownSec * 1000L else 0L

        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, nextAttempts)
            .putLong(KEY_COOLDOWN_UNTIL, cooldownUntil)
            .apply()

        _state.update {
            it.copy(
                failedAttempts = nextAttempts,
                cooldownUntilMs = cooldownUntil
            )
        }

        val msg = if (cooldownSec > 0L) {
            "$baseMessage Locked for ${cooldownSec}s after $nextAttempts failed attempts."
        } else {
            val left = (MAX_ATTEMPTS_BEFORE_COOLDOWN - nextAttempts).coerceAtLeast(1)
            "$baseMessage ($left attempt(s) left before cooldown)"
        }
        return AdminAuthResult.Error(msg, cooldownSec)
    }

    /**
     * Checks whether the current Admin session is still valid, expiring automatically if timed out.
     */
    fun refreshSessionValidity(nowMs: Long = System.currentTimeMillis()): Boolean {
        val cur = _state.value
        if (!cur.isAuthenticated) return false
        if (cur.sessionTimeout != AdminSessionTimeout.LOCK_ON_EXIT &&
            cur.sessionExpiresAtMs > 0L &&
            nowMs >= cur.sessionExpiresAtMs
        ) {
            logout()
            return false
        }
        return true
    }

    fun touchSessionActivity(nowMs: Long = System.currentTimeMillis()) {
        val cur = _state.value
        if (!cur.isAuthenticated) return
        if (cur.sessionTimeout != AdminSessionTimeout.LOCK_ON_EXIT) {
            if (nowMs >= cur.sessionExpiresAtMs) {
                logout()
            } else {
                _state.update { it.copy(sessionExpiresAtMs = nowMs + cur.sessionTimeout.durationMs) }
            }
        }
    }

    fun onDashboardExited() {
        if (_state.value.sessionTimeout == AdminSessionTimeout.LOCK_ON_EXIT) {
            logout()
        }
    }

    fun logout() {
        _state.update {
            it.copy(
                isAuthenticated = false,
                sessionExpiresAtMs = 0L
            )
        }
    }

    /**
     * Changes the Admin Search Trigger Keyword (requires active authenticated session + current password).
     */
    fun updateSearchTriggerKeyword(
        currentPassword: String,
        newKeyword: String,
        nowMs: Long = System.currentTimeMillis()
    ): AdminAuthResult {
        if (!refreshSessionValidity(nowMs)) {
            return AdminAuthResult.Error("Admin session expired. Please sign in again.")
        }
        val kwError = validateKeyword(newKeyword)
        if (kwError != null) return AdminAuthResult.Error(kwError)

        if (!verifyCurrentPasswordDirect(currentPassword)) {
            return AdminAuthResult.Error("Current Admin Password is incorrect.")
        }

        val normalized = normalizeKeyword(newKeyword)
        val salt = generateSalt()
        val hash = deriveHash(normalized, salt)
        prefs.edit()
            .putString(KEY_KEYWORD_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putString(KEY_KEYWORD_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putBoolean(KEY_HAS_CUSTOM_KEYWORD, true)
            .apply()

        _state.update { it.copy(hasCustomKeyword = true) }
        return AdminAuthResult.Success
    }

    /**
     * Changes the Admin Password and optional character length (4, 6, or 8 chars).
     */
    fun updatePassword(
        currentPassword: String,
        newPassword: String,
        confirmNewPassword: String,
        newLength: AdminPasswordLength,
        nowMs: Long = System.currentTimeMillis()
    ): AdminAuthResult {
        if (!refreshSessionValidity(nowMs)) {
            return AdminAuthResult.Error("Admin session expired. Please sign in again.")
        }
        if (!verifyCurrentPasswordDirect(currentPassword)) {
            return AdminAuthResult.Error("Current Admin Password is incorrect.")
        }
        val validationError = validatePasswordPolicy(newPassword, newLength)
        if (validationError != null) {
            return AdminAuthResult.Error(validationError)
        }
        if (newPassword != confirmNewPassword) {
            return AdminAuthResult.Error("New passwords do not match.")
        }

        val salt = generateSalt()
        val hash = deriveHash(newPassword, salt)
        prefs.edit()
            .putString(KEY_PWD_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putString(KEY_PWD_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putInt(KEY_PWD_LEN, newLength.length)
            .apply()

        _state.update { it.copy(passwordLength = newLength) }
        return AdminAuthResult.Success
    }

    fun updateSessionTimeout(
        timeout: AdminSessionTimeout,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (!_state.value.isAuthenticated) return
        prefs.edit().putString(KEY_SESSION_TIMEOUT, timeout.name).apply()
        val newExpires = if (timeout.durationMs > 0L) nowMs + timeout.durationMs else Long.MAX_VALUE
        _state.update {
            it.copy(
                sessionTimeout = timeout,
                sessionExpiresAtMs = newExpires
            )
        }
    }

    private fun verifyCurrentPasswordDirect(rawPassword: String): Boolean {
        val storedHashB64 = prefs.getString(KEY_PWD_HASH, null) ?: return false
        val storedSaltB64 = prefs.getString(KEY_PWD_SALT, null) ?: return false
        return runCatching {
            val storedHash = Base64.decode(storedHashB64, Base64.NO_WRAP)
            val salt = Base64.decode(storedSaltB64, Base64.NO_WRAP)
            val candidateHash = deriveHash(rawPassword, salt)
            MessageDigest.isEqual(storedHash, candidateHash)
        }.getOrDefault(false)
    }

    fun remainingCooldownSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val until = _state.value.cooldownUntilMs
        return if (until > nowMs) ((until - nowMs) + 999L) / 1000L else 0L
    }
}
