package com.example

import com.example.ai.OnDeviceAiTranslator
import com.google.mlkit.nl.translate.TranslateLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSubtitleAndStreamingTest {

    @Test
    fun normalizeIsoLanguageHint_handlesIso639OneAndTwoAndTrackLabels() {
        assertEquals(TranslateLanguage.ENGLISH, OnDeviceAiTranslator.normalizeIsoLanguageHint("en"))
        assertEquals(TranslateLanguage.ENGLISH, OnDeviceAiTranslator.normalizeIsoLanguageHint("eng"))
        assertEquals(TranslateLanguage.ENGLISH, OnDeviceAiTranslator.normalizeIsoLanguageHint("en-US"))
        assertEquals(TranslateLanguage.ENGLISH, OnDeviceAiTranslator.normalizeIsoLanguageHint("Track 1 - English (SDH)"))
        assertEquals(TranslateLanguage.JAPANESE, OnDeviceAiTranslator.normalizeIsoLanguageHint("jpn"))
        assertEquals(TranslateLanguage.KOREAN, OnDeviceAiTranslator.normalizeIsoLanguageHint("kor"))
        assertEquals(TranslateLanguage.BENGALI, OnDeviceAiTranslator.normalizeIsoLanguageHint("ben"))
        assertEquals(TranslateLanguage.HINDI, OnDeviceAiTranslator.normalizeIsoLanguageHint("hin"))
        assertEquals(TranslateLanguage.ARABIC, OnDeviceAiTranslator.normalizeIsoLanguageHint("ara"))
        assertEquals(TranslateLanguage.SPANISH, OnDeviceAiTranslator.normalizeIsoLanguageHint("Spanish [Full]"))
        assertNull(OnDeviceAiTranslator.normalizeIsoLanguageHint("und"))
        assertNull(OnDeviceAiTranslator.normalizeIsoLanguageHint(""))
        assertNull(OnDeviceAiTranslator.normalizeIsoLanguageHint(null))
    }

    @Test
    fun isLikelyEnglishLatinSample_detectsEnglishAndRejectsOtherLanguages() {
        assertTrue(OnDeviceAiTranslator.isLikelyEnglishLatinSample("What are you doing here? I don't know."))
        assertTrue(OnDeviceAiTranslator.isLikelyEnglishLatinSample("Wait, come with me right now!"))
        assertTrue(OnDeviceAiTranslator.isLikelyEnglishLatinSample("Okay, thanks."))
        assertFalse(OnDeviceAiTranslator.isLikelyEnglishLatinSample("Bonjour tout le monde, comment allez-vous aujourd'hui?"))
        assertFalse(OnDeviceAiTranslator.isLikelyEnglishLatinSample("Hola amigos, buenos días a todos"))
        assertFalse(OnDeviceAiTranslator.isLikelyEnglishLatinSample("আমি তোমাকে ভালোবাসি"))
        assertFalse(OnDeviceAiTranslator.isLikelyEnglishLatinSample("こんにちは、元気ですか"))
    }

    @Test
    fun aiTranslateMode_isComingSoonAndLiveAudioCaptureBuffer_capturesAndExtractsMono16kPcm() {
        assertEquals("AI Translate", com.example.ai.AiSubtitleMode.AI_TRANSLATE.label)
        assertTrue(com.example.ai.AiSubtitleMode.AI_TRANSLATE.description.contains("Coming Soon", ignoreCase = true))

        val uri = "https://stream.example.com/live/playlist.m3u8"
        com.example.player.LiveAudioCaptureBuffer.setSession(uri, enabled = true)
        com.example.player.LiveAudioCaptureBuffer.updatePlaybackPosition(uri, 12_000L)

        // Feed 4 seconds of 48kHz stereo 16-bit PCM into LiveAudioCaptureBuffer
        val sampleRate = 48_000
        val channels = 2
        val frames = sampleRate * 4
        val buf = java.nio.ByteBuffer.allocateDirect(frames * channels * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val s = ((i % 200) * 100).toShort()
            buf.putShort(s)
            buf.putShort(s)
        }
        buf.flip()
        val initialPos = buf.position()

        com.example.player.LiveAudioCaptureBuffer.onPcm16Input(buf, sampleRate, channels)
        // Must NEVER mutate caller ByteBuffer position
        assertEquals(initialPos, buf.position())

        val extracted = com.example.player.LiveAudioCaptureBuffer.extractCapturedWavSegment(uri)
        assertTrue(extracted != null)
        assertEquals(16_000, extracted!!.sampleRate)
        assertTrue(extracted.actualDurationMs >= 3_000L)
        assertTrue(extracted.pcm16Bytes.isNotEmpty())

        com.example.player.LiveAudioCaptureBuffer.setSession(null, enabled = false)
        assertNull(com.example.player.LiveAudioCaptureBuffer.extractCapturedWavSegment(uri))
    }
}
