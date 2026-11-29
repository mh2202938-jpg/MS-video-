package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log

/**
 * Special Gift Audio Equalizer Presets powered by real Android `Equalizer` + `BassBoost`.
 */
enum class CinemaEqPreset(
    val label: String,
    val subtitle: String,
    val bassStrength: Short, // 0..1000
    val bandOffsetsDb: List<Int> // 5-band target offsets in dB (-6..+6)
) {
    NORMAL("Normal", "Balanced original sound", 0, listOf(0, 0, 0, 0, 0)),
    CINEMA_3D("Cinema 3D", "Deep theater punch & crisp highs", 650, listOf(4, 2, 1, 3, 5)),
    EXTRA_BASS("Extra Bass", "Booming sub-bass for action & music", 950, listOf(6, 4, 0, 1, 2)),
    CRYSTAL_VOICE("Crystal Dialogue", "Clear voices & boosted speech", 150, listOf(-2, 1, 5, 4, 1)),
    ANIME_ACTION("Anime & Action", "Dynamic soundtrack + punchy SFX", 550, listOf(4, 1, 2, 4, 4)),
    NIGHT_SOFT("Night Soft", "Gentle bass, clear late-night audio", 0, listOf(-4, -1, 3, 2, -2))
}

internal class CinemaAudioFx {
    companion object {
        private const val TAG = "CinemaAudioFx"
    }

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var attachedSessionId: Int = -1
    private var activePreset: CinemaEqPreset = CinemaEqPreset.NORMAL

    fun applyPreset(audioSessionId: Int, preset: CinemaEqPreset) {
        activePreset = preset
        if (audioSessionId <= 0) return

        try {
            if (attachedSessionId != audioSessionId) {
                release()
                attachedSessionId = audioSessionId
                equalizer = Equalizer(0, audioSessionId)
                bassBoost = BassBoost(0, audioSessionId)
            }

            val eq = equalizer
            if (eq != null) {
                val enabled = preset != CinemaEqPreset.NORMAL
                eq.enabled = enabled
                if (enabled) {
                    val bands = eq.numberOfBands.toInt()
                    val range = eq.bandLevelRange
                    val minLevel = range[0].toInt()
                    val maxLevel = range[1].toInt()
                    for (b in 0 until bands) {
                        val normIdx = if (bands <= 1) 0 else ((b.toFloat() / (bands - 1)) * 4f).toInt().coerceIn(0, 4)
                        val targetMb = (preset.bandOffsetsDb[normIdx] * 100).coerceIn(minLevel, maxLevel)
                        eq.setBandLevel(b.toShort(), targetMb.toShort())
                    }
                }
            }

            val bass = bassBoost
            if (bass != null && bass.strengthSupported) {
                val enableBass = preset.bassStrength > 0
                bass.enabled = enableBass
                if (enableBass) {
                    bass.setStrength(preset.bassStrength.coerceIn(0, 1000))
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "AudioFX unavailable on this session: ${t.message}")
        }
    }

    fun release() {
        runCatching { equalizer?.enabled = false }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.enabled = false }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        attachedSessionId = -1
    }
}
