package com.example

import com.example.editor.CropRectNormalized
import com.example.editor.EditorAspectRatio
import com.example.editor.VideoEditSpec
import com.example.editor.VideoEditorValidator
import com.example.music.LrcLyricsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsAndEditorTest {

    // --- 1. Synchronized Lyrics (.LRC) Engine Tests ---

    @Test
    fun lrcParser_handlesMetadataMultiTimestampsActiveLineSyncShiftAndRoundTrip() {
        val rawLrc = """
            [ti:Night Drive]
            [ar:MS Artist]
            [al:Neon Horizon]
            [offset:250]
            [00:05.50]First verse begins softly
            [00:12.00][00:45.25]Repeating chorus line
            [00:20.100]Second verse arrives
        """.trimIndent()

        val parsed = LrcLyricsEngine.parseLrc(rawLrc, sourceLabel = "night_drive.lrc")
        assertEquals("Night Drive", parsed.title)
        assertEquals("MS Artist", parsed.artist)
        assertEquals("Neon Horizon", parsed.album)
        assertEquals(250L, parsed.offsetMs)
        assertEquals(4, parsed.lines.size)

        // Sorted chronologically (multi-timestamp expanded properly)
        assertEquals(5_500L, parsed.lines[0].timestampMs)
        assertEquals("First verse begins softly", parsed.lines[0].text)
        assertEquals(12_000L, parsed.lines[1].timestampMs)
        assertEquals("Repeating chorus line", parsed.lines[1].text)
        assertEquals(20_100L, parsed.lines[2].timestampMs)
        assertEquals(45_250L, parsed.lines[3].timestampMs)
        assertEquals("Repeating chorus line", parsed.lines[3].text)

        // Active line binary search
        assertEquals(-1, LrcLyricsEngine.findActiveLineIndex(parsed.lines, playbackPositionMs = 2_000L))
        assertEquals(0, LrcLyricsEngine.findActiveLineIndex(parsed.lines, playbackPositionMs = 5_500L))
        assertEquals(1, LrcLyricsEngine.findActiveLineIndex(parsed.lines, playbackPositionMs = 18_000L))
        assertEquals(3, LrcLyricsEngine.findActiveLineIndex(parsed.lines, playbackPositionMs = 50_000L))

        // Positive timing offset delays lines (+2000ms -> 5.5s line activates at 7.5s)
        assertEquals(-1, LrcLyricsEngine.findActiveLineIndex(parsed.lines, playbackPositionMs = 6_000L, timingOffsetMs = 2_000L))
        assertEquals(0, LrcLyricsEngine.findActiveLineIndex(parsed.lines, playbackPositionMs = 7_500L, timingOffsetMs = 2_000L))

        // Shift all timestamps forward & backward (clamped >= 0)
        val shiftedBack = LrcLyricsEngine.shiftAllTimestamps(parsed.lines, -10_000L)
        assertEquals(0L, shiftedBack[0].timestampMs)
        assertEquals(2_000L, shiftedBack[1].timestampMs)

        // Serialize -> re-parse round-trip
        val serialized = LrcLyricsEngine.serializeToLrc(
            lines = parsed.lines,
            title = parsed.title,
            artist = parsed.artist,
            album = parsed.album,
            offsetMs = 0L
        )
        assertTrue(serialized.contains("[ti:Night Drive]"))
        assertTrue(serialized.contains("[00:05.50]First verse begins softly"))
        val reparsed = LrcLyricsEngine.parseLrc(serialized)
        assertEquals(4, reparsed.lines.size)
        assertEquals(parsed.lines[0].text, reparsed.lines[0].text)
        assertEquals(parsed.lines[3].timestampMs, reparsed.lines[3].timestampMs)
    }

    // --- 2. Video Editor Validation, Filename Sanitization & Crop NDC Tests ---

    @Test
    fun videoEditorValidator_validatesTrimRotationCropAndSanitizesOutputName() {
        val validSpec = VideoEditSpec(
            sourceUri = "content://media/external/video/media/42",
            sourceTitle = "Holiday Trip.mp4",
            sourceDurationMs = 60_000L,
            sourceSizeBytes = 50L * 1024L * 1024L,
            trimStartMs = 5_000L,
            trimEndMs = 35_000L,
            rotationDegrees = 90,
            aspectRatio = EditorAspectRatio.RATIO_16_9,
            crop = CropRectNormalized(left = 0.1f, right = 0.9f, top = 0.1f, bottom = 0.9f),
            brightness = 0.15f,
            contrast = 0.1f,
            muteAudio = false,
            outputFileName = "Holiday_Highlight"
        )
        assertNull(VideoEditorValidator.validateSpec(validSpec))

        // Trim too short (< 0.5s) rejected
        assertNotNull(VideoEditorValidator.validateSpec(validSpec.copy(trimStartMs = 10_000L, trimEndMs = 10_200L)))
        // Invalid rotation rejected
        assertNotNull(VideoEditorValidator.validateSpec(validSpec.copy(rotationDegrees = 45)))
        // Blank URI rejected
        assertNotNull(VideoEditorValidator.validateSpec(validSpec.copy(sourceUri = "")))

        // Output filename sanitization never allows path traversal and always ends with .mp4
        val sanitized = VideoEditorValidator.sanitizeOutputFileName("../../evil/my*clip", "fallback.mkv")
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains("*"))
        assertTrue(sanitized.endsWith(".mp4"))

        val fallbackName = VideoEditorValidator.sanitizeOutputFileName("   ", "Concert 4K.mkv")
        assertEquals("Concert 4K_edited.mp4", fallbackName)

        // Storage estimate scales proportionally with trimmed duration + 32 MB safety margin
        val fullEstimate = VideoEditorValidator.estimateRequiredBytes(validSpec.copy(trimStartMs = 0L, trimEndMs = 60_000L))
        val halfEstimate = VideoEditorValidator.estimateRequiredBytes(validSpec.copy(trimStartMs = 0L, trimEndMs = 30_000L))
        assertTrue(halfEstimate < fullEstimate)
        assertTrue(halfEstimate > VideoEditorValidator.STORAGE_SAFETY_MARGIN_BYTES)
    }

    @Test
    fun cropRectNormalized_convertsAccuratelyToMedia3NdcCoordinates() {
        val full = CropRectNormalized(0f, 1f, 0f, 1f)
        assertFalse(full.isCropped)
        val fullNdc = full.toMedia3Ndc()
        assertEquals(-1f, fullNdc[0], 0.001f) // left
        assertEquals(1f, fullNdc[1], 0.001f)  // right
        assertEquals(-1f, fullNdc[2], 0.001f) // bottom
        assertEquals(1f, fullNdc[3], 0.001f)  // top

        val centeredHalf = CropRectNormalized(left = 0.25f, right = 0.75f, top = 0.25f, bottom = 0.75f)
        assertTrue(centeredHalf.isCropped)
        val halfNdc = centeredHalf.toMedia3Ndc()
        assertEquals(-0.5f, halfNdc[0], 0.001f)
        assertEquals(0.5f, halfNdc[1], 0.001f)
        assertEquals(-0.5f, halfNdc[2], 0.001f)
        assertEquals(0.5f, halfNdc[3], 0.001f)
    }
}
