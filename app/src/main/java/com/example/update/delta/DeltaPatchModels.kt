package com.example.update.delta

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class UpdatePublishStatus(val wireValue: String, val displayLabel: String) {
    PUBLISHED("published", "Published"),
    PAUSED("paused", "Paused"),
    DISABLED("disabled", "Disabled");

    companion object {
        fun fromWire(raw: String?): UpdatePublishStatus {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "paused", "pause", "hold" -> PAUSED
                "disabled", "disable", "off", "revoked" -> DISABLED
                else -> PUBLISHED
            }
        }
    }
}

enum class UpdateDeliveryMethod(val wireValue: String, val displayLabel: String) {
    DELTA_PATCH("delta_patch", "Delta Update"),
    FULL_APK_FALLBACK("full_apk_fallback", "Full Update (Fallback)"),
    FULL_APK_ONLY("full_apk_only", "Full Update");

    companion object {
        fun fromWire(raw: String?): UpdateDeliveryMethod {
            return when (raw?.trim()?.lowercase(Locale.US)) {
                "delta_patch", "delta", "patch" -> DELTA_PATCH
                "full_apk_fallback", "fallback" -> FULL_APK_FALLBACK
                else -> FULL_APK_ONLY
            }
        }
    }
}

data class DeltaPatchEntry(
    val fromVersionCode: Int,
    val fromVersionName: String = "",
    val baseApkSha256: String = "",
    val patchUrl: String,
    val patchSha256: String = "",
    val patchSizeBytes: Long = 0L
) {
    fun toJsonMap(): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("fromVersionCode", fromVersionCode)
        if (fromVersionName.isNotBlank()) put("fromVersionName", fromVersionName)
        if (baseApkSha256.isNotBlank()) put("baseApkSha256", baseApkSha256.lowercase(Locale.US))
        put("patchUrl", patchUrl.trim())
        if (patchSha256.isNotBlank()) put("patchSha256", patchSha256.lowercase(Locale.US))
        if (patchSizeBytes > 0L) put("patchSizeBytes", patchSizeBytes)
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("fromVersionCode", fromVersionCode)
        if (fromVersionName.isNotBlank()) put("fromVersionName", fromVersionName)
        if (baseApkSha256.isNotBlank()) put("baseApkSha256", baseApkSha256.lowercase(Locale.US))
        put("patchUrl", patchUrl.trim())
        if (patchSha256.isNotBlank()) put("patchSha256", patchSha256.lowercase(Locale.US))
        if (patchSizeBytes > 0L) put("patchSizeBytes", patchSizeBytes)
    }

    companion object {
        fun fromJsonMap(map: Map<String, Any?>): DeltaPatchEntry? {
            val fromCode = map.intVal("fromVersionCode", 0)
            val url = map.str("patchUrl", "").trim()
            if (fromCode <= 0 || url.isEmpty()) return null
            return DeltaPatchEntry(
                fromVersionCode = fromCode,
                fromVersionName = map.str("fromVersionName", "").trim(),
                baseApkSha256 = map.str("baseApkSha256", "").trim().lowercase(Locale.US),
                patchUrl = url,
                patchSha256 = map.str("patchSha256", "").trim().lowercase(Locale.US),
                patchSizeBytes = map.longVal("patchSizeBytes", 0L).coerceAtLeast(0L)
            )
        }

        fun fromJsonObject(obj: JSONObject): DeltaPatchEntry? {
            val fromCode = obj.optInt("fromVersionCode", 0)
            val url = obj.optString("patchUrl", "").trim()
            if (fromCode <= 0 || url.isEmpty()) return null
            return DeltaPatchEntry(
                fromVersionCode = fromCode,
                fromVersionName = obj.optString("fromVersionName", "").trim(),
                baseApkSha256 = obj.optString("baseApkSha256", "").trim().lowercase(Locale.US),
                patchUrl = url,
                patchSha256 = obj.optString("patchSha256", "").trim().lowercase(Locale.US),
                patchSizeBytes = obj.optLong("patchSizeBytes", 0L).coerceAtLeast(0L)
            )
        }
    }
}

data class SmartUpdateManifest(
    val updateId: String,
    val packageId: String = EXPECTED_MS_PLAYER_PACKAGE,
    val targetVersionCode: Int,
    val targetVersionName: String,
    val publishStatus: UpdatePublishStatus = UpdatePublishStatus.PUBLISHED,
    val releaseNotes: String = "",
    val publishedAt: String = todayIsoTimestamp(),
    val fullApkUrl: String,
    val fullApkSha256: String = "",
    val fullApkSizeBytes: Long = 0L,
    val signingCertSha256: String = "",
    val targetApkSha256: String = "",
    val patches: List<DeltaPatchEntry> = emptyList()
) {
    companion object {
        const val EXPECTED_MS_PLAYER_PACKAGE = "com.aistudio.msplayer.vdkxmr"

        fun todayIsoTimestamp(): String {
            return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
        }

        fun fromJson(rawJson: String): SmartUpdateManifest? {
            return runCatching {
                val obj = PureJson.parseObject(rawJson) ?: return null
                val updateId = obj.str("updateId", obj.str("noticeId", "")).trim()
                val targetCode = obj.intVal("targetVersionCode", obj.intVal("versionCode", 0))
                val targetName = obj.str("targetVersionName", obj.str("latestVersion", "")).trim()
                val fullUrl = obj.str("fullApkUrl", obj.str("downloadUrl", "")).trim()
                if (targetCode <= 0 || fullUrl.isEmpty()) return null

                val patchList = obj.objList("patches").mapNotNull { DeltaPatchEntry.fromJsonMap(it) }

                SmartUpdateManifest(
                    updateId = updateId.ifEmpty { "update_v$targetCode" },
                    packageId = obj.str("packageId", EXPECTED_MS_PLAYER_PACKAGE).trim()
                        .ifEmpty { EXPECTED_MS_PLAYER_PACKAGE },
                    targetVersionCode = targetCode,
                    targetVersionName = targetName.ifEmpty { "$targetCode.0" },
                    publishStatus = UpdatePublishStatus.fromWire(obj.str("publishStatus", "published")),
                    releaseNotes = obj.str("releaseNotes", obj.str("message", "")).trim(),
                    publishedAt = obj.str("publishedAt", todayIsoTimestamp()).trim(),
                    fullApkUrl = fullUrl,
                    fullApkSha256 = obj.str("fullApkSha256", "").trim().lowercase(Locale.US),
                    fullApkSizeBytes = obj.longVal("fullApkSizeBytes", 0L).coerceAtLeast(0L),
                    signingCertSha256 = obj.str("signingCertSha256", "").trim().lowercase(Locale.US),
                    targetApkSha256 = obj.str("targetApkSha256", obj.str("fullApkSha256", ""))
                        .trim()
                        .lowercase(Locale.US),
                    patches = patchList
                )
            }.getOrNull()
        }
    }

    fun toJsonMap(): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("updateId", updateId)
        put("packageId", packageId)
        put("targetVersionCode", targetVersionCode)
        put("targetVersionName", targetVersionName)
        put("publishStatus", publishStatus.wireValue)
        put("releaseNotes", releaseNotes)
        put("publishedAt", publishedAt)
        put("fullApkUrl", fullApkUrl)
        if (fullApkSha256.isNotBlank()) put("fullApkSha256", fullApkSha256.lowercase(Locale.US))
        if (fullApkSizeBytes > 0L) put("fullApkSizeBytes", fullApkSizeBytes)
        if (signingCertSha256.isNotBlank()) put("signingCertSha256", signingCertSha256.lowercase(Locale.US))
        if (targetApkSha256.isNotBlank()) put("targetApkSha256", targetApkSha256.lowercase(Locale.US))
        put("patches", patches.map { it.toJsonMap() })
    }

    fun toJsonString(): String = PureJson.encodeObject(toJsonMap(), indentSpaces = 2)
}

data class PatchHistoryRecord(
    val id: String = UUID.randomUUID().toString(),
    val fromVersionCode: Int,
    val fromVersionName: String,
    val toVersionCode: Int,
    val toVersionName: String,
    val patchFileName: String,
    val patchSizeBytes: Long,
    val fullApkSizeBytes: Long,
    val savedBytes: Long,
    val deliveryMethod: UpdateDeliveryMethod,
    val baseApkSha256: String,
    val patchSha256: String,
    val targetApkSha256: String,
    val signingCertSha256: String,
    val verified: Boolean,
    val verificationSummary: String,
    val createdAtIso: String = SmartUpdateManifest.todayIsoTimestamp()
) {
    fun toJsonMap(): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("id", id)
        put("fromVersionCode", fromVersionCode)
        put("fromVersionName", fromVersionName)
        put("toVersionCode", toVersionCode)
        put("toVersionName", toVersionName)
        put("patchFileName", patchFileName)
        put("patchSizeBytes", patchSizeBytes)
        put("fullApkSizeBytes", fullApkSizeBytes)
        put("savedBytes", savedBytes)
        put("deliveryMethod", deliveryMethod.wireValue)
        put("baseApkSha256", baseApkSha256)
        put("patchSha256", patchSha256)
        put("targetApkSha256", targetApkSha256)
        put("signingCertSha256", signingCertSha256)
        put("verified", verified)
        put("verificationSummary", verificationSummary)
        put("createdAtIso", createdAtIso)
    }

    companion object {
        fun fromJsonMap(map: Map<String, Any?>): PatchHistoryRecord? {
            val toCode = map.intVal("toVersionCode", 0)
            if (toCode <= 0) return null
            return PatchHistoryRecord(
                id = map.str("id", UUID.randomUUID().toString()),
                fromVersionCode = map.intVal("fromVersionCode", 0),
                fromVersionName = map.str("fromVersionName", ""),
                toVersionCode = toCode,
                toVersionName = map.str("toVersionName", "$toCode.0"),
                patchFileName = map.str("patchFileName", ""),
                patchSizeBytes = map.longVal("patchSizeBytes", 0L),
                fullApkSizeBytes = map.longVal("fullApkSizeBytes", 0L),
                savedBytes = map.longVal("savedBytes", 0L),
                deliveryMethod = UpdateDeliveryMethod.fromWire(map.str("deliveryMethod")),
                baseApkSha256 = map.str("baseApkSha256", ""),
                patchSha256 = map.str("patchSha256", ""),
                targetApkSha256 = map.str("targetApkSha256", ""),
                signingCertSha256 = map.str("signingCertSha256", ""),
                verified = map.boolVal("verified", false),
                verificationSummary = map.str("verificationSummary", ""),
                createdAtIso = map.str("createdAtIso", "")
            )
        }
    }
}

data class UpdateHistoryRecord(
    val id: String = UUID.randomUUID().toString(),
    val versionCode: Int,
    val versionName: String,
    val publishStatus: UpdatePublishStatus,
    val deliveryMethod: UpdateDeliveryMethod,
    val fromVersionCode: Int? = null,
    val patchSizeBytes: Long? = null,
    val fullApkSizeBytes: Long = 0L,
    val notes: String = "",
    val verified: Boolean = false,
    val timestampIso: String = SmartUpdateManifest.todayIsoTimestamp()
) {
    fun toJsonMap(): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("id", id)
        put("versionCode", versionCode)
        put("versionName", versionName)
        put("publishStatus", publishStatus.wireValue)
        put("deliveryMethod", deliveryMethod.wireValue)
        if (fromVersionCode != null) put("fromVersionCode", fromVersionCode)
        if (patchSizeBytes != null) put("patchSizeBytes", patchSizeBytes)
        put("fullApkSizeBytes", fullApkSizeBytes)
        put("notes", notes)
        put("verified", verified)
        put("timestampIso", timestampIso)
    }

    companion object {
        fun fromJsonMap(map: Map<String, Any?>): UpdateHistoryRecord? {
            val code = map.intVal("versionCode", 0)
            if (code <= 0) return null
            val fromVer = map["fromVersionCode"]?.let {
                (it as? Number)?.toInt() ?: it.toString().toIntOrNull()
            }?.takeIf { it > 0 }
            val patchBytes = map["patchSizeBytes"]?.let {
                (it as? Number)?.toLong() ?: it.toString().toLongOrNull()
            }?.takeIf { it >= 0L }
            return UpdateHistoryRecord(
                id = map.str("id", UUID.randomUUID().toString()),
                versionCode = code,
                versionName = map.str("versionName", "$code.0"),
                publishStatus = UpdatePublishStatus.fromWire(map.str("publishStatus")),
                deliveryMethod = UpdateDeliveryMethod.fromWire(map.str("deliveryMethod")),
                fromVersionCode = fromVer,
                patchSizeBytes = patchBytes,
                fullApkSizeBytes = map.longVal("fullApkSizeBytes", 0L),
                notes = map.str("notes", ""),
                verified = map.boolVal("verified", false),
                timestampIso = map.str("timestampIso", "")
            )
        }
    }
}

data class ArchivedReleaseMetadata(
    val versionCode: Int,
    val versionName: String,
    val packageId: String,
    val apkFileName: String,
    val apkSha256: String,
    val signingCertSha256: String,
    val apkSizeBytes: Long,
    val recordedAtIso: String = SmartUpdateManifest.todayIsoTimestamp()
) {
    fun toJsonMap(): Map<String, Any?> = linkedMapOf<String, Any?>().apply {
        put("versionCode", versionCode)
        put("versionName", versionName)
        put("packageId", packageId)
        put("apkFileName", apkFileName)
        put("apkSha256", apkSha256)
        put("signingCertSha256", signingCertSha256)
        put("apkSizeBytes", apkSizeBytes)
        put("recordedAtIso", recordedAtIso)
    }

    companion object {
        fun fromJsonMap(map: Map<String, Any?>): ArchivedReleaseMetadata? {
            val code = map.intVal("versionCode", 0)
            val fileName = map.str("apkFileName", "").trim()
            if (code <= 0 || fileName.isEmpty()) return null
            return ArchivedReleaseMetadata(
                versionCode = code,
                versionName = map.str("versionName", "$code.0"),
                packageId = map.str("packageId", SmartUpdateManifest.EXPECTED_MS_PLAYER_PACKAGE),
                apkFileName = fileName,
                apkSha256 = map.str("apkSha256", ""),
                signingCertSha256 = map.str("signingCertSha256", ""),
                apkSizeBytes = map.longVal("apkSizeBytes", 0L),
                recordedAtIso = map.str("recordedAtIso", "")
            )
        }
    }
}

data class UpdateSelectionPlan(
    val deliveryMethod: UpdateDeliveryMethod,
    val patchEntry: DeltaPatchEntry? = null,
    val downloadUrl: String,
    val fallbackUrl: String,
    val reason: String
)
