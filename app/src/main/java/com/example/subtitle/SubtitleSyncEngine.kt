package com.example.subtitle

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Represents a single user Tap-to-Sync or Audio-Match calibration observation.
 */
data class CalibrationSample(
    val playbackPositionMs: Long,
    val targetOriginalMs: Long,
    val rawOffsetMs: Long,
    val label: String
)

data class CalibrationResult(
    val appliedOffsetMs: Long,
    val rawOffsetMs: Long,
    val sampleCount: Int,
    val refinedFromHistory: Boolean,
    val label: String
)

/**
 * Multi-tap calibration session:
 * - First tap computes exact (playbackMs - targetOriginalMs).
 * - Subsequent taps within a consistent cluster (±1500 ms) refine the offset using
 *   outlier-resistant median + recency weighting for sharper accuracy across multiple taps.
 * - A tap differing by > 1500 ms starts a clean new calibration cluster immediately.
 */
class SubtitleCalibrationSession(
    private val consistencyWindowMs: Long = 1_500L
) {
    private val samples = mutableListOf<CalibrationSample>()

    fun recordTap(
        currentPlaybackMs: Long,
        targetOriginalMs: Long,
        label: String
    ): CalibrationResult {
        val rawOffset = SubtitleSyncEngine.calculateTapSyncOffset(
            currentPlaybackMs = currentPlaybackMs,
            targetOriginalMs = targetOriginalMs
        )
        val newSample = CalibrationSample(
            playbackPositionMs = currentPlaybackMs,
            targetOriginalMs = targetOriginalMs,
            rawOffsetMs = rawOffset,
            label = label
        )

        val previousAnchor = samples.lastOrNull()?.rawOffsetMs
        val isConsistent = previousAnchor != null && abs(rawOffset - previousAnchor) <= consistencyWindowMs
        if (!isConsistent) {
            samples.clear()
        }
        samples.add(newSample)
        if (samples.size > 8) {
            samples.removeAt(0)
        }

        val refinedOffset = if (samples.size == 1) {
            rawOffset
        } else if (samples.size == 2) {
            // 60% weight on latest tap + 40% on prior consistent tap
            ((samples[0].rawOffsetMs * 0.4) + (samples[1].rawOffsetMs * 0.6)).toLong()
        } else {
            // Trimmed average / median-anchored blend for 3+ taps
            val sorted = samples.map { it.rawOffsetMs }.sorted()
            val trimmed = sorted.subList(1, sorted.size - 1)
            val coreAvg = trimmed.average()
            ((coreAvg * 0.65) + (rawOffset * 0.35)).toLong()
        }

        return CalibrationResult(
            appliedOffsetMs = refinedOffset,
            rawOffsetMs = rawOffset,
            sampleCount = samples.size,
            refinedFromHistory = samples.size > 1,
            label = label
        )
    }

    fun clear() {
        samples.clear()
    }

    fun sampleCount(): Int = samples.size
}

data class AudioMatchResult(
    val matchedCue: SubtitleCue,
    val matchedWord: SubtitleWord?,
    val recognizedPhrase: String,
    val targetOriginalMs: Long,
    val calculatedOffsetMs: Long,
    val confidence: Float
)

/**
 * Extensible language configuration for optional Speech-to-Subtitle Audio Matching.
 * Supports Bengali, English, Hindi, Japanese, and additional global BCP-47 languages.
 */
data class SpeechSyncLanguage(
    val bcp47Tag: String,
    val displayName: String,
    val shortCode: String
)

object SupportedSpeechLanguages {
    val ALL: List<SpeechSyncLanguage> = listOf(
        SpeechSyncLanguage("en-US", "English", "EN"),
        SpeechSyncLanguage("bn-BD", "বাংলা (Bengali)", "BN"),
        SpeechSyncLanguage("hi-IN", "हिन्दी (Hindi)", "HI"),
        SpeechSyncLanguage("ja-JP", "日本語 (Japanese)", "JA"),
        SpeechSyncLanguage("ko-KR", "한국어 (Korean)", "KO"),
        SpeechSyncLanguage("ar-SA", "العربية (Arabic)", "AR"),
        SpeechSyncLanguage("es-ES", "Español (Spanish)", "ES")
    )
}

object SubtitleSyncEngine {

    /**
     * Universal Tap-to-Sync offset calculation for ANY video, cue, word, and language:
     * Positive offset -> delays subtitles (when subtitles appeared too early).
     * Negative offset -> advances subtitles (when subtitles appeared too late).
     */
    fun calculateTapSyncOffset(
        currentPlaybackMs: Long,
        targetOriginalMs: Long
    ): Long {
        return currentPlaybackMs - targetOriginalMs
    }

    /**
     * Fast binary-search lookup of active cues at [playbackPositionMs] with [offsetMs] shift.
     */
    fun findActiveCues(
        cues: List<SubtitleCue>,
        playbackPositionMs: Long,
        offsetMs: Long
    ): List<SubtitleCue> {
        if (cues.isEmpty()) return emptyList()
        val targetOriginalMs = playbackPositionMs - offsetMs

        var lo = 0
        var hi = cues.lastIndex
        var candidate = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= targetOriginalMs) {
                candidate = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (candidate < 0) return emptyList()

        val active = mutableListOf<SubtitleCue>()
        var i = candidate
        while (i >= 0 && (targetOriginalMs - cues[i].startMs) <= 30_000L) {
            if (targetOriginalMs in cues[i].startMs..cues[i].endMs) {
                active.add(cues[i])
            }
            i--
        }
        return active.asReversed()
    }

    /**
     * Finds the index of the currently active or nearest upcoming cue for smooth live scrolling.
     */
    fun findNearestCueIndex(
        cues: List<SubtitleCue>,
        playbackPositionMs: Long,
        offsetMs: Long
    ): Int {
        if (cues.isEmpty()) return -1
        val targetOriginalMs = playbackPositionMs - offsetMs

        var lo = 0
        var hi = cues.lastIndex
        var best = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= targetOriginalMs) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (best + 1 < cues.size && targetOriginalMs > cues[best].endMs) {
            val distCurrent = targetOriginalMs - cues[best].endMs
            val distNext = cues[best + 1].startMs - targetOriginalMs
            if (distNext < distCurrent) {
                return best + 1
            }
        }
        return best
    }

    /**
     * Real speech-to-subtitle alignment matcher (never fabricates matches):
     * Compares actually recognized spoken text against loaded subtitle cues universally
     * across Latin, Bengali, Devanagari, CJK, Arabic, and Hangul scripts.
     *
     * Returns null if no cue reaches the minimum real match threshold (>= 0.36).
     */
    fun matchSpokenTextToSubtitle(
        recognizedCandidates: List<String>,
        cues: List<SubtitleCue>,
        speechTimestampMs: Long,
        currentOffsetMs: Long,
        localWindowMs: Long = 180_000L
    ): AudioMatchResult? {
        if (cues.isEmpty()) return null
        val cleanedCandidates = recognizedCandidates
            .map { normalizeUniversalText(it) }
            .filter { it.length >= 2 }
            .distinct()
        if (cleanedCandidates.isEmpty()) return null

        val expectedOriginalMs = speechTimestampMs - currentOffsetMs

        // Prefer cues near current playback window first; fall back to full track if needed
        val nearbyCues = cues.filter { abs(it.startMs - expectedOriginalMs) <= localWindowMs }
        val searchPools = if (nearbyCues.isNotEmpty() && nearbyCues.size < cues.size) {
            listOf(nearbyCues, cues)
        } else {
            listOf(cues)
        }

        for (pool in searchPools) {
            var bestScore = 0f
            var bestCue: SubtitleCue? = null
            var bestPhrase = ""

            for (phrase in cleanedCandidates) {
                val phraseTokens = tokenizeNormalized(phrase)
                for (cue in pool) {
                    val cueNorm = normalizeUniversalText(cue.cleanText)
                    if (cueNorm.length < 2) continue
                    val score = computeUniversalTextSimilarity(phrase, phraseTokens, cueNorm)
                    if (score > bestScore) {
                        bestScore = score
                        bestCue = cue
                        bestPhrase = phrase
                    }
                }
            }

            if (bestCue != null && bestScore >= 0.36f) {
                // Attempt word-level alignment inside the matched cue
                val phraseTokens = tokenizeNormalized(bestPhrase)
                var matchedWord: SubtitleWord? = null
                var bestWordScore = 0f
                for (word in bestCue.words) {
                    val wNorm = normalizeUniversalText(word.text)
                    if (wNorm.length < 2) continue
                    for (pt in phraseTokens) {
                        val ws = normalizedLevenshteinSimilarity(pt, wNorm)
                        if (ws > bestWordScore && ws >= 0.72f) {
                            bestWordScore = ws
                            matchedWord = word
                        }
                    }
                }

                val targetOriginalMs = matchedWord?.estimatedTimeMs ?: bestCue.startMs
                val calculatedOffset = calculateTapSyncOffset(
                    currentPlaybackMs = speechTimestampMs,
                    targetOriginalMs = targetOriginalMs
                )
                return AudioMatchResult(
                    matchedCue = bestCue,
                    matchedWord = matchedWord,
                    recognizedPhrase = bestPhrase,
                    targetOriginalMs = targetOriginalMs,
                    calculatedOffsetMs = calculatedOffset,
                    confidence = bestScore.coerceIn(0f, 1f)
                )
            }
        }
        return null
    }

    internal fun normalizeUniversalText(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        val sb = StringBuilder(nfkc.length)
        var prevSpace = false
        for (ch in nfkc) {
            if (Character.isLetterOrDigit(ch) || Character.getType(ch) == Character.NON_SPACING_MARK.toInt() ||
                Character.getType(ch) == Character.COMBINING_SPACING_MARK.toInt()
            ) {
                sb.append(ch)
                prevSpace = false
            } else if (Character.isWhitespace(ch)) {
                if (!prevSpace && sb.isNotEmpty()) {
                    sb.append(' ')
                    prevSpace = true
                }
            }
        }
        return sb.toString().trim()
    }

    private fun tokenizeNormalized(norm: String): List<String> {
        return norm.split(' ').filter { it.isNotBlank() }
    }

    private fun computeUniversalTextSimilarity(
        phrase: String,
        phraseTokens: List<String>,
        cueNorm: String
    ): Float {
        if (cueNorm == phrase) return 1.0f
        if (cueNorm.contains(phrase) && phrase.length >= 3) {
            val coverage = (phrase.length.toFloat() / cueNorm.length.toFloat()).coerceIn(0.45f, 0.98f)
            return max(0.75f, coverage)
        }
        if (phrase.contains(cueNorm) && cueNorm.length >= 3) {
            return 0.78f
        }

        val cueTokens = tokenizeNormalized(cueNorm)
        if (phraseTokens.isNotEmpty() && cueTokens.isNotEmpty()) {
            var matchedWeight = 0f
            for (pt in phraseTokens) {
                var bestTokenSim = 0f
                for (ct in cueTokens) {
                    val sim = if (pt == ct) 1f else normalizedLevenshteinSimilarity(pt, ct)
                    if (sim > bestTokenSim) bestTokenSim = sim
                }
                if (bestTokenSim >= 0.72f) {
                    matchedWeight += bestTokenSim
                }
            }
            val tokenRecall = matchedWeight / phraseTokens.size.toFloat()
            val tokenPrecision = matchedWeight / cueTokens.size.toFloat()
            val f1 = if (tokenRecall + tokenPrecision > 0f) {
                (2f * tokenRecall * tokenPrecision) / (tokenRecall + tokenPrecision)
            } else 0f
            val charSim = normalizedLevenshteinSimilarity(phrase, cueNorm)
            return max(f1, charSim * 0.9f)
        }

        return normalizedLevenshteinSimilarity(phrase, cueNorm)
    }

    internal fun normalizedLevenshteinSimilarity(a: String, b: String): Float {
        if (a == b) return 1f
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1f
        val dist = levenshteinDistance(a, b)
        return (1f - dist.toFloat() / maxLen.toFloat()).coerceIn(0f, 1f)
    }

    private fun levenshteinDistance(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..n) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }

    fun formatOffsetMs(offsetMs: Long): String {
        val sign = if (offsetMs >= 0) "+" else "-"
        return String.format(Locale.US, "%s%d ms", sign, abs(offsetMs))
    }

    fun formatOffsetSeconds(offsetMs: Long): String {
        val sign = if (offsetMs >= 0) "+" else "-"
        val seconds = abs(offsetMs) / 1000.0
        return String.format(Locale.US, "%s%.2fs", sign, seconds)
    }

    fun formatTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
