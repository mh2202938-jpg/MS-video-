package com.example.data

import android.app.Activity
import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.vault.VaultItem
import java.io.File
import java.util.UUID

/**
 * Outcome of attempting to permanently delete an actual media file from Android storage.
 * Never claims success unless the underlying storage file is verified deleted!
 */
sealed class StorageDeleteOutcome {
    data class Deleted(val uris: List<String>) : StorageDeleteOutcome() {
        val uri: String get() = uris.firstOrNull().orEmpty()
    }
    data class NeedsSystemConfirmation(
        val uri: String,
        val originalRecordUri: String,
        val title: String,
        val intentSender: IntentSender,
        val requestId: String = UUID.randomUUID().toString(),
        val pendingIntent: PendingIntent? = null,
        val batchUris: List<String> = listOf(uri),
        val batchOriginalRecordUris: List<String> = listOf(originalRecordUri),
        val alreadyDeletedUris: List<String> = emptyList()
    ) : StorageDeleteOutcome()
    data class Failed(val reason: String) : StorageDeleteOutcome()
}

/**
 * Production Android storage file deletion engine (API 24 through API 36+):
 * - Protects Private Lock Folder (msvault://) files from accidental normal deletion.
 * - Uses volume-accurate MediaStore URIs and MediaStore.createDeleteRequest on Android 11+ (API 30+).
 * - Uses RecoverableSecurityException IntentSender on Android 10 (API 29).
 * - Uses DocumentsContract / DocumentFile for SAF URIs and direct ContentResolver / File.delete on API 24-28.
 * - Verifies that the original file no longer exists before reporting Deleted.
 */
object StorageFileDeleter {

    fun deleteOriginalStorageFile(
        context: Context,
        uriString: String,
        title: String
    ): StorageDeleteOutcome {
        if (VaultItem.isVaultUri(uriString)) {
            return StorageDeleteOutcome.Failed("Private Lock Folder videos are protected and cannot be deleted from the normal library.")
        }

        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return StorageDeleteOutcome.Failed("Invalid file location.")

        // Online URLs are only stream bookmarks, not local device files
        if (uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true)) {
            return StorageDeleteOutcome.Deleted(listOf(uriString))
        }

        // Direct file:// URI (e.g., app-managed legacy folder on API 24-28)
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path ?: return StorageDeleteOutcome.Failed("File path is missing.")
            val file = File(path)
            if (!file.exists()) return StorageDeleteOutcome.Deleted(listOf(uriString))
            return if (file.delete() && !file.exists()) {
                StorageDeleteOutcome.Deleted(listOf(uriString))
            } else {
                StorageDeleteOutcome.Failed("Could not delete file from device storage. Check storage permission.")
            }
        }

        val resolver = context.contentResolver

        // Storage Access Framework (SAF) document URIs
        if (DocumentsContract.isDocumentUri(context, uri)) {
            val deleted = runCatching {
                DocumentsContract.deleteDocument(resolver, uri)
            }.getOrDefault(false) || runCatching {
                DocumentFile.fromSingleUri(context, uri)?.delete() == true
            }.getOrDefault(false)

            return if (deleted && !doesContentUriExist(context, uri)) {
                StorageDeleteOutcome.Deleted(listOf(uriString))
            } else {
                StorageDeleteOutcome.Failed("Could not delete this folder file. Write permission was not granted.")
            }
        }

        // MediaStore content:// URIs (volume-aware across Internal Storage & SD Cards)
        val canonicalMediaUri = resolveCanonicalMediaStoreUri(context, uri, title)
        val targetMediaUri = canonicalMediaUri ?: uri
        val allRelatedUris = (
            listOf(uriString, targetMediaUri.toString()) +
                LocalVideoScanner.buildRelatedMediaStoreUris(uri) +
                LocalVideoScanner.buildRelatedMediaStoreUris(targetMediaUri)
            ).distinct()

        if (targetMediaUri.scheme.equals("content", ignoreCase = true) && targetMediaUri.authority == MediaStore.AUTHORITY) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // Path A: Only attempt direct delete if our app owns this MediaStore entry (Downloads / Edited / Received)
                if (LocalVideoScanner.isMediaStoreItemOwnedByApp(context, targetMediaUri)) {
                    val directDeleted = runCatching { resolver.delete(targetMediaUri, null, null) > 0 }.getOrDefault(false)
                    if (directDeleted && !doesContentUriExist(context, targetMediaUri)) {
                        return StorageDeleteOutcome.Deleted(allRelatedUris)
                    }
                }

                // Path B: Official Google Play-compliant Android 11+ MediaStore system delete dialog
                var finalTargetUri = targetMediaUri
                return try {
                    val pendingIntent = try {
                        MediaStore.createDeleteRequest(resolver, listOf(finalTargetUri))
                    } catch (primaryEx: IllegalArgumentException) {
                        val fb = LocalVideoScanner.toPrimaryLegacyFallbackUri(finalTargetUri)
                        if (fb != null && fb != finalTargetUri) {
                            finalTargetUri = fb
                            MediaStore.createDeleteRequest(resolver, listOf(fb))
                        } else {
                            throw primaryEx
                        }
                    }
                    StorageDeleteOutcome.NeedsSystemConfirmation(
                        uri = finalTargetUri.toString(),
                        originalRecordUri = uriString,
                        title = title,
                        intentSender = pendingIntent.intentSender,
                        pendingIntent = pendingIntent
                    )
                } catch (e: Exception) {
                    StorageDeleteOutcome.Failed(
                        "Android could not open the delete confirmation for \"$title\": ${e.localizedMessage ?: "Unsupported file URI"}."
                    )
                }
            }

            // Android 10 (API 29) — try direct delete and handle RecoverableSecurityException
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                return try {
                    val rows = resolver.delete(targetMediaUri, null, null)
                    if (rows > 0 && !doesContentUriExist(context, targetMediaUri)) {
                        StorageDeleteOutcome.Deleted(allRelatedUris)
                    } else {
                        StorageDeleteOutcome.Failed("Could not remove the file from device storage.")
                    }
                } catch (sec: SecurityException) {
                    val recoverable = sec as? RecoverableSecurityException
                    if (recoverable != null) {
                        StorageDeleteOutcome.NeedsSystemConfirmation(
                            uri = targetMediaUri.toString(),
                            originalRecordUri = uriString,
                            title = title,
                            intentSender = recoverable.userAction.actionIntent.intentSender
                        )
                    } else {
                        StorageDeleteOutcome.Failed("Storage permission required to delete this file.")
                    }
                }
            }

            // Android 7-9 (API 24-28)
            val realPath = LocalVideoScanner.resolveRealFilePath(context, targetMediaUri)
            val rows = runCatching { resolver.delete(targetMediaUri, null, null) }.getOrDefault(0)
            val physGone = realPath == null || runCatching {
                val f = File(realPath)
                !f.exists() || f.delete()
            }.getOrDefault(false)
            return if ((rows > 0 || physGone) && !doesContentUriExist(context, targetMediaUri)) {
                StorageDeleteOutcome.Deleted(allRelatedUris)
            } else {
                StorageDeleteOutcome.Failed("Could not delete file. Grant storage write permission and retry.")
            }
        }

        // Fallback generic content:// URI
        val rows = runCatching { resolver.delete(uri, null, null) }.getOrDefault(0)
        return if (rows > 0 && !doesContentUriExist(context, uri)) {
            StorageDeleteOutcome.Deleted(listOf(uriString))
        } else {
            StorageDeleteOutcome.Failed("Unable to delete the original storage file for this item.")
        }
    }

    /**
     * Called after Android's system delete confirmation dialog returns.
     * Verifies RESULT_OK and confirms the underlying storage file is actually deleted before reporting Deleted.
     */
    fun finalizeAfterSystemConfirmation(
        context: Context,
        uriString: String,
        originalRecordUri: String,
        resultCode: Int
    ): StorageDeleteOutcome {
        if (resultCode == Activity.RESULT_CANCELED) {
            return StorageDeleteOutcome.Failed("Delete cancelled. Original file kept untouched.")
        }
        if (resultCode != Activity.RESULT_OK) {
            return StorageDeleteOutcome.Failed("Delete confirmation did not succeed (status $resultCode). Original file kept untouched.")
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return StorageDeleteOutcome.Failed("Invalid file location.")

        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.delete(uri, null, null) }
        }

        val allUris = (
            listOf(originalRecordUri, uriString) +
                LocalVideoScanner.buildRelatedMediaStoreUris(uri) +
                runCatching { Uri.parse(originalRecordUri) }.getOrNull()?.let {
                    LocalVideoScanner.buildRelatedMediaStoreUris(it)
                }.orEmpty()
            ).distinct()

        // Allow brief FUSE/MediaStore unlink propagation before checking existence
        repeat(8) { attempt ->
            if (!doesContentUriExist(context, uri)) {
                return StorageDeleteOutcome.Deleted(allUris)
            }
            if (attempt < 7) {
                runCatching { Thread.sleep(150L) }
            }
        }

        return StorageDeleteOutcome.Failed("Original file still exists in device storage; deletion did not complete.")
    }

    /**
     * Batch permanently deletes multiple videos at once.
     * On Android 11+ (API 30+), groups all non-owned MediaStore videos into a single system
     * `MediaStore.createDeleteRequest(resolver, uris)` dialog so the user approves once!
     */
    fun deleteMultipleOriginalStorageFiles(
        context: Context,
        items: List<Pair<String, String>> // (uriString, title)
    ): StorageDeleteOutcome {
        if (items.isEmpty()) return StorageDeleteOutcome.Failed("No videos selected.")
        if (items.size == 1) {
            return deleteOriginalStorageFile(context, items[0].first, items[0].second)
        }

        val resolver = context.contentResolver
        val deletedUris = mutableListOf<String>()
        val pendingMediaUris = mutableListOf<Uri>()
        val pendingOriginalUris = mutableListOf<String>()
        val failedReasons = mutableListOf<String>()

        for ((uriString, title) in items) {
            if (VaultItem.isVaultUri(uriString)) {
                failedReasons.add("$title (protected in Vault)")
                continue
            }
            val parsed = runCatching { Uri.parse(uriString) }.getOrNull()
            if (parsed == null) {
                failedReasons.add(title)
                continue
            }
            if (parsed.scheme.equals("http", true) || parsed.scheme.equals("https", true)) {
                deletedUris.add(uriString)
                continue
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                parsed.scheme.equals("content", true) &&
                parsed.authority == MediaStore.AUTHORITY
            ) {
                val canonical = resolveCanonicalMediaStoreUri(context, parsed, title) ?: parsed
                if (LocalVideoScanner.isMediaStoreItemOwnedByApp(context, canonical)) {
                    val ok = runCatching { resolver.delete(canonical, null, null) > 0 }.getOrDefault(false)
                    if (ok && !doesContentUriExist(context, canonical)) {
                        deletedUris.add(uriString)
                        deletedUris.add(canonical.toString())
                        deletedUris.addAll(LocalVideoScanner.buildRelatedMediaStoreUris(canonical))
                        continue
                    }
                }
                pendingMediaUris.add(canonical)
                pendingOriginalUris.add(uriString)
            } else {
                when (val single = deleteOriginalStorageFile(context, uriString, title)) {
                    is StorageDeleteOutcome.Deleted -> deletedUris.addAll(single.uris)
                    is StorageDeleteOutcome.NeedsSystemConfirmation -> return single.copy(
                        alreadyDeletedUris = deletedUris.distinct()
                    )
                    is StorageDeleteOutcome.Failed -> failedReasons.add(title)
                }
            }
        }

        if (pendingMediaUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return try {
                val pendingIntent = MediaStore.createDeleteRequest(resolver, pendingMediaUris)
                StorageDeleteOutcome.NeedsSystemConfirmation(
                    uri = pendingMediaUris.first().toString(),
                    originalRecordUri = pendingOriginalUris.first(),
                    title = "${pendingMediaUris.size} videos",
                    intentSender = pendingIntent.intentSender,
                    pendingIntent = pendingIntent,
                    batchUris = pendingMediaUris.map { it.toString() },
                    batchOriginalRecordUris = pendingOriginalUris,
                    alreadyDeletedUris = deletedUris.distinct()
                )
            } catch (e: Exception) {
                StorageDeleteOutcome.Failed(
                    "Could not open batch delete confirmation: ${e.localizedMessage ?: "Unsupported URIs"}"
                )
            }
        }

        return if (deletedUris.isNotEmpty()) {
            StorageDeleteOutcome.Deleted(deletedUris.distinct())
        } else {
            StorageDeleteOutcome.Failed(
                "Could not delete selected videos${if (failedReasons.isNotEmpty()) ": ${failedReasons.take(2).joinToString()}" else "."}"
            )
        }
    }

    fun finalizeBatchAfterSystemConfirmation(
        context: Context,
        batchUris: List<String>,
        batchOriginalRecordUris: List<String>,
        alreadyDeletedUris: List<String>,
        resultCode: Int
    ): StorageDeleteOutcome {
        if (resultCode == Activity.RESULT_CANCELED) {
            return if (alreadyDeletedUris.isNotEmpty()) {
                StorageDeleteOutcome.Deleted(alreadyDeletedUris)
            } else {
                StorageDeleteOutcome.Failed("Delete cancelled. Selected videos kept untouched.")
            }
        }
        if (resultCode != Activity.RESULT_OK) {
            return StorageDeleteOutcome.Failed("Batch delete confirmation did not succeed (status $resultCode).")
        }

        val confirmedDeleted = mutableSetOf<String>()
        confirmedDeleted.addAll(alreadyDeletedUris)

        batchUris.forEachIndexed { idx, uriStr ->
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return@forEachIndexed
            val origStr = batchOriginalRecordUris.getOrNull(idx) ?: uriStr
            var gone = false
            repeat(6) { attempt ->
                if (!doesContentUriExist(context, uri)) {
                    gone = true
                    return@repeat
                }
                if (attempt < 5) runCatching { Thread.sleep(100L) }
            }
            if (gone) {
                confirmedDeleted.add(uriStr)
                confirmedDeleted.add(origStr)
                confirmedDeleted.addAll(LocalVideoScanner.buildRelatedMediaStoreUris(uri))
                runCatching { Uri.parse(origStr) }.getOrNull()?.let {
                    confirmedDeleted.addAll(LocalVideoScanner.buildRelatedMediaStoreUris(it))
                }
            }
        }

        return if (confirmedDeleted.isNotEmpty()) {
            StorageDeleteOutcome.Deleted(confirmedDeleted.toList())
        } else {
            StorageDeleteOutcome.Failed("Selected files still exist in device storage.")
        }
    }

    fun doesContentUriExist(context: Context, uri: Uri): Boolean {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val f = uri.path?.let { File(it) } ?: return false
            return f.exists()
        }
        val cols = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED)
        } else {
            arrayOf(MediaStore.MediaColumns._ID)
        }
        val existsInStore = runCatching {
            context.contentResolver.query(uri, cols, null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val trashIdx = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                        if (trashIdx >= 0 && !cursor.isNull(trashIdx) && cursor.getInt(trashIdx) == 1) {
                            return@use false
                        }
                    }
                    true
                }
                ?: false
        }.getOrDefault(false)
        if (!existsInStore) return false

        // Verify whether the underlying file descriptor is still readable
        val readable = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length != 0L
            } ?: false
        }.getOrDefault(false)
        return readable
    }

    private fun resolveCanonicalMediaStoreUri(context: Context, uri: Uri, title: String): Uri? {
        val str = uri.toString()
        if (uri.authority == MediaStore.AUTHORITY && !str.contains("/picker/")) {
            if (str.contains("/video/media/")) {
                return LocalVideoScanner.resolveCanonicalVolumeVideoUri(context, uri, displayNameHint = title) ?: uri
            }
            if (str.contains("/audio/media/")) {
                val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
                if (id != null && id > 0L && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val vol = runCatching {
                        context.contentResolver.query(
                            uri,
                            arrayOf(MediaStore.Audio.Media.VOLUME_NAME),
                            null,
                            null,
                            null
                        )?.use { c ->
                            if (c.moveToFirst() && !c.isNull(0)) c.getString(0)?.takeIf { it.isNotBlank() } else null
                        }
                    }.getOrNull()
                    if (vol != null) {
                        return ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(vol), id)
                    }
                }
                return uri
            }
        }
        // Try resolving video across all external volumes first, then audio
        LocalVideoScanner.resolveCanonicalVolumeVideoUri(context, uri, displayNameHint = title)?.let { return it }
        if (title.isBlank()) return null

        val audioCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val audioProj = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.VOLUME_NAME)
        } else {
            arrayOf(MediaStore.Audio.Media._ID)
        }
        return runCatching {
            context.contentResolver.query(
                audioCollection,
                audioProj,
                "${MediaStore.Audio.Media.DISPLAY_NAME} = ?",
                arrayOf(title),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    val vol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cursor.columnCount > 1 && !cursor.isNull(1)) {
                        cursor.getString(1)?.takeIf { it.isNotBlank() }
                    } else null
                    val targetCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && vol != null) {
                        MediaStore.Audio.Media.getContentUri(vol)
                    } else {
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    }
                    ContentUris.withAppendedId(targetCol, id)
                } else null
            }
        }.getOrNull()
    }
}
