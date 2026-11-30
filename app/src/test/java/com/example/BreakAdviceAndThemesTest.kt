package com.example

import com.example.i18n.AppLanguage
import com.example.music.AudioPlayerTheme
import com.example.music.VideoDisplayMode
import com.example.ui.components.BreakAdviceBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakAdviceAndThemesTest {

    @Test
    fun breakAdviceBank_hasOver1000UniqueBengaliAndEnglishEntries() {
        val bn = BreakAdviceBank.allAdviceForLanguage(AppLanguage.BENGALI)
        val en = BreakAdviceBank.allAdviceForLanguage(AppLanguage.ENGLISH)

        assertTrue("Expected >= 1000 Bengali advice items, got ${bn.size}", bn.size >= 1000)
        assertTrue("Expected >= 1000 English advice items, got ${en.size}", en.size >= 1000)
        assertEquals("All Bengali advice entries must be unique", bn.size, bn.toSet().size)
        assertEquals("All English advice entries must be unique", en.size, en.toSet().size)
        assertTrue(bn.all { it.isNotBlank() })
        assertTrue(en.all { it.isNotBlank() })
    }

    @Test
    fun breakAdviceBank_nextFreshAdviceIndex_avoidsImmediateRepeatsAndWrapsSafely() {
        val picks = (1..40).map { BreakAdviceBank.nextFreshAdviceIndex() }
        assertEquals("40 consecutive fresh indices should all be distinct", 40, picks.toSet().size)
        val bnSample = BreakAdviceBank.adviceAt(picks.first(), AppLanguage.BENGALI)
        val enSample = BreakAdviceBank.adviceAt(picks.first(), AppLanguage.ENGLISH)
        assertTrue(bnSample.isNotBlank())
        assertTrue(enSample.isNotBlank())
        assertNotEquals(bnSample, enSample)
    }

    @Test
    fun breakAdviceBank_copyForLanguage_localizesKeyLanguages() {
        val bnCopy = BreakAdviceBank.copyForLanguage(AppLanguage.BENGALI)
        val enCopy = BreakAdviceBank.copyForLanguage(AppLanguage.ENGLISH)
        val hiCopy = BreakAdviceBank.copyForLanguage(AppLanguage.HINDI)
        val arCopy = BreakAdviceBank.copyForLanguage(AppLanguage.ARABIC)

        assertTrue(bnCopy.title.contains("ব্রেক"))
        assertTrue(enCopy.title.contains("Break"))
        assertTrue(hiCopy.title.contains("ब्रेक"))
        assertTrue(arCopy.title.isNotBlank())
    }

    @Test
    fun audioPlayerTheme_andVideoDisplayMode_roundTripCodes() {
        assertEquals(5, AudioPlayerTheme.entries.size)
        AudioPlayerTheme.entries.forEach { theme ->
            assertEquals(theme, AudioPlayerTheme.fromCode(theme.code))
        }
        assertEquals(AudioPlayerTheme.SPINNING_VINYL, AudioPlayerTheme.fromCode("unknown"))

        assertEquals(3, VideoDisplayMode.entries.size)
        VideoDisplayMode.entries.forEach { mode ->
            assertEquals(mode, VideoDisplayMode.fromCode(mode.code))
        }
        assertEquals(VideoDisplayMode.GRID, VideoDisplayMode.LIST.next())
        assertEquals(VideoDisplayMode.FOLDERS, VideoDisplayMode.GRID.next())
        assertEquals(VideoDisplayMode.LIST, VideoDisplayMode.FOLDERS.next())
    }

    @Test
    fun appThemePreset_includesAll12ThemesAndRoundTripsCodes() {
        val presets = com.example.ui.theme.AppThemePreset.entries
        assertEquals(12, presets.size)
        presets.forEach { preset ->
            assertEquals(preset, com.example.ui.theme.AppThemePreset.fromCode(preset.code))
        }
        assertTrue(presets.contains(com.example.ui.theme.AppThemePreset.AMOLED_CYBER))
        assertTrue(presets.contains(com.example.ui.theme.AppThemePreset.SAKURA_NEON))
        assertTrue(presets.contains(com.example.ui.theme.AppThemePreset.MATRIX_GREEN))
        assertTrue(presets.contains(com.example.ui.theme.AppThemePreset.VELVET_RUBY))
        assertTrue(presets.contains(com.example.ui.theme.AppThemePreset.ARCTIC_FROST))
        assertEquals(
            com.example.ui.theme.AppThemePreset.OBSIDIAN_VIOLET,
            com.example.ui.theme.AppThemePreset.fromCode("nonexistent_theme")
        )
    }
}
