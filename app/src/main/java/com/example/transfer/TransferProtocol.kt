package com.example.transfer

import android.net.Uri
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

enum class TransferTransport(
    val code: String,
    val displayName: String,
    val isHighSpeed: Boolean,
    val speedNote: String
) {
    WIFI_DIRECT(
        code = "wifi_direct",
        displayName = "Wi-Fi Direct",
        isHighSpeed = true,
        speedNote = "Direct peer-to-peer • up to 20–30+ MB/s on 5 GHz hardware (no internet)"
    ),
    LOCAL_WIFI(
        code = "local_wifi",
        displayName = "Local Wi-Fi",
        isHighSpeed = true,
        speedNote = "Same Wi-Fi network • up to 20–30+ MB/s on 5 GHz AC/AX (no internet)"
    ),
    HOTSPOT(
        code = "hotspot",
        displayName = "Mobile Hotspot",
        isHighSpeed = true,
        speedNote = "Direct phone hotspot • up to 20–30+ MB/s (no mobile data used)"
    ),
    BLUETOOTH(
        code = "bluetooth",
        displayName = "Bluetooth",
        isHighSpeed = false,
        speedNote = "Fallback mode • slower speeds (~0.2–2 MB/s typical)"
    );

    companion object {
        fun fromCode(code: String?): TransferTransport =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: LOCAL_WIFI
    }
}

enum class TransferDirection {
    SEND,
    RECEIVE
}

enum class TransferStage {
    IDLE,
    WAITING_FOR_APPROVAL,
    TRANSFERRING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    REJECTED,
    CANCELLED,
    FAILED
}

enum class DuplicateFilePolicy(val label: String) {
    ASK("Ask"),
    REPLACE("Replace"),
    SKIP("Skip"),
    RENAME("Rename")
}

enum class FileTransferStatus(val label: String) {
    PENDING("Queued"),
    TRANSFERRING("Transferring"),
    VERIFYING("Verifying"),
    COMPLETED("Verified"),
    SKIPPED("Skipped"),
    PAUSED("Paused"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class TransferItemDescriptor(
    val uri: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String
)

data class TransferFileProgressItem(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val transferredBytes: Long = 0L,
    val status: FileTransferStatus = FileTransferStatus.PENDING,
    val statusDetail: String = "",
    val resumedFromBytes: Long = 0L
) {
    val isAudio: Boolean
        get() = TransferProtocol.isAudioMedia(fileName, mimeType)

    val progressFraction: Float
        get() = when {
            status == FileTransferStatus.COMPLETED || status == FileTransferStatus.SKIPPED -> 1f
            sizeBytes > 0L -> (transferredBytes.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class DuplicateConflictPrompt(
    val fileName: String,
    val existingSizeBytes: Long,
    val incomingSizeBytes: Long,
    val isAudio: Boolean,
    val suggestedRename: String
)

data class ResumableTransferInfo(
    val peer: DiscoveredMsPeer,
    val pairingToken: String,
    val remainingFiles: List<TransferItemDescriptor>,
    val failedReason: String
)

data class DiscoveredMsPeer(
    val id: String,
    val deviceName: String,
    val hostAddress: String,
    val port: Int,
    val transport: TransferTransport,
    val pairingToken: String? = null,
    val wifiP2pDeviceAddress: String? = null,
    val bluetoothAddress: String? = null
)

data class PairingPayload(
    val appMagic: String = TransferProtocol.APP_PROTOCOL_MAGIC,
    val deviceName: String,
    val hostAddress: String,
    val port: Int,
    val pairingToken: String,
    val transport: TransferTransport,
    val bluetoothAddress: String? = null
)

data class IncomingTransferRequest(
    val senderDeviceName: String,
    val transport: TransferTransport,
    val files: List<TransferItemDescriptor>,
    val totalBytes: Long
)

data class ActiveTransferSession(
    val direction: TransferDirection = TransferDirection.SEND,
    val transport: TransferTransport = TransferTransport.LOCAL_WIFI,
    val peerName: String = "",
    val stage: TransferStage = TransferStage.IDLE,
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val verifiedCount: Int = 0,
    val statusMessage: String = "",
    val skippedCount: Int = 0,
    val resumedCount: Int = 0,
    val elapsedSeconds: Long = 0L,
    val averageSpeedBytesPerSec: Long = 0L,
    val savedFolderSummary: String = "",
    val fileItems: List<TransferFileProgressItem> = emptyList()
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt()

    val speedMbPerSec: Float
        get() = speedBytesPerSec.toFloat() / (1024f * 1024f)
}

/**
 * Exclusive MS Player-to-MS Player wire protocol utilities:
 * - Strict protocol magic ("MS_PLAYER_TRANSFER_V1") rejects non-MS-Player devices.
 * - Constant-time pairing token verification.
 * - QR pairing URI serialization & parsing.
 * - Safe incoming filename sanitization + format/extension preservation for Video & Audio.
 * - Byte-offset Resume negotiation & Duplicate file policy framing.
 * - Accurate real-time MB/s and ETA helpers (never fakes transfer speeds).
 */
object TransferProtocol {
    const val APP_PROTOCOL_MAGIC = "MS_PLAYER_TRANSFER_V1"
    const val NSD_SERVICE_TYPE = "_msplayer._tcp."
    const val BLUETOOTH_SERVICE_NAME = "MSPlayerTransfer"
    const val BLUETOOTH_UUID_STRING = "b4d93f10-9a7e-4d52-a81c-5d6219e84a01"
    const val DEFAULT_TCP_PORT = 48921
    const val IO_BUFFER_BYTES = 512 * 1024 // 512 KB high-throughput socket chunks
    const val SOCKET_BUFFER_BYTES = 4 * 1024 * 1024 // 4 MB TCP send/receive window for 5GHz/Wi-Fi 6 speeds
    const val MAX_FILES_PER_BATCH = 500
    const val MAX_METADATA_STRING_LEN = 256

    const val FRAME_HELLO = 1
    const val FRAME_APPROVAL = 2
    const val FRAME_FILE_HEADER = 3
    const val FRAME_FILE_DATA = 4
    const val FRAME_FILE_DIGEST = 5
    const val FRAME_FILE_ACK = 6
    const val FRAME_SESSION_DONE = 7
    const val FRAME_CANCEL = 8
    const val FRAME_RESUME_OFFSET = 10

    const val RESUME_ACTION_FRESH = 0
    const val RESUME_ACTION_RESUME = 1
    const val RESUME_ACTION_SKIP = 2

    val SUPPORTED_VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "m4v", "3gp", "flv", "ts", "mpg", "mpeg", "wmv"
    )
    val SUPPORTED_AUDIO_EXTENSIONS = setOf(
        "mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "wma", "amr", "mid"
    )
    val ALL_SUPPORTED_MEDIA_EXTENSIONS = SUPPORTED_VIDEO_EXTENSIONS + SUPPORTED_AUDIO_EXTENSIONS

    private val secureRandom = SecureRandom()
    private val TOKEN_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generatePairingToken(length: Int = 6): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(TOKEN_ALPHABET[secureRandom.nextInt(TOKEN_ALPHABET.length)])
        }
        return sb.toString()
    }

    fun verifyPairingToken(expected: String, provided: String): Boolean {
        if (expected.isBlank() || provided.isBlank()) return false
        val a = expected.trim().uppercase(Locale.US).toByteArray(Charsets.UTF_8)
        val b = provided.trim().uppercase(Locale.US).toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(a, b)
    }

    fun encodePairingUri(payload: PairingPayload): String {
        val builder = Uri.Builder()
            .scheme("msplayer")
            .authority("pair")
            .appendQueryParameter("magic", APP_PROTOCOL_MAGIC)
            .appendQueryParameter("name", payload.deviceName.take(48))
            .appendQueryParameter("host", payload.hostAddress)
            .appendQueryParameter("port", payload.port.toString())
            .appendQueryParameter("token", payload.pairingToken)
            .appendQueryParameter("transport", payload.transport.code)
        if (!payload.bluetoothAddress.isNullOrBlank()) {
            builder.appendQueryParameter("bt", payload.bluetoothAddress)
        }
        return builder.build().toString()
    }

    fun parsePairingUri(raw: String?): PairingPayload? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (!trimmed.startsWith("msplayer://pair", ignoreCase = true)) return null
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        val magic = parsed.getQueryParameter("magic") ?: return null
        if (magic != APP_PROTOCOL_MAGIC) return null

        val host = parsed.getQueryParameter("host")?.trim().orEmpty()
        val port = parsed.getQueryParameter("port")?.toIntOrNull() ?: return null
        val token = parsed.getQueryParameter("token")?.trim().orEmpty()
        val name = parsed.getQueryParameter("name")?.trim().orEmpty().ifBlank { "MS Player Device" }
        val transport = TransferTransport.fromCode(parsed.getQueryParameter("transport"))
        val bt = parsed.getQueryParameter("bt")?.trim()?.takeIf { it.isNotBlank() }

        if (port !in 1024..65535 || token.length < 4) return null
        if (host.isBlank() && bt == null) return null

        return PairingPayload(
            appMagic = magic,
            deviceName = name.take(48),
            hostAddress = host,
            port = port,
            pairingToken = token,
            transport = transport,
            bluetoothAddress = bt
        )
    }

    fun sanitizeIncomingFileName(rawName: String, fallbackExt: String = "mp4"): String {
        val stripped = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace("..", "_")
            .replace(Regex("[^a-zA-Z0-9._\\- ()\\[\\]]"), "_")
            .trim()
            .trimStart('.')
            .take(120)
        return stripped.ifBlank { "MS_Received_${System.currentTimeMillis()}.$fallbackExt" }
    }

    fun extractExtension(fileName: String): String {
        val clean = fileName.substringAfterLast('/').substringAfterLast('\\')
        val dot = clean.lastIndexOf('.')
        if (dot <= 0 || dot >= clean.length - 1) return ""
        return clean.substring(dot + 1).lowercase(Locale.US)
    }

    fun isAudioMedia(fileName: String, mimeType: String): Boolean {
        if (mimeType.startsWith("audio/", ignoreCase = true)) return true
        if (mimeType.startsWith("video/", ignoreCase = true)) return false
        return extractExtension(fileName) in SUPPORTED_AUDIO_EXTENSIONS
    }

    fun isSupportedTransferMedia(fileName: String, mimeType: String): Boolean {
        val mime = mimeType.trim().lowercase(Locale.US)
        if (mime.startsWith("video/") || mime.startsWith("audio/")) return true
        val ext = extractExtension(fileName)
        return ext in ALL_SUPPORTED_MEDIA_EXTENSIONS
    }

    fun extensionForMime(mimeType: String, isAudioHint: Boolean): String {
        return when (mimeType.trim().lowercase(Locale.US)) {
            "video/mp4" -> "mp4"
            "video/x-matroska", "video/mkv" -> "mkv"
            "video/x-msvideo", "video/avi", "video/msvideo" -> "avi"
            "video/quicktime" -> "mov"
            "video/webm" -> "webm"
            "video/3gpp" -> "3gp"
            "video/x-flv" -> "flv"
            "video/mp2t" -> "ts"
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/wav", "audio/x-wav", "audio/vnd.wave" -> "wav"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/aac", "audio/aacp" -> "aac"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/x-ms-wma" -> "wma"
            else -> if (isAudioHint) "mp3" else "mp4"
        }
    }

    fun mimeTypeForExtension(ext: String, fallbackMime: String): String {
        return when (ext.lowercase(Locale.US)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "flv" -> "video/x-flv"
            "ts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            else -> fallbackMime.ifBlank { "application/octet-stream" }
        }
    }

    /**
     * Preserves original video/audio extensions cleanly while blocking path traversal.
     */
    fun resolveSafeMediaFileName(rawName: String, mimeType: String): String {
        val isAudio = isAudioMedia(rawName, mimeType)
        val fallbackExt = extensionForMime(mimeType, isAudio)
        val sanitized = sanitizeIncomingFileName(rawName, fallbackExt)
        val currentExt = extractExtension(sanitized)
        return if (currentExt in ALL_SUPPORTED_MEDIA_EXTENSIONS) {
            sanitized
        } else {
            val base = sanitized.take(110).ifBlank { "MS_Media_${System.currentTimeMillis()}" }
            "$base.$fallbackExt"
        }
    }

    fun suggestRenamedFileName(fileName: String, attempt: Int): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0 && dot < fileName.length - 1) {
            val base = fileName.substring(0, dot)
            val ext = fileName.substring(dot + 1)
            "$base ($attempt).$ext"
        } else {
            "$fileName ($attempt)"
        }
    }

    fun stagingKeyForFile(fileName: String, sizeBytes: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${fileName.lowercase(Locale.US)}:$sizeBytes".toByteArray(Charsets.UTF_8))
        return digest.toHexLower().take(20)
    }

    fun computeEtaSeconds(remainingBytes: Long, speedBytesPerSec: Long): Long {
        if (remainingBytes <= 0L) return 0L
        if (speedBytesPerSec <= 0L) return -1L
        return (remainingBytes / speedBytesPerSec).coerceAtLeast(1L)
    }

    fun formatSpeedMbps(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0.00 MB/s"
        val mbps = bytesPerSec / (1024.0 * 1024.0)
        return if (mbps >= 0.1) {
            String.format(Locale.US, "%.2f MB/s", mbps)
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "--:--"
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun ByteArray.toHexLower(): String {
        val digits = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = digits[v ushr 4]
            out[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(out)
    }
}
