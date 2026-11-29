package com.example

import com.example.ai.AiSubtitleLanguage
import com.example.ai.BanglaSubtitlePolisher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BanglaSubtitlePolisherTest {

    @Test
    fun onePieceFaceOfAGod_neverProducesBolchonOrAllah() {
        val english = "Are you saying that's the face of a god?!"
        val prepared = BanglaSubtitlePolisher.prepareSourceForTranslation(english)
        assertTrue(
            "Pre-translation should normalize 'a god' to 'a deity', got: $prepared",
            prepared.contains("a deity", ignoreCase = true)
        )

        // Even if ML Kit outputs literal "আপনি কি বলছেন এটি একটি আল্লাহর চেহারা?!",
        // polisher MUST convert it cleanly to "আপনি কি বলছেন এটা কোনো দেবতার চেহারা?!" with ZERO typos!
        val mlKitLiteral = "আপনি কি বলছেন এটি একটি আল্লাহর চেহারা?!"
        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = mlKitLiteral,
            targetLanguage = AiSubtitleLanguage.BENGALI,
            originalSource = english
        )

        assertFalse("Must never produce typo 'বলছোন': $polished", polished.contains("বলছোন"))
        assertFalse("Must never misuse 'আল্লাহ' for fantasy 'a god': $polished", polished.contains("আল্লাহ"))
        assertTrue("Should preserve proper verb 'বলছেন': $polished", polished.contains("বলছেন"))
        assertTrue("Should use 'কোনো দেবতার': $polished", polished.contains("কোনো দেবতার"))
        assertTrue("Yes/no question should use 'আপনি কি বলছেন': $polished", polished.contains("আপনি কি বলছেন"))
    }

    @Test
    fun repairsAlreadyMangledMlKitVerbsAndClassifiers() {
        val broken = "আপনি কী বলছোন এটা একটা আল্লাহর চেহারা?!"
        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = broken,
            targetLanguage = AiSubtitleLanguage.BENGALI,
            originalSource = "Are you saying that's the face of a god?!"
        )
        assertEquals("আপনি কি বলছেন এটা কোনো দেবতার চেহারা?!", polished)
    }

    @Test
    fun animeDeityVariants_mapToDeityBeforeAndDebotaAfter() {
        val sunGodPrep = BanglaSubtitlePolisher.prepareSourceForTranslation("He is the Sun God Nika!")
        assertTrue(sunGodPrep.contains("Sun deity", ignoreCase = true))

        val godsPrep = BanglaSubtitlePolisher.prepareSourceForTranslation("The gods of the sea are angry.")
        assertTrue(godsPrep.contains("deities", ignoreCase = true))

        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = "তিনি সূর্য আল্লাহর শক্তি পেয়েছেন।",
            targetLanguage = AiSubtitleLanguage.BENGALI,
            originalSource = "He gained the power of the Sun God."
        )
        assertFalse(polished.contains("আল্লাহ"))
        assertTrue(polished.contains("দেবতার"))
    }

    @Test
    fun explicitAllahInSource_isPreservedRespectfully() {
        val source = "Allah is the Most Merciful."
        val prepared = BanglaSubtitlePolisher.prepareSourceForTranslation(source)
        assertTrue(prepared.contains("Allah"))

        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = "আল্লাহ পরম দয়ালু।",
            targetLanguage = AiSubtitleLanguage.BENGALI,
            originalSource = source
        )
        assertTrue(polished.contains("আল্লাহ"))
        assertFalse(polished.contains("দেবতা"))
    }

    @Test
    fun wordBoundaryPreventsConjugatedVerbCorruption() {
        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = "আপনি কি বলছেন এবং কি করছেন?",
            targetLanguage = AiSubtitleLanguage.BENGALI,
            originalSource = "Are you speaking and doing?"
        )
        assertFalse(polished.contains("বলছোন"))
        assertFalse(polished.contains("করছোন"))
        assertTrue(polished.contains("বলছেন"))
        assertTrue(polished.contains("করছেন"))
    }

    @Test
    fun openWhatQuestion_keepsProperKiSpelling() {
        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = "তুমি কি বলছ?",
            targetLanguage = AiSubtitleLanguage.BENGALI,
            originalSource = "What are you saying?"
        )
        assertEquals("তুমি কী বলছো?", polished)
    }
}
