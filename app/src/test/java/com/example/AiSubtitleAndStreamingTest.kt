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
}
