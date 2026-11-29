package com.example

import com.example.data.VideoUrlNormalizer
import com.example.subtitle.SubtitleCalibrationSession
import com.example.subtitle.SubtitleCue
import com.example.subtitle.SubtitleExporter
import com.example.subtitle.SubtitleFormat
import com.example.subtitle.SubtitleSyncEngine
import com.example.subtitle.UniversalSubtitleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleEngineTest {

    @Test
    fun universalTapToSyncWorksForEarlyAndDelayedSubtitlesInAnyLanguage() {
        val srt = """
            1
            00:00:10,000 --> 00:00:14,000
            আজকের যাত্রা এখান থেকেই শুরু হচ্ছে।

            2
            00:00:15,500 --> 00:00:18,500
            <i>Welcome to the documentary film.</i>

            3
            00:00:20,000 --> 00:00:24,000
            これはテスト用の字幕メッセージです。
        """.trimIndent()

        val track = UniversalSubtitleParser.parse(srt, "universal.srt")
        assertEquals(SubtitleFormat.SRT, track.format)
        assertEquals(3, track.cues.size)

        // Scenario A: Subtitle appeared too EARLY (original 10.0s, spoken at 12.8s -> +2800ms delay needed)
        val delayedOffset = SubtitleSyncEngine.calculateTapSyncOffset(
            currentPlaybackMs = 12_800L,
            targetOriginalMs = track.cues[0].startMs
        )
        assertEquals(2_800L, delayedOffset)
        val activeAfterDelay = SubtitleSyncEngine.findActiveCues(track.cues, playbackPositionMs = 13_000L, offsetMs = delayedOffset)
        assertEquals(1, activeAfterDelay.size)
        assertEquals(0, activeAfterDelay.first().index)

        // Scenario B: Subtitle appeared too LATE (original 15.5s, spoken at 13.0s -> -2500ms advance needed)
        val earlyOffset = SubtitleSyncEngine.calculateTapSyncOffset(
            currentPlaybackMs = 13_000L,
            targetOriginalMs = track.cues[1].startMs
        )
        assertEquals(-2_500L, earlyOffset)
        val activeAfterAdvance = SubtitleSyncEngine.findActiveCues(track.cues, playbackPositionMs = 14_000L, offsetMs = earlyOffset)
        assertEquals(1, activeAfterAdvance.size)
        assertEquals(1, activeAfterAdvance.first().index)

        // Scenario C: Word-level tap sync on Bengali cue & CJK cue
        assertTrue(track.cues[0].words.size >= 5)
        assertTrue(track.cues[2].words.size >= 2)
        val tappedWord = track.cues[0].words[2]
        val wordOffset = SubtitleSyncEngine.calculateTapSyncOffset(
            currentPlaybackMs = 20_000L,
            targetOriginalMs = tappedWord.estimatedTimeMs
        )
        assertEquals(20_000L - tappedWord.estimatedTimeMs, wordOffset)
    }

    @Test
    fun multiTapCalibrationRefinesConsistentTapsAndResetsOnLargeJump() {
        val session = SubtitleCalibrationSession(consistencyWindowMs = 1_500L)

        // Tap 1: raw offset = -2000ms (subtitle 2s late)
        val first = session.recordTap(currentPlaybackMs = 10_000L, targetOriginalMs = 12_000L, label = "line1")
        assertEquals(-2_000L, first.appliedOffsetMs)
        assertEquals(1, first.sampleCount)
        assertFalse(first.refinedFromHistory)

        // Tap 2: consistent raw offset = -2200ms -> weighted 0.4*(-2000) + 0.6*(-2200) = -2120ms
        val second = session.recordTap(currentPlaybackMs = 20_000L, targetOriginalMs = 22_200L, label = "line2")
        assertEquals(-2_120L, second.appliedOffsetMs)
        assertEquals(2, second.sampleCount)
        assertTrue(second.refinedFromHistory)

        // Tap 3: consistent raw offset = -2100ms -> sorted [-2200, -2100, -2000], trimmed core = -2100 -> -2100ms
        val third = session.recordTap(currentPlaybackMs = 30_000L, targetOriginalMs = 32_100L, label = "line3")
        assertEquals(-2_100L, third.appliedOffsetMs)
        assertEquals(3, third.sampleCount)
        assertTrue(third.refinedFromHistory)

        // Tap 4: huge jump (+4500ms) -> starts clean new cluster immediately
        val jumped = session.recordTap(currentPlaybackMs = 44_500L, targetOriginalMs = 40_000L, label = "line4")
        assertEquals(4_500L, jumped.appliedOffsetMs)
        assertEquals(1, jumped.sampleCount)
        assertFalse(jumped.refinedFromHistory)

        session.clear()
        assertEquals(0, session.sampleCount())
    }

    @Test
    fun realMultilingualAudioMatchingAlignsOffsetAndNeverFakesUnmatchedSpeech() {
        val srt = """
            1
            00:00:10,000 --> 00:00:14,000
            আজকের আবহাওয়া অনেক সুন্দর এবং শান্ত।

            2
            00:00:25,000 --> 00:00:29,000
            The expedition reaches the northern valley at sunrise.

            3
            00:00:40,000 --> 00:00:44,000
            新しい季節がまもなく始まります。
        """.trimIndent()
        val track = UniversalSubtitleParser.parse(srt, "multi.srt")

        // Bengali match when video is at 12.4s while original cue starts at 10.0s
        val bnMatch = SubtitleSyncEngine.matchSpokenTextToSubtitle(
            recognizedCandidates = listOf("আবহাওয়া অনেক সুন্দর"),
            cues = track.cues,
            speechTimestampMs = 12_400L,
            currentOffsetMs = 0L
        )
        assertNotNull(bnMatch)
        assertEquals(0, bnMatch!!.matchedCue.index)
        assertTrue(bnMatch.confidence >= 0.36f)
        assertEquals(12_400L - bnMatch.targetOriginalMs, bnMatch.calculatedOffsetMs)

        // English match when subtitle is 2 seconds late (spoken at 23s, cue at 25s)
        val enMatch = SubtitleSyncEngine.matchSpokenTextToSubtitle(
            recognizedCandidates = listOf("reaches the northern valley"),
            cues = track.cues,
            speechTimestampMs = 23_000L,
            currentOffsetMs = 0L
        )
        assertNotNull(enMatch)
        assertEquals(1, enMatch!!.matchedCue.index)
        assertTrue(enMatch.calculatedOffsetMs < 0L)

        // Japanese match
        val jaMatch = SubtitleSyncEngine.matchSpokenTextToSubtitle(
            recognizedCandidates = listOf("新しい季節がまもなく始まります"),
            cues = track.cues,
            speechTimestampMs = 42_000L,
            currentOffsetMs = 0L
        )
        assertNotNull(jaMatch)
        assertEquals(2, jaMatch!!.matchedCue.index)
        assertEquals(2_000L, jaMatch.calculatedOffsetMs)

        // Unrelated speech MUST return null (never fake AI sync result)
        val noMatch = SubtitleSyncEngine.matchSpokenTextToSubtitle(
            recognizedCandidates = listOf("quantum mechanics telescope calibration"),
            cues = track.cues,
            speechTimestampMs = 15_000L,
            currentOffsetMs = 0L
        )
        assertNull(noMatch)
    }

    @Test
    fun exporterWritesShiftedSrtWithoutMutatingOriginalCues() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            Opening subtitle line

            2
            00:00:10,000 --> 00:00:13,500
            Second subtitle line
        """.trimIndent()
        val track = UniversalSubtitleParser.parse(srt, "orig.srt")

        // Export shifted by -2000ms (first cue clamps cleanly to 00:00:00,000)
        val exported = SubtitleExporter.exportToSrtString(track.cues, offsetMs = -2_000L)
        assertTrue(exported.contains("00:00:00,000 --> 00:00:02,000"))
        assertTrue(exported.contains("00:00:08,000 --> 00:00:11,500"))

        // Original in-memory cues remain completely untouched
        assertEquals(1_500L, track.cues[0].startMs)
        assertEquals(10_000L, track.cues[1].startMs)
    }

    @Test
    fun parseAssAndVttAndNearestCueLookupScalesTo5000Cues() {
        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:01:02.50,0:01:05.00,Default,,0,0,0,,{\i1}Hello{\i0}\NWorld
        """.trimIndent()
        val assTrack = UniversalSubtitleParser.parse(ass, "film.ass")
        assertEquals(SubtitleFormat.ASS, assTrack.format)
        assertEquals(62_500L, assTrack.cues[0].startMs)
        assertEquals("Hello\nWorld", assTrack.cues[0].cleanText)

        val vtt = """
            WEBVTT

            00:05.000 --> 00:09.000
            Clean WebVTT Subtitle Line
        """.trimIndent()
        val vttTrack = UniversalSubtitleParser.parse(vtt, "clip.vtt")
        assertEquals(SubtitleFormat.VTT, vttTrack.format)
        assertEquals(5_000L, vttTrack.cues[0].startMs)

        // Stress test 5,000 cues binary search
        val largeCues = List(5_000) { idx ->
            SubtitleCue(
                index = idx,
                startMs = idx * 3_000L,
                endMs = idx * 3_000L + 2_500L,
                cleanText = "Line $idx",
                words = emptyList()
            )
        }
        val nearest = SubtitleSyncEngine.findNearestCueIndex(largeCues, playbackPositionMs = 9_001_000L, offsetMs = 0L)
        assertEquals(3_000, nearest)
    }

    @Test
    fun urlNormalizerHandlesCopiedChatTextSpacesAndCloudLinks() {
        // Extra text from WhatsApp/Telegram around link
        val extracted = VideoUrlNormalizer.extractAndNormalize(
            "Watch video here: https://cdn.example.com/videos/movie.mp4?token=abc123\n"
        )
        assertNotNull(extracted)
        assertEquals("https://cdn.example.com/videos/movie.mp4?token=abc123", extracted?.playableUrl)
        assertEquals("MP4", extracted?.formatHint)

        // Google Drive share link normalized to direct stream endpoint
        val gdrive = VideoUrlNormalizer.extractAndNormalize(
            "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/view?usp=sharing"
        )
        assertEquals(
            "https://drive.google.com/uc?export=download&confirm=t&id=1AbCdEfGhIjKlMnOpQrStUvWxYz",
            gdrive?.playableUrl
        )

        // Dropbox dl=0 -> dl=1
        val dropbox = VideoUrlNormalizer.extractAndNormalize(
            "https://www.dropbox.com/s/xyz123/clip.mp4?dl=0"
        )
        assertEquals("https://www.dropbox.com/s/xyz123/clip.mp4?dl=1", dropbox?.playableUrl)

        // HLS link
        val hls = VideoUrlNormalizer.extractAndNormalize("https://stream.example.com/live/master.m3u8")
        assertEquals("HLS", hls?.formatHint)

        // Invalid input returns null
        assertNull(VideoUrlNormalizer.extractAndNormalize("not a valid link"))
    }
}
