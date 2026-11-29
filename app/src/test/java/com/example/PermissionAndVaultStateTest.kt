package com.example

import com.example.data.MediaPermissionSnapshot
import com.example.data.StorageDeleteOutcome
import com.example.data.UserPreferences
import com.example.data.VideoPermissionAccess
import com.example.vault.VaultItem
import com.example.vault.VaultMoveStageItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAndVaultStateTest {

    @Test
    fun mediaPermissionSnapshot_fullVideoAndAudio_reportsFullAccess() {
        val snap = MediaPermissionSnapshot(
            videoAccess = VideoPermissionAccess.FULL,
            audioGranted = true
        )
        assertTrue(snap.hasAnyVideoAccess)
        assertFalse(snap.isPartialVideoAccess)
        assertTrue(snap.hasFullMediaAccess)
    }

    @Test
    fun mediaPermissionSnapshot_android14SelectedMedia_reportsPartialAccess() {
        val snap = MediaPermissionSnapshot(
            videoAccess = VideoPermissionAccess.PARTIAL_SELECTED,
            audioGranted = false
        )
        assertTrue(snap.hasAnyVideoAccess)
        assertTrue(snap.isPartialVideoAccess)
        assertFalse(snap.hasFullMediaAccess)
    }

    @Test
    fun mediaPermissionSnapshot_denied_reportsNoVideoAccess() {
        val snap = MediaPermissionSnapshot(
            videoAccess = VideoPermissionAccess.DENIED,
            audioGranted = false
        )
        assertFalse(snap.hasAnyVideoAccess)
        assertFalse(snap.isPartialVideoAccess)
        assertFalse(snap.hasFullMediaAccess)
    }

    @Test
    fun userPreferences_firstLaunchDefaults_showPermissionIntro() {
        val prefs = UserPreferences()
        assertFalse(prefs.hasCompletedPermissionIntro)
        assertFalse(prefs.hasRequestedMediaPermissions)
        assertEquals(0, prefs.mediaPermissionDenialCount)
    }

    @Test
    fun permanentDenialCheck_withNullActivity_returnsFalseSafely() {
        assertFalse(
            com.example.data.LocalVideoScanner.isVideoPermissionPermanentlyDenied(
                activity = null,
                denialCount = 0,
                runtimePermanentlyDenied = false
            )
        )
        assertFalse(
            com.example.data.LocalVideoScanner.isVideoPermissionPermanentlyDenied(
                activity = null,
                denialCount = 3,
                runtimePermanentlyDenied = true
            )
        )
    }

    @Test
    fun vaultMoveStageItem_tracksBothOriginalAndVolumeResolvedDeleteUri() {
        val item = VaultItem(
            id = "v1",
            title = "vacation.mp4",
            originalRelativeFolder = "DCIM",
            mimeType = "video/mp4",
            sizeBytes = 1024L,
            durationMs = 5000L,
            originalSha256Hex = "abc",
            addedAtEpochMs = 1L
        )
        val defaultStage = VaultMoveStageItem(
            vaultItem = item,
            sourceUri = "content://media/external/video/media/42",
            stagedMediaPath = "/tmp/v1.msv.tmp",
            stagedThumbPath = null
        )
        assertEquals(defaultStage.sourceUri, defaultStage.deleteTargetUri)

        val sdCardStage = defaultStage.copy(
            deleteTargetUri = "content://media/1234-5678/video/media/42"
        )
        val distinctUris = listOf(sdCardStage.sourceUri, sdCardStage.deleteTargetUri).distinct()
        assertEquals(2, distinctUris.size)
        assertTrue(distinctUris.contains("content://media/external/video/media/42"))
        assertTrue(distinctUris.contains("content://media/1234-5678/video/media/42"))
    }

    @Test
    fun storageDeleteOutcome_deletedTracksCanonicalAndOriginalUris() {
        val outcome = StorageDeleteOutcome.Deleted(
            uris = listOf(
                "content://media/1234-5678/video/media/99",
                "content://media/external/video/media/99"
            )
        )
        assertEquals("content://media/1234-5678/video/media/99", outcome.uri)
        assertEquals(2, outcome.uris.size)
    }

    @Test
    fun fragmentActivity_supports32BitActivityResultRequestCodes() {
        // Guard against the androidx.fragment:1.2.5 vs androidx.activity:1.10.1 mismatch where
        // FragmentActivity.checkForValidRequestCode threw IllegalArgumentException("Can only use
        // lower 16 bits for requestCode") on every ActivityResultLauncher.launch() call.
        val methods = androidx.fragment.app.FragmentActivity::class.java.declaredMethods
        val hasLegacy16BitValidator = methods.any { it.name == "checkForValidRequestCode" }
        assertFalse(
            "FragmentActivity must be androidx.fragment 1.3.0+ without legacy 16-bit requestCode limit",
            hasLegacy16BitValidator
        )
    }
}
