package com.example.ai

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.util.Log
import com.example.subtitle.SubtitleCue
import com.example.subtitle.UniversalSubtitleParser
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class AppCheckBlockedException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)
class AudioCapturePendingException(message: String = "Listening to video audio...") : IllegalStateException(message)

/**
 * All 59 world languages natively supported by MS Player Live AI Subtitles (On-Device ML Kit + Cloud Gemini).
 * Works from ANY source subtitle language to ANY target language with zero VPN required.
 */
enum class AiSubtitleLanguage(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val isPopular: Boolean = false
) {
    BENGALI("bn", "Bengali", "বাংলা", isPopular = true),
    ENGLISH("en", "English", "English", isPopular = true),
    HINDI("hi", "Hindi", "हिन्दी", isPopular = true),
    URDU("ur", "Urdu", "اردو", isPopular = true),
    ARABIC("ar", "Arabic", "العربية", isPopular = true),
    SPANISH("es", "Spanish", "Español", isPopular = true),
    FRENCH("fr", "French", "Français", isPopular = true),
    PORTUGUESE("pt", "Portuguese", "Português", isPopular = true),
    RUSSIAN("ru", "Russian", "Русский", isPopular = true),
    MANDARIN("zh", "Chinese", "中文", isPopular = true),
    JAPANESE("ja", "Japanese", "日本語", isPopular = true),
    KOREAN("ko", "Korean", "한국어", isPopular = true),
    TURKISH("tr", "Turkish", "Türkçe", isPopular = true),
    INDONESIAN("id", "Indonesian", "Bahasa Indonesia", isPopular = true),
    MALAY("ms", "Malay", "Bahasa Melayu", isPopular = true),
    THAI("th", "Thai", "ไทย", isPopular = true),
    VIETNAMESE("vi", "Vietnamese", "Tiếng Việt"),
    GERMAN("de", "German", "Deutsch"),
    ITALIAN("it", "Italian", "Italiano"),
    PERSIAN("fa", "Persian / Farsi", "فارسی"),
    TAMIL("ta", "Tamil", "தமிழ்"),
    TELUGU("te", "Telugu", "తెలుగు"),
    MARATHI("mr", "Marathi", "मराठी"),
    GUJARATI("gu", "Gujarati", "ગુજરાતી"),
    KANNADA("kn", "Kannada", "ಕನ್ನಡ"),
    TAGALOG("tl", "Tagalog / Filipino", "Tagalog"),
    POLISH("pl", "Polish", "Polski"),
    DUTCH("nl", "Dutch", "Nederlands"),
    UKRAINIAN("uk", "Ukrainian", "Українська"),
    GREEK("el", "Greek", "Ελληνικά"),
    HEBREW("he", "Hebrew", "עברית"),
    SWAHILI("sw", "Swahili", "Kiswahili"),
    CZECH("cs", "Czech", "Čeština"),
    SWEDISH("sv", "Swedish", "Svenska"),
    ROMANIAN("ro", "Romanian", "Română"),
    HUNGARIAN("hu", "Hungarian", "Magyar"),
    FINNISH("fi", "Finnish", "Suomi"),
    DANISH("da", "Danish", "Dansk"),
    NORWEGIAN("no", "Norwegian", "Norsk"),
    CROATIAN("hr", "Croatian", "Hrvatski"),
    BULGARIAN("bg", "Bulgarian", "Български"),
    SLOVAK("sk", "Slovak", "Slovenčina"),
    SLOVENIAN("sl", "Slovenian", "Slovenščina"),
    LITHUANIAN("lt", "Lithuanian", "Lietuvių"),
    LATVIAN("lv", "Latvian", "Latviešu"),
    ESTONIAN("et", "Estonian", "Eesti"),
    ALBANIAN("sq", "Albanian", "Shqip"),
    GEORGIAN("ka", "Georgian", "ქართული"),
    MACEDONIAN("mk", "Macedonian", "Македонски"),
    WELSH("cy", "Welsh", "Cymraeg"),
    IRISH("ga", "Irish", "Gaeilge"),
    ICELANDIC("is", "Icelandic", "Íslenska"),
    CATALAN("ca", "Catalan", "Català"),
    GALICIAN("gl", "Galician", "Galego"),
    ESPERANTO("eo", "Esperanto", "Esperanto"),
    AFRIKAANS("af", "Afrikaans", "Afrikaans"),
    BELARUSIAN("be", "Belarusian", "Беларуская"),
    HAITIAN_CREOLE("ht", "Haitian Creole", "Kreyòl Ayisyen"),
    MALTESE("mt", "Maltese", "Malti");

    val displayLabel: String
        get() = if (nativeName == englishName) englishName else "$nativeName ($englishName)"

    fun matchesQuery(rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return true
        return englishName.lowercase().contains(q) ||
            nativeName.lowercase().contains(q) ||
            code.lowercase() == q ||
            (this == BENGALI && (q.contains("bangla") || q.contains("bengali"))) ||
            (this == MANDARIN && q.contains("mandarin"))
    }

    companion object {
        val popularEntries: List<AiSubtitleLanguage> = entries.filter { it.isPopular }

        fun fromCode(code: String?): AiSubtitleLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: BENGALI
    }
}

enum class AiSubtitleMode(val label: String, val description: String) {
    AI_SUB("AI Sub", "Translates video or external subtitles into smart conversational Bangla & 59+ world languages."),
    AI_TRANSLATE("AI Translate", "Coming Soon — Voice-to-subtitle translation will arrive in an upcoming update")
}

sealed interface AiSubtitleStatus {
    data object Idle : AiSubtitleStatus
    data class Generating(val detail: String) : AiSubtitleStatus
    data class Active(val modeLabel: String, val cueCount: Int) : AiSubtitleStatus
    data class Error(val message: String) : AiSubtitleStatus
}

data class AiSubtitleState(
    val enabled: Boolean = false,
    val mode: AiSubtitleMode = AiSubtitleMode.AI_SUB,
    val language: AiSubtitleLanguage = AiSubtitleLanguage.BENGALI,
    val status: AiSubtitleStatus = AiSubtitleStatus.Idle,
    val cues: List<SubtitleCue> = emptyList()
)

private data class ExtractedAudioSegment(
    val bytes: ByteArray,
    val mimeType: String,
    val actualStartMs: Long,
    val actualDurationMs: Long
)

/**
 * Real-time Gemini-powered Smart AI Subtitle engine built on Firebase AI Logic (`Firebase.ai`) + App Check.
 * Supports two live modes while a video plays:
 * 1. Smart Live Subtitle Translation: translates rolling windows of existing subtitle cues into natural,
 *    modern conversational cinema dialogue in the chosen language (with continuity context).
 * 2. Live Voice AI Transcription: slices lightweight rolling 18s audio segments from local videos
 *    (supporting AAC, Opus, Vorbis, MP3, plus universal MediaCodec -> 16kHz mono WAV decoding for AC-3/EAC-3/FLAC/MKV)
 *    with exact keyframe-compensated timestamps and sends inline audio to `gemini-3.8-flash`.
 */
object AiSubtitleEngine {

    private const val TAG = "AiSubtitleEngine"
    private const val MODEL_NAME = "gemini-3.8-flash"
    private const val TIMEOUT_MS = 60_000L
    private const val CLOUD_SUB_PROBE_TIMEOUT_MS = 6_500L
    const val AUDIO_CHUNK_DURATION_MS = 18_000L
    private const val MAX_INLINE_AUDIO_BYTES = 12 * 1024 * 1024 // Stay well below 20MB limit
    private const val TARGET_WAV_SAMPLE_RATE = 16_000

    /**
     * Tracks whether Cloud Firebase AI Logic returned an App Check 403 error in this session
     * (e.g., on a sideloaded debug APK). When true, AI Sub routes directly to Google ML Kit
     * on-device neural translation with zero 403 retry delay!
     */
    private val cloudAppCheckBlocked = AtomicBoolean(false)

    fun isCloudAppCheckBlocked(): Boolean = cloudAppCheckBlocked.get()

    private val subtitleBatchSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "cues" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "startMs" to Schema.integer(description = "Cue start time in milliseconds"),
                            "endMs" to Schema.integer(description = "Cue end time in milliseconds"),
                            "text" to Schema.string(description = "Smart, natural, modern conversational subtitle line in the target language")
                        )
                    ),
                    description = "Ordered list of synchronized subtitle cues"
                )
            )
        )
    }

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                temperature = 0.25f
                responseMimeType = "application/json"
                responseSchema = subtitleBatchSchema
            },
            systemInstruction = content {
                text(
                    """
                    You are an elite cinema & TV subtitle localizer.
                    Rules you ALWAYS follow:
                    1. Write smart, modern, idiomatic, conversational dialogue that sounds 100% natural to native viewers — NEVER robotic, bookish, or word-for-word literal translations.
                    2. Preserve emotion, tone, humor, urgency, idioms, and speaker intent.
                    3. Keep every subtitle concise and effortless to read on a mobile screen (1-2 short lines, ideally <= 42 characters per line).
                    4. For Bengali (বাংলা): ALWAYS use crisp, flawless, modern everyday spoken Bengali (চলিত ভাষা) used in cinema/drama/anime, with accurate spelling and verb conjugations (NEVER typos like "বলছোন" or stiff সাধু ভাষা).
                    5. Context-aware terminology (CRITICAL): In anime, fantasy, sci-fi, and mythology dialogue, ALWAYS translate "a god", "gods", "sun god", "sea god", "demon god", "goddess", or "deity" as "দেবতা" / "দেবী" / "দেবতাদের" — NEVER misuse "আল্লাহ" unless the speaker explicitly says "Allah" in an Islamic context. Use proper human classifiers ("একজন দেবতা", "কোনো দেবতার", "একজন মানুষ" — NEVER "একটা আল্লাহ" or "একটা দেবতা"). Distinguish yes/no "কি" ("আপনি কি বলছেন...") from open-question "কী" ("তুমি কী বলছো?").
                    6. For ALL other world languages (Hindi, Urdu, Arabic, Japanese, Korean, Turkish, Spanish, French, Portuguese, Chinese, Russian, Indonesian, Thai, German, Italian, Tamil, Telugu, Persian, etc.): likewise use authentic, modern spoken dialogue in native script.
                    7. Never add speaker annotations like "[music]" unless spoken dialogue is absent, and never include markdown, HTML tags, or extra explanations.
                    """.trimIndent()
                )
            }
        )
    }

    /**
     * Mode 1: Smartly translates a rolling batch of existing subtitle cues into [targetLanguage].
     * Uses Cloud Gemini (`Firebase.ai` `gemini-3.8-flash`) first, and automatically falls back to
     * Google ML Kit On-Device Neural Translation whenever Firebase App Check blocks a sideloaded
     * debug APK or when offline — guaranteeing live Bangla & 10-language AI subtitles always work!
     */
    suspend fun translateSubtitleBatch(
        sourceCues: List<SubtitleCue>,
        targetLanguage: AiSubtitleLanguage,
        previousContext: List<String> = emptyList(),
        videoCacheKey: String? = null,
        sourceLanguageHint: String? = null,
        onStatusUpdate: ((String) -> Unit)? = null
    ): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
        if (sourceCues.isEmpty()) return@withContext Result.success(emptyList())

        // On sideloaded APKs (no registered harness debug token) or after a cloud block/timeout,
        // route directly to On-Device ML Kit Neural AI — ZERO loading hang, ZERO VPN required!
        val skipCloudForSideload = !isUsingRegisteredHarnessToken()
        if (cloudAppCheckBlocked.get() || skipCloudForSideload) {
            cloudAppCheckBlocked.set(true)
            return@withContext OnDeviceAiTranslator.translateBatch(
                sourceCues = sourceCues,
                targetLanguage = targetLanguage,
                videoCacheKey = videoCacheKey,
                sourceLanguageHint = sourceLanguageHint,
                onStatusUpdate = onStatusUpdate
            )
        }

        try {
            val payloadLines = buildString {
                sourceCues.forEach { cue ->
                    append(cue.startMs)
                    append('|')
                    append(cue.endMs)
                    append('|')
                    append(cue.cleanText.replace('\n', ' ').trim())
                    append('\n')
                }
            }
            val contextBlock = if (previousContext.isNotEmpty()) {
                "Recent dialogue context (for pronoun & tone continuity, do NOT output these again):\n" +
                    previousContext.joinToString("\n") + "\n\n"
            } else {
                ""
            }
            val prompt = """
                ${contextBlock}Localize the following timed video subtitle lines into smart, natural, conversational ${targetLanguage.englishName} (${targetLanguage.nativeName}).
                - Keep EVERY startMs and endMs EXACTLY identical to the input.
                - Output one translated cue per input line in the exact same order.
                - Adapt idioms and phrasing so it reads like a professional Netflix/cinema subtitle in ${targetLanguage.nativeName}.

                Input lines (format: startMs|endMs|text):
                $payloadLines
            """.trimIndent()

            // Fast 6.5s timeout so networks without VPN NEVER hang forever waiting on cloud endpoints
            val response = withTimeout(CLOUD_SUB_PROBE_TIMEOUT_MS) {
                executeWithAppCheckRecovery {
                    model.generateContent(prompt)
                }
            }
            val rawJson = response.text
                ?: return@withContext OnDeviceAiTranslator.translateBatch(
                    sourceCues = sourceCues,
                    targetLanguage = targetLanguage,
                    videoCacheKey = videoCacheKey,
                    sourceLanguageHint = sourceLanguageHint,
                    onStatusUpdate = onStatusUpdate
                )
            val parsed = parseCuesJson(rawJson, baseOffsetMs = 0L).mapIndexed { idx, cue ->
                val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
                    translated = cue.cleanText,
                    targetLanguage = targetLanguage,
                    originalSource = sourceCues.getOrNull(idx)?.cleanText
                )
                UniversalSubtitleParser.buildCue(idx, cue.startMs, cue.endMs, polished.ifEmpty { cue.cleanText })
            }
            if (parsed.isNotEmpty()) {
                Result.success(parsed)
            } else {
                OnDeviceAiTranslator.translateBatch(
                    sourceCues = sourceCues,
                    targetLanguage = targetLanguage,
                    videoCacheKey = videoCacheKey,
                    sourceLanguageHint = sourceLanguageHint,
                    onStatusUpdate = onStatusUpdate
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Remember cloud was unreachable/blocked on this network so next batches translate instantaneously without VPN
            cloudAppCheckBlocked.set(true)
            Log.w(TAG, "Cloud Gemini subtitle batch unavailable (${e.message}); switching to fast on-device ML Kit AI", e)
            OnDeviceAiTranslator.translateBatch(
                sourceCues = sourceCues,
                targetLanguage = targetLanguage,
                videoCacheKey = videoCacheKey,
                sourceLanguageHint = sourceLanguageHint,
                onStatusUpdate = onStatusUpdate
            )
        }
    }

    /**
     * Mode 2: Extracts a lightweight audio segment for [chunkStartMs]..[chunkStartMs + chunkDurationMs]
     * from ANY local video format (MP4/MKV/WebM/AVI with AAC/Opus/Vorbis/MP3/AC3/EAC3/FLAC)
     * and generates smart, accurately timed subtitles directly in [targetLanguage].
     */
    suspend fun transcribeVideoAudioChunk(
        context: Context,
        videoUriString: String,
        chunkStartMs: Long,
        chunkDurationMs: Long = AUDIO_CHUNK_DURATION_MS,
        targetLanguage: AiSubtitleLanguage,
        previousContext: List<String> = emptyList(),
        httpHeaders: Map<String, String> = emptyMap()
    ): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            return@withContext Result.failure(
                AppCheckBlockedException("Voice AI requires Firebase setup. Use AI Sub for free on-device subtitles.")
            )
        }
        try {
            val extracted = extractAudioSegmentUniversal(
                context = context,
                videoUri = Uri.parse(videoUriString),
                startMs = chunkStartMs,
                durationMs = chunkDurationMs,
                httpHeaders = httpHeaders
            ) ?: run {
                val liveCaptured = com.example.player.LiveAudioCaptureBuffer.extractCapturedWavSegment(
                    uri = videoUriString,
                    minDurationMs = 3_000L,
                    maxDurationMs = 12_000L
                ) ?: return@withContext Result.failure(
                    AudioCapturePendingException("Voice AI • Listening to audio (${targetLanguage.nativeName})...")
                )
                ExtractedAudioSegment(
                    bytes = wrapPcmAsWav(
                        pcmData = liveCaptured.pcm16Bytes,
                        sampleRate = liveCaptured.sampleRate,
                        channels = 1,
                        bitsPerSample = 16
                    ),
                    mimeType = "audio/wav",
                    actualStartMs = liveCaptured.actualStartMs,
                    actualDurationMs = liveCaptured.actualDurationMs
                )
            }

            if (extracted.bytes.size > MAX_INLINE_AUDIO_BYTES) {
                return@withContext Result.failure(
                    IllegalStateException("Audio clip exceeded size limit for live AI subtitles.")
                )
            }

            val clipLenMs = extracted.actualDurationMs.coerceAtLeast(1_000L)
            val contextBlock = if (previousContext.isNotEmpty()) {
                "Previous subtitle lines for continuity (do NOT repeat them):\n" +
                    previousContext.joinToString("\n") + "\n\n"
            } else {
                ""
            }
            val prompt = """
                ${contextBlock}Listen carefully to this ${(clipLenMs / 1000.0).let { "%.1f".format(it) }}s video audio clip and create smart, synchronized cinema subtitles directly in natural ${targetLanguage.englishName} (${targetLanguage.nativeName}).
                - If the speakers speak another language, translate their speech naturally into smart, conversational ${targetLanguage.nativeName}.
                - startMs and endMs MUST be relative to the start of THIS audio clip (0 to $clipLenMs ms), tightly matching when each sentence is spoken.
                - Break dialogue into crisp, easy-to-read 1-2 line subtitles (2 to 4 seconds each).
                - If there is only silence, background noise, or instrumental music with no spoken words, return an empty cues array [].
            """.trimIndent()

            val response = executeWithAppCheckRecovery {
                model.generateContent(
                    content {
                        inlineData(extracted.bytes, extracted.mimeType)
                        text(prompt)
                    }
                )
            }
            val rawJson = response.text
                ?: return@withContext Result.failure(IllegalStateException("AI returned an empty audio subtitle response."))
            val parsed = parseCuesJson(
                rawJson = rawJson,
                baseOffsetMs = extracted.actualStartMs,
                maxRelativeEndMs = clipLenMs + 1_200L
            ).mapIndexed { idx, cue ->
                val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(cue.cleanText, targetLanguage)
                UniversalSubtitleParser.buildCue(idx, cue.startMs, cue.endMs, polished.ifEmpty { cue.cleanText })
            }
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI audio subtitle transcription timed out", e)
            Result.failure(Exception("AI subtitle transcription timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI audio subtitle transcription failed", e)
            Result.failure(e)
        }
    }

    /**
     * Executes a Gemini model request with automatic App Check token force-refresh recovery.
     * If a cold reCAPTCHA Enterprise client or stale token triggers an App Check 403 error,
     * forces a fresh App Check token and retries once; if attestation still fails, surfaces the
     * exact underlying cause rather than an opaque generic error.
     */
    private suspend fun <T> executeWithAppCheckRecovery(block: suspend () -> T): T {
        return try {
            withTimeout(TIMEOUT_MS) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (firstErr: Exception) {
            val msg = firstErr.message.orEmpty()
            val isAppCheckError = msg.contains("App Check", ignoreCase = true) ||
                msg.contains("attestation", ignoreCase = true) ||
                msg.contains("403", ignoreCase = true)
            if (!isAppCheckError) throw firstErr

            Log.w(TAG, "AI request hit App Check error (${firstErr.message}); forcing fresh token refresh...", firstErr)
            val refreshResult = forceRefreshAppCheckToken()
            if (refreshResult.isSuccess) {
                return try {
                    withTimeout(TIMEOUT_MS) { block() }
                } catch (secondErr: Exception) {
                    val m2 = secondErr.message.orEmpty()
                    if (m2.contains("App Check", ignoreCase = true) ||
                        m2.contains("attestation", ignoreCase = true) ||
                        m2.contains("403", ignoreCase = true)
                    ) {
                        cloudAppCheckBlocked.set(true)
                        throw AppCheckBlockedException(
                            "Cloud Gemini voice AI requires an official Release APK (Firebase App Check blocks sideloaded debug APKs).",
                            secondErr
                        )
                    }
                    throw secondErr
                }
            }
            cloudAppCheckBlocked.set(true)
            val causeMsg = refreshResult.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() }
            throw AppCheckBlockedException(
                if (causeMsg != null) {
                    "App Check verification failed ($causeMsg). Use AI Sub for on-device translation or export Release APK for cloud voice AI."
                } else {
                    "Cloud Gemini voice AI requires an official Release APK (Firebase App Check blocks sideloaded debug APKs)."
                },
                firstErr
            )
        }
    }

    private suspend fun forceRefreshAppCheckToken(): Result<String> {
        return try {
            withTimeout(15_000L) {
                kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                    com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
                        .getAppCheckToken(true)
                        .addOnSuccessListener { result ->
                            if (cont.isActive) {
                                cont.resumeWith(Result.success(Result.success(result.token)))
                            }
                        }
                        .addOnFailureListener { err ->
                            Log.e(TAG, "Force App Check token refresh failed", err)
                            if (cont.isActive) {
                                cont.resumeWith(Result.success(Result.failure(err)))
                            }
                        }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseCuesJson(
        rawJson: String,
        baseOffsetMs: Long,
        maxRelativeEndMs: Long? = null
    ): List<SubtitleCue> {
        val root = JSONObject(rawJson)
        val arr = root.optJSONArray("cues") ?: return emptyList()
        val result = mutableListOf<SubtitleCue>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawText = obj.optString("text", "")
                .replace(Regex("<[^>]+>"), "")
                .replace(Regex("\\{[^}]+\\}"), "")
                .trim()
            if (rawText.isEmpty()) continue
            var start = obj.optLong("startMs", 0L).coerceAtLeast(0L)
            var end = obj.optLong("endMs", start + 2_500L).coerceAtLeast(start + 700L)
            if (maxRelativeEndMs != null) {
                start = start.coerceAtMost((maxRelativeEndMs - 500L).coerceAtLeast(0L))
                end = end.coerceAtMost(maxRelativeEndMs).coerceAtLeast(start + 500L)
            }
            result.add(
                UniversalSubtitleParser.buildCue(
                    index = result.size,
                    startMs = baseOffsetMs + start,
                    endMs = baseOffsetMs + end,
                    cleanText = rawText
                )
            )
        }
        return result.sortedBy { it.startMs }
    }

    /**
     * Extracts a precisely timed audio segment from any local video URI.
     * Uses fast zero-reencode muxing for AAC/Opus/Vorbis/MP3 and automatically falls back to
     * universal MediaCodec PCM -> 16kHz Mono WAV decoding for AC-3, E-AC-3, FLAC, MKV, etc.
     */
    private fun extractAudioSegmentUniversal(
        context: Context,
        videoUri: Uri,
        startMs: Long,
        durationMs: Long,
        httpHeaders: Map<String, String> = emptyMap()
    ): ExtractedAudioSegment? {
        val extractor = MediaExtractor()
        try {
            if (!setExtractorSource(context, extractor, videoUri, httpHeaders)) return null

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return null

            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty().lowercase()
            extractor.selectTrack(audioTrackIndex)

            // Fast Path 1: AAC -> M4A (MPEG-4 container)
            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                tryFastMux(
                    context = context,
                    extractor = extractor,
                    audioFormat = audioFormat,
                    muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                    extension = "m4a",
                    outputMime = "audio/mp4",
                    startMs = startMs,
                    durationMs = durationMs
                )?.let { return it }
            }

            // Fast Path 2: Opus / Vorbis -> WebM container
            if (mime == MediaFormat.MIMETYPE_AUDIO_OPUS || mime == MediaFormat.MIMETYPE_AUDIO_VORBIS) {
                tryFastMux(
                    context = context,
                    extractor = extractor,
                    audioFormat = audioFormat,
                    muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM,
                    extension = "webm",
                    outputMime = "audio/webm",
                    startMs = startMs,
                    durationMs = durationMs
                )?.let { return it }
            }

            // Fast Path 3: Raw MP3 frames -> MP3
            if (mime == MediaFormat.MIMETYPE_AUDIO_MPEG) {
                tryExtractRawMp3(
                    extractor = extractor,
                    startMs = startMs,
                    durationMs = durationMs
                )?.let { return it }
            }

            // Universal Fallback: Decode any supported codec (AC-3, E-AC-3, FLAC, AAC, Opus, etc.)
            // via MediaCodec into compact 16kHz Mono 16-bit WAV (~576KB per 18s clip)
            return decodeAudioChunkToWav(
                extractor = extractor,
                audioFormat = audioFormat,
                mime = mime,
                startMs = startMs,
                durationMs = durationMs
            )
        } catch (e: Exception) {
            Log.e(TAG, "Universal audio extraction failed for $videoUri at ${startMs}ms", e)
            return null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun setExtractorSource(
        context: Context,
        extractor: MediaExtractor,
        uri: Uri,
        httpHeaders: Map<String, String>
    ): Boolean {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "http" || scheme == "https") {
            return try {
                extractor.setDataSource(uri.toString(), if (httpHeaders.isEmpty()) null else httpHeaders)
                true
            } catch (e: Exception) {
                Log.w(TAG, "HTTP MediaExtractor setDataSource failed for $uri: ${e.message}")
                false
            }
        }
        return try {
            extractor.setDataSource(context, uri, null)
            true
        } catch (e: Exception) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    extractor.setDataSource(pfd.fileDescriptor)
                } ?: return false
                true
            } catch (e2: Exception) {
                Log.e(TAG, "MediaExtractor setDataSource failed for $uri", e2)
                false
            }
        }
    }

    private fun tryFastMux(
        context: Context,
        extractor: MediaExtractor,
        audioFormat: MediaFormat,
        muxerFormat: Int,
        extension: String,
        outputMime: String,
        startMs: Long,
        durationMs: Long
    ): ExtractedAudioSegment? {
        val tempFile = File(context.cacheDir, "ms_ai_sub_${System.currentTimeMillis()}_${startMs}.$extension")
        var muxer: MediaMuxer? = null
        return try {
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = (startMs + durationMs) * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            muxer = MediaMuxer(tempFile.absolutePath, muxerFormat)
            val muxTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(256 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            var firstSampleUs = -1L
            var lastSampleUs = -1L
            var sampleCount = 0

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs < 0L) break
                if (sampleTimeUs < startUs - 200_000L) {
                    if (!extractor.advance()) break
                    continue
                }
                if (sampleTimeUs > endUs) break
                if (firstSampleUs < 0L) firstSampleUs = sampleTimeUs
                lastSampleUs = sampleTimeUs

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = (sampleTimeUs - firstSampleUs).coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(muxTrackIndex, buffer, bufferInfo)
                sampleCount++
                if (!extractor.advance()) break
            }

            runCatching { muxer.stop() }
            runCatching { muxer.release() }
            muxer = null

            if (sampleCount == 0 || !tempFile.exists() || tempFile.length() == 0L) return null
            val bytes = tempFile.readBytes()
            val actualStartMs = (firstSampleUs / 1000L).coerceAtLeast(0L)
            val actualDurMs = ((lastSampleUs - firstSampleUs) / 1000L).coerceIn(1_000L, durationMs + 2_000L)
            ExtractedAudioSegment(
                bytes = bytes,
                mimeType = outputMime,
                actualStartMs = actualStartMs,
                actualDurationMs = actualDurMs
            )
        } catch (e: Exception) {
            Log.w(TAG, "Fast mux ($outputMime) failed, will try MediaCodec WAV fallback: ${e.message}")
            null
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    private fun tryExtractRawMp3(
        extractor: MediaExtractor,
        startMs: Long,
        durationMs: Long
    ): ExtractedAudioSegment? {
        return try {
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = (startMs + durationMs) * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val out = ByteArrayOutputStream()
            val buffer = ByteBuffer.allocate(64 * 1024)
            var firstSampleUs = -1L
            var lastSampleUs = -1L
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val pts = extractor.sampleTime
                if (pts < 0L) break
                if (pts < startUs - 200_000L) {
                    if (!extractor.advance()) break
                    continue
                }
                if (pts > endUs) break
                if (firstSampleUs < 0L) firstSampleUs = pts
                lastSampleUs = pts
                val chunk = ByteArray(size)
                buffer.get(chunk)
                out.write(chunk)
                if (!extractor.advance()) break
            }
            if (out.size() == 0 || firstSampleUs < 0L) return null
            ExtractedAudioSegment(
                bytes = out.toByteArray(),
                mimeType = "audio/mp3",
                actualStartMs = (firstSampleUs / 1000L).coerceAtLeast(0L),
                actualDurationMs = ((lastSampleUs - firstSampleUs) / 1000L).coerceIn(1_000L, durationMs + 2_000L)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Raw MP3 extraction failed, will try WAV fallback: ${e.message}")
            null
        }
    }

    private fun decodeAudioChunkToWav(
        extractor: MediaExtractor,
        audioFormat: MediaFormat,
        mime: String,
        startMs: Long,
        durationMs: Long
    ): ExtractedAudioSegment? {
        var decoder: MediaCodec? = null
        return try {
            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = (startMs + durationMs) * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(audioFormat, null, null, 0)
            decoder.start()

            var sampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            val pcmOut = ByteArrayOutputStream(TARGET_WAV_SAMPLE_RATE * 2 * ((durationMs / 1000L).toInt() + 2))
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var firstOutputUs = -1L
            var lastOutputUs = -1L
            var resamplePhase = 0.0

            val deadlineMs = System.currentTimeMillis() + 12_000L // hard safety guard

            while (!outputDone && System.currentTimeMillis() < deadlineMs) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val pts = extractor.sampleTime
                            if (sampleSize < 0 || pts > endUs + 500_000L) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, extractor.sampleFlags)
                                if (!extractor.advance()) {
                                    inputDone = true
                                }
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = decoder.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        val pts = info.presentationTimeUs
                        if (outBuf != null && info.size > 0 && pts >= startUs - 150_000L && pts <= endUs + 200_000L) {
                            if (firstOutputUs < 0L) firstOutputUs = pts
                            lastOutputUs = pts
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            val frames = totalShorts / channelCount
                            val ratio = sampleRate.toDouble() / TARGET_WAV_SAMPLE_RATE.toDouble()

                            var f = 0
                            while (f < frames) {
                                // Downmix multi-channel to mono
                                var sum = 0
                                for (ch in 0 until channelCount) {
                                    sum += shortBuf.get(f * channelCount + ch).toInt()
                                }
                                val monoSample = (sum / channelCount).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                resamplePhase += 1.0
                                if (resamplePhase >= ratio) {
                                    resamplePhase -= ratio
                                    pcmOut.write(monoSample and 0xFF)
                                    pcmOut.write((monoSample ushr 8) and 0xFF)
                                }
                                f++
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 || pts > endUs + 200_000L) {
                            outputDone = true
                        }
                    }
                }
            }

            val pcmBytes = pcmOut.toByteArray()
            if (pcmBytes.isEmpty() || firstOutputUs < 0L) return null
            val wavBytes = wrapPcmAsWav(pcmBytes, sampleRate = TARGET_WAV_SAMPLE_RATE, channels = 1, bitsPerSample = 16)
            val actualStartMs = (firstOutputUs / 1000L).coerceAtLeast(0L)
            val computedDurMs = (pcmBytes.size.toDouble() / (TARGET_WAV_SAMPLE_RATE * 2) * 1000.0).roundToInt().toLong()
            val actualDurMs = maxOf(
                computedDurMs,
                ((lastOutputUs - firstOutputUs) / 1000L)
            ).coerceIn(1_000L, durationMs + 2_000L)

            ExtractedAudioSegment(
                bytes = wavBytes,
                mimeType = "audio/wav",
                actualStartMs = actualStartMs,
                actualDurationMs = actualDurMs
            )
        } catch (e: Exception) {
            Log.e(TAG, "MediaCodec WAV fallback failed for mime=$mime", e)
            null
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
        }
    }

    private fun wrapPcmAsWav(
        pcmData: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val dataSize = pcmData.size
        val chunkSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM fmt chunk size
            putShort(1.toShort()) // AudioFormat = 1 (PCM)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        return ByteArray(header.size + pcmData.size).apply {
            System.arraycopy(header, 0, this, 0, header.size)
            System.arraycopy(pcmData, 0, this, header.size, pcmData.size)
        }
    }
}
