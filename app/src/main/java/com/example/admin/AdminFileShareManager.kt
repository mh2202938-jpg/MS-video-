package com.example.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AdminFileCategory(val label: String) {
    NOTICE_JSON("Notice JSON"),
    APK_UPDATE("APK Update"),
    GENERAL_FILE("General File");

    companion object {
        fun fromName(raw: String?): AdminFileCategory {
            return entries.firstOrNull { it.name == raw } ?: GENERAL_FILE
        }
    }
}

data class AdminSharedFileItem(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val category: AdminFileCategory,
    val shareLink: String,
    val localUri: String? = null,
    val notes: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Local owner-controlled store for Admin-File Share entries (Notice JSON, APK Update, General File).
 * Completely separate from normal user File Share / File Transfer features.
 */
class AdminFileShareManager(context: Context) {

    companion object {
        private const val PREFS_NAME = "ms_player_admin_file_share_prefs"
        private const val KEY_ITEMS_JSON = "shared_file_items_json"

        fun validateShareUrl(rawUrl: String): String? {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return null // optional when only local file selected
            if (!trimmed.startsWith("https://", ignoreCase = true) &&
                !trimmed.startsWith("http://", ignoreCase = true)
            ) {
                return "Share link must start with https:// or http://"
            }
            if (trimmed.contains(" ")) {
                return "Share link cannot contain spaces."
            }
            return null
        }
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _items = MutableStateFlow(loadItems())
    val items: StateFlow<List<AdminSharedFileItem>> = _items.asStateFlow()

    fun saveItem(item: AdminSharedFileItem): Result<AdminSharedFileItem> {
        val cleanName = item.fileName.trim()
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("File name is required."))
        }
        val cleanLink = item.shareLink.trim()
        val urlErr = validateShareUrl(cleanLink)
        if (urlErr != null) {
            return Result.failure(IllegalArgumentException(urlErr))
        }
        val normalized = item.copy(
            fileName = cleanName,
            shareLink = cleanLink,
            notes = item.notes.trim(),
            updatedAtMs = System.currentTimeMillis()
        )
        val current = _items.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == normalized.id }
        if (existingIdx >= 0) {
            current[existingIdx] = normalized
        } else {
            current.add(0, normalized)
        }
        persist(current)
        _items.value = current
        return Result.success(normalized)
    }

    fun deleteItem(id: String) {
        val updated = _items.value.filterNot { it.id == id }
        persist(updated)
        _items.value = updated
    }

    fun resolveDisplayName(uri: Uri): String {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
            ?: "admin_file"
    }

    fun copyShareLink(item: AdminSharedFileItem): Boolean {
        val target = item.shareLink.trim()
        if (target.isEmpty()) return false
        return runCatching {
            val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(item.fileName, target))
            true
        }.getOrDefault(false)
    }

    fun shareItem(item: AdminSharedFileItem): Boolean {
        val shareText = buildString {
            append(item.fileName)
            append(" [").append(item.category.label).append("]")
            if (item.shareLink.isNotBlank()) {
                append("\n").append(item.shareLink)
            }
            if (item.notes.isNotBlank()) {
                append("\n").append(item.notes)
            }
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, item.fileName)
                putExtra(Intent.EXTRA_TEXT, shareText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(
                Intent.createChooser(intent, "Share ${item.fileName}").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false)
    }

    private fun persist(list: List<AdminSharedFileItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("fileName", item.fileName)
                    put("category", item.category.name)
                    put("shareLink", item.shareLink)
                    put("localUri", item.localUri ?: "")
                    put("notes", item.notes)
                    put("updatedAtMs", item.updatedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS_JSON, arr.toString()).apply()
    }

    private fun loadItems(): List<AdminSharedFileItem> {
        val raw = prefs.getString(KEY_ITEMS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val name = obj.optString("fileName").trim()
                    if (name.isEmpty()) continue
                    add(
                        AdminSharedFileItem(
                            id = id,
                            fileName = name,
                            category = AdminFileCategory.fromName(obj.optString("category")),
                            shareLink = obj.optString("shareLink", ""),
                            localUri = obj.optString("localUri", "").takeIf { it.isNotBlank() },
                            notes = obj.optString("notes", ""),
                            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
