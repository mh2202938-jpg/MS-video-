package com.example.ai

import android.util.Log
import com.example.subtitle.SubtitleCue
import com.example.subtitle.UniversalSubtitleParser
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * High-Speed Google ML Kit On-Device Neural Translation engine for MS Player AI Subtitles.
 *
 * Speed & Reliability:
 * - Zero-wait startup when models are already cached on device (checks RemoteModelManager first).
 * - Uses track metadata hints (ISO-639-1 / ISO-639-2 MKV tags) + Unicode script & English heuristics
 *   to eliminate slow or wrong LanguageID misdetections (never triggers surprise 30MB downloads).
 * - Translates cues in 8-way parallel waves with per-line fault isolation so 1 unusual cue
 *   never breaks or stalls an entire batch.
 * - Paired with [BanglaSubtitlePolisher] for crisp, smart, natural conversational Bangla subtitles.
 */
object OnDeviceAiTranslator {

    private const val TAG = "OnDeviceAiTranslator"
    private const val MODEL_CHECK_TIMEOUT_MS = 2_000L
    private const val MODEL_DOWNLOAD_TIMEOUT_MS = 45_000L
    private const val TRANSLATE_LINE_TIMEOUT_MS = 4_500L
    private const val LANG_ID_TIMEOUT_MS = 1_500L
    private const val MAX_CACHE_ENTRIES = 6_000
    private const val PARALLEL_WAVE_SIZE = 8

    private val translators = ConcurrentHashMap<String, Translator>()
    private val readyPairs = ConcurrentHashMap<String, Boolean>()
    private val sourceLangByVideoKey = ConcurrentHashMap<String, String>()
    private val lineTranslationCache = ConcurrentHashMap<String, String>()

    private val COMMON_ENGLISH_WORDS = setOf(
        "the", "you", "is", "are", "to", "and", "that", "have", "for", "not", "with",
        "this", "what", "don't", "i'm", "it's", "we", "they", "he", "she", "can", "will",
        "just", "know", "here", "there", "was", "were", "but", "from", "your", "my",
        "no", "yes", "okay", "ok", "hey", "come", "going", "want", "think", "right",
        "about", "would", "could", "should", "where", "when", "why", "who", "how",
        "please", "thank", "thanks", "sorry", "hello", "good", "time", "look", "need"
    )

    private val ISO_TO_MLKIT: Map<String, String> = mapOf(
        "en" to TranslateLanguage.ENGLISH, "eng" to TranslateLanguage.ENGLISH, "english" to TranslateLanguage.ENGLISH,
        "bn" to TranslateLanguage.BENGALI, "ben" to TranslateLanguage.BENGALI, "bangla" to TranslateLanguage.BENGALI, "bengali" to TranslateLanguage.BENGALI,
        "hi" to TranslateLanguage.HINDI, "hin" to TranslateLanguage.HINDI, "hindi" to TranslateLanguage.HINDI,
        "ur" to TranslateLanguage.URDU, "urd" to TranslateLanguage.URDU, "urdu" to TranslateLanguage.URDU,
        "ar" to TranslateLanguage.ARABIC, "ara" to TranslateLanguage.ARABIC, "arabic" to TranslateLanguage.ARABIC,
        "es" to TranslateLanguage.SPANISH, "spa" to TranslateLanguage.SPANISH, "spanish" to TranslateLanguage.SPANISH,
        "fr" to TranslateLanguage.FRENCH, "fre" to TranslateLanguage.FRENCH, "fra" to TranslateLanguage.FRENCH, "french" to TranslateLanguage.FRENCH,
        "pt" to TranslateLanguage.PORTUGUESE, "por" to TranslateLanguage.PORTUGUESE, "portuguese" to TranslateLanguage.PORTUGUESE,
        "ru" to TranslateLanguage.RUSSIAN, "rus" to TranslateLanguage.RUSSIAN, "russian" to TranslateLanguage.RUSSIAN,
        "zh" to TranslateLanguage.CHINESE, "chi" to TranslateLanguage.CHINESE, "zho" to TranslateLanguage.CHINESE, "chinese" to TranslateLanguage.CHINESE, "mandarin" to TranslateLanguage.CHINESE,
        "ja" to TranslateLanguage.JAPANESE, "jpn" to TranslateLanguage.JAPANESE, "japanese" to TranslateLanguage.JAPANESE,
        "ko" to TranslateLanguage.KOREAN, "kor" to TranslateLanguage.KOREAN, "korean" to TranslateLanguage.KOREAN,
        "tr" to TranslateLanguage.TURKISH, "tur" to TranslateLanguage.TURKISH, "turkish" to TranslateLanguage.TURKISH,
        "id" to TranslateLanguage.INDONESIAN, "ind" to TranslateLanguage.INDONESIAN, "indonesian" to TranslateLanguage.INDONESIAN,
        "ms" to TranslateLanguage.MALAY, "may" to TranslateLanguage.MALAY, "msa" to TranslateLanguage.MALAY, "malay" to TranslateLanguage.MALAY,
        "th" to TranslateLanguage.THAI, "tha" to TranslateLanguage.THAI, "thai" to TranslateLanguage.THAI,
        "vi" to TranslateLanguage.VIETNAMESE, "vie" to TranslateLanguage.VIETNAMESE, "vietnamese" to TranslateLanguage.VIETNAMESE,
        "de" to TranslateLanguage.GERMAN, "ger" to TranslateLanguage.GERMAN, "deu" to TranslateLanguage.GERMAN, "german" to TranslateLanguage.GERMAN,
        "it" to TranslateLanguage.ITALIAN, "ita" to TranslateLanguage.ITALIAN, "italian" to TranslateLanguage.ITALIAN,
        "fa" to TranslateLanguage.PERSIAN, "per" to TranslateLanguage.PERSIAN, "fas" to TranslateLanguage.PERSIAN, "persian" to TranslateLanguage.PERSIAN, "farsi" to TranslateLanguage.PERSIAN,
        "ta" to TranslateLanguage.TAMIL, "tam" to TranslateLanguage.TAMIL, "tamil" to TranslateLanguage.TAMIL,
        "te" to TranslateLanguage.TELUGU, "tel" to TranslateLanguage.TELUGU, "telugu" to TranslateLanguage.TELUGU,
        "mr" to TranslateLanguage.MARATHI, "mar" to TranslateLanguage.MARATHI, "marathi" to TranslateLanguage.MARATHI,
        "gu" to TranslateLanguage.GUJARATI, "guj" to TranslateLanguage.GUJARATI, "gujarati" to TranslateLanguage.GUJARATI,
        "kn" to TranslateLanguage.KANNADA, "kan" to TranslateLanguage.KANNADA, "kannada" to TranslateLanguage.KANNADA,
        "tl" to TranslateLanguage.TAGALOG, "tgl" to TranslateLanguage.TAGALOG, "fil" to TranslateLanguage.TAGALOG, "tagalog" to TranslateLanguage.TAGALOG,
        "pl" to TranslateLanguage.POLISH, "pol" to TranslateLanguage.POLISH, "polish" to TranslateLanguage.POLISH,
        "nl" to TranslateLanguage.DUTCH, "dut" to TranslateLanguage.DUTCH, "nld" to TranslateLanguage.DUTCH, "dutch" to TranslateLanguage.DUTCH,
        "uk" to TranslateLanguage.UKRAINIAN, "ukr" to TranslateLanguage.UKRAINIAN, "ukrainian" to TranslateLanguage.UKRAINIAN,
        "el" to TranslateLanguage.GREEK, "gre" to TranslateLanguage.GREEK, "ell" to TranslateLanguage.GREEK, "greek" to TranslateLanguage.GREEK,
        "he" to TranslateLanguage.HEBREW, "heb" to TranslateLanguage.HEBREW, "iw" to TranslateLanguage.HEBREW, "hebrew" to TranslateLanguage.HEBREW,
        "sw" to TranslateLanguage.SWAHILI, "swa" to TranslateLanguage.SWAHILI,
        "cs" to TranslateLanguage.CZECH, "cze" to TranslateLanguage.CZECH, "ces" to TranslateLanguage.CZECH,
        "sv" to TranslateLanguage.SWEDISH, "swe" to TranslateLanguage.SWEDISH,
        "ro" to TranslateLanguage.ROMANIAN, "rum" to TranslateLanguage.ROMANIAN, "ron" to TranslateLanguage.ROMANIAN,
        "hu" to TranslateLanguage.HUNGARIAN, "hun" to TranslateLanguage.HUNGARIAN,
        "fi" to TranslateLanguage.FINNISH, "fin" to TranslateLanguage.FINNISH,
        "da" to TranslateLanguage.DANISH, "dan" to TranslateLanguage.DANISH,
        "no" to TranslateLanguage.NORWEGIAN, "nor" to TranslateLanguage.NORWEGIAN, "nb" to TranslateLanguage.NORWEGIAN,
        "hr" to TranslateLanguage.CROATIAN, "hrv" to TranslateLanguage.CROATIAN,
        "bg" to TranslateLanguage.BULGARIAN, "bul" to TranslateLanguage.BULGARIAN,
        "sk" to TranslateLanguage.SLOVAK, "slo" to TranslateLanguage.SLOVAK, "slk" to TranslateLanguage.SLOVAK,
        "sl" to TranslateLanguage.SLOVENIAN, "slv" to TranslateLanguage.SLOVENIAN,
        "lt" to TranslateLanguage.LITHUANIAN, "lit" to TranslateLanguage.LITHUANIAN,
        "lv" to TranslateLanguage.LATVIAN, "lav" to TranslateLanguage.LATVIAN,
        "et" to TranslateLanguage.ESTONIAN, "est" to TranslateLanguage.ESTONIAN,
        "sq" to TranslateLanguage.ALBANIAN, "alb" to TranslateLanguage.ALBANIAN, "sqi" to TranslateLanguage.ALBANIAN,
        "ka" to TranslateLanguage.GEORGIAN, "geo" to TranslateLanguage.GEORGIAN, "kat" to TranslateLanguage.GEORGIAN,
        "mk" to TranslateLanguage.MACEDONIAN, "mac" to TranslateLanguage.MACEDONIAN, "mkd" to TranslateLanguage.MACEDONIAN,
        "cy" to TranslateLanguage.WELSH, "wel" to TranslateLanguage.WELSH, "cym" to TranslateLanguage.WELSH,
        "ga" to TranslateLanguage.IRISH, "gle" to TranslateLanguage.IRISH,
        "is" to TranslateLanguage.ICELANDIC, "ice" to TranslateLanguage.ICELANDIC, "isl" to TranslateLanguage.ICELANDIC,
        "ca" to TranslateLanguage.CATALAN, "cat" to TranslateLanguage.CATALAN,
        "gl" to TranslateLanguage.GALICIAN, "glg" to TranslateLanguage.GALICIAN,
        "eo" to TranslateLanguage.ESPERANTO, "epo" to TranslateLanguage.ESPERANTO,
        "af" to TranslateLanguage.AFRIKAANS, "afr" to TranslateLanguage.AFRIKAANS,
        "be" to TranslateLanguage.BELARUSIAN, "bel" to TranslateLanguage.BELARUSIAN,
        "ht" to TranslateLanguage.HAITIAN_CREOLE, "hat" to TranslateLanguage.HAITIAN_CREOLE,
        "mt" to TranslateLanguage.MALTESE, "mlt" to TranslateLanguage.MALTESE
    )

    fun clearVideoLanguageCache(videoKeyPrefix: String?) {
        if (videoKeyPrefix.isNullOrBlank()) return
        val keysToRemove = sourceLangByVideoKey.keys.filter { it == videoKeyPrefix || it.startsWith("$videoKeyPrefix|") }
        keysToRemove.forEach { sourceLangByVideoKey.remove(it) }
    }

    /**
     * Silently pre-warms the ML Kit translator client for English -> [targetLanguage] if the
     * offline pack is ALREADY downloaded on the device (zero network traffic, zero delay on toggle).
     */
    suspend fun prewarmIfDownloaded(targetLanguage: AiSubtitleLanguage) = withContext(Dispatchers.IO) {
        val sourceCode = TranslateLanguage.ENGLISH
        val targetCode = toMlKitLanguageCode(targetLanguage)
        if (sourceCode == targetCode) return@withContext
        val pairKey = "$sourceCode->$targetCode"
        if (readyPairs[pairKey] == true) return@withContext
        if (areModelsAlreadyDownloaded(sourceCode, targetCode)) {
            translators.getOrPut(pairKey) {
                Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(sourceCode)
                        .setTargetLanguage(targetCode)
                        .build()
                )
            }
            readyPairs[pairKey] = true
        }
    }

    /**
     * Normalizes ISO-639-1 (e.g. "en", "en-US"), ISO-639-2/B/T MKV tags (e.g. "eng", "jpn", "kor", "ben"),
     * or track label keywords (e.g. "English [CC]") into an official ML Kit [TranslateLanguage] code.
     */
    internal fun normalizeIsoLanguageHint(rawHint: String?): String? {
        val cleaned = rawHint?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (cleaned == "und" || cleaned == "unknown" || cleaned == "none") return null

        // Direct match (e.g. "en", "eng", "jpn", "english")
        ISO_TO_MLKIT[cleaned]?.let { return it }

        // BCP-47 primary subtag (e.g. "en-US", "zh_Hans", "pt-BR")
        val primary = cleaned.substringBefore('-').substringBefore('_').substringBefore(' ')
        ISO_TO_MLKIT[primary]?.let { return it }

        // Token search inside track labels like "Track 1 - English (SDH)" or "Japanese [Forced]"
        val tokens = cleaned.split(Regex("[^a-z]+")).filter { it.length >= 2 }
        for (token in tokens) {
            if (token in setOf("track", "sub", "subtitle", "sdh", "cc", "forced", "full", "default", "srt", "ass", "vtt")) continue
            ISO_TO_MLKIT[token]?.let { return it }
        }
        return null
    }

    /**
     * Fast heuristic for Latin-script English subtitles so short dialogue lines never get
     * misclassified by ML Kit LanguageID as Danish/Dutch/German (which triggers surprise 30MB downloads).
     */
    internal fun isLikelyEnglishLatinSample(sample: String): Boolean {
        if (sample.isBlank()) return false
        var nonAsciiLetters = 0
        var latinLetters = 0
        for (ch in sample) {
            when {
                ch in 'a'..'z' || ch in 'A'..'Z' -> latinLetters++
                ch.isLetter() -> nonAsciiLetters++
            }
        }
        if (latinLetters < 4 || nonAsciiLetters > latinLetters / 8) return false

        val words = sample.lowercase()
            .split(Regex("[^a-z']+"))
            .filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val englishHits = words.count { it in COMMON_ENGLISH_WORDS }
        return englishHits >= 2 || (words.size <= 4 && englishHits >= 1)
    }

    private val languageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.45f)
                .build()
        )
    }

    /**
     * Maps all 59 [AiSubtitleLanguage] entries to official ML Kit [TranslateLanguage] codes.
     */
    fun toMlKitLanguageCode(language: AiSubtitleLanguage): String = when (language) {
        AiSubtitleLanguage.BENGALI -> TranslateLanguage.BENGALI
        AiSubtitleLanguage.ENGLISH -> TranslateLanguage.ENGLISH
        AiSubtitleLanguage.HINDI -> TranslateLanguage.HINDI
        AiSubtitleLanguage.URDU -> TranslateLanguage.URDU
        AiSubtitleLanguage.ARABIC -> TranslateLanguage.ARABIC
        AiSubtitleLanguage.SPANISH -> TranslateLanguage.SPANISH
        AiSubtitleLanguage.FRENCH -> TranslateLanguage.FRENCH
        AiSubtitleLanguage.PORTUGUESE -> TranslateLanguage.PORTUGUESE
        AiSubtitleLanguage.RUSSIAN -> TranslateLanguage.RUSSIAN
        AiSubtitleLanguage.MANDARIN -> TranslateLanguage.CHINESE
        AiSubtitleLanguage.JAPANESE -> TranslateLanguage.JAPANESE
        AiSubtitleLanguage.KOREAN -> TranslateLanguage.KOREAN
        AiSubtitleLanguage.TURKISH -> TranslateLanguage.TURKISH
        AiSubtitleLanguage.INDONESIAN -> TranslateLanguage.INDONESIAN
        AiSubtitleLanguage.MALAY -> TranslateLanguage.MALAY
        AiSubtitleLanguage.THAI -> TranslateLanguage.THAI
        AiSubtitleLanguage.VIETNAMESE -> TranslateLanguage.VIETNAMESE
        AiSubtitleLanguage.GERMAN -> TranslateLanguage.GERMAN
        AiSubtitleLanguage.ITALIAN -> TranslateLanguage.ITALIAN
        AiSubtitleLanguage.PERSIAN -> TranslateLanguage.PERSIAN
        AiSubtitleLanguage.TAMIL -> TranslateLanguage.TAMIL
        AiSubtitleLanguage.TELUGU -> TranslateLanguage.TELUGU
        AiSubtitleLanguage.MARATHI -> TranslateLanguage.MARATHI
        AiSubtitleLanguage.GUJARATI -> TranslateLanguage.GUJARATI
        AiSubtitleLanguage.KANNADA -> TranslateLanguage.KANNADA
        AiSubtitleLanguage.TAGALOG -> TranslateLanguage.TAGALOG
        AiSubtitleLanguage.POLISH -> TranslateLanguage.POLISH
        AiSubtitleLanguage.DUTCH -> TranslateLanguage.DUTCH
        AiSubtitleLanguage.UKRAINIAN -> TranslateLanguage.UKRAINIAN
        AiSubtitleLanguage.GREEK -> TranslateLanguage.GREEK
        AiSubtitleLanguage.HEBREW -> TranslateLanguage.HEBREW
        AiSubtitleLanguage.SWAHILI -> TranslateLanguage.SWAHILI
        AiSubtitleLanguage.CZECH -> TranslateLanguage.CZECH
        AiSubtitleLanguage.SWEDISH -> TranslateLanguage.SWEDISH
        AiSubtitleLanguage.ROMANIAN -> TranslateLanguage.ROMANIAN
        AiSubtitleLanguage.HUNGARIAN -> TranslateLanguage.HUNGARIAN
        AiSubtitleLanguage.FINNISH -> TranslateLanguage.FINNISH
        AiSubtitleLanguage.DANISH -> TranslateLanguage.DANISH
        AiSubtitleLanguage.NORWEGIAN -> TranslateLanguage.NORWEGIAN
        AiSubtitleLanguage.CROATIAN -> TranslateLanguage.CROATIAN
        AiSubtitleLanguage.BULGARIAN -> TranslateLanguage.BULGARIAN
        AiSubtitleLanguage.SLOVAK -> TranslateLanguage.SLOVAK
        AiSubtitleLanguage.SLOVENIAN -> TranslateLanguage.SLOVENIAN
        AiSubtitleLanguage.LITHUANIAN -> TranslateLanguage.LITHUANIAN
        AiSubtitleLanguage.LATVIAN -> TranslateLanguage.LATVIAN
        AiSubtitleLanguage.ESTONIAN -> TranslateLanguage.ESTONIAN
        AiSubtitleLanguage.ALBANIAN -> TranslateLanguage.ALBANIAN
        AiSubtitleLanguage.GEORGIAN -> TranslateLanguage.GEORGIAN
        AiSubtitleLanguage.MACEDONIAN -> TranslateLanguage.MACEDONIAN
        AiSubtitleLanguage.WELSH -> TranslateLanguage.WELSH
        AiSubtitleLanguage.IRISH -> TranslateLanguage.IRISH
        AiSubtitleLanguage.ICELANDIC -> TranslateLanguage.ICELANDIC
        AiSubtitleLanguage.CATALAN -> TranslateLanguage.CATALAN
        AiSubtitleLanguage.GALICIAN -> TranslateLanguage.GALICIAN
        AiSubtitleLanguage.ESPERANTO -> TranslateLanguage.ESPERANTO
        AiSubtitleLanguage.AFRIKAANS -> TranslateLanguage.AFRIKAANS
        AiSubtitleLanguage.BELARUSIAN -> TranslateLanguage.BELARUSIAN
        AiSubtitleLanguage.HAITIAN_CREOLE -> TranslateLanguage.HAITIAN_CREOLE
        AiSubtitleLanguage.MALTESE -> TranslateLanguage.MALTESE
    }

    suspend fun translateBatch(
        sourceCues: List<SubtitleCue>,
        targetLanguage: AiSubtitleLanguage,
        videoCacheKey: String? = null,
        sourceLanguageHint: String? = null,
        onStatusUpdate: ((String) -> Unit)? = null
    ): Result<List<SubtitleCue>> = withContext(Dispatchers.IO) {
        if (sourceCues.isEmpty()) return@withContext Result.success(emptyList())
        try {
            val targetCode = toMlKitLanguageCode(targetLanguage)
            val sourceCode = resolveSourceLanguageFast(sourceCues, videoCacheKey, sourceLanguageHint)

            // If subtitle is already in the target language, polish & return instantaneously
            if (sourceCode == targetCode) {
                return@withContext Result.success(
                    sourceCues.mapIndexed { idx, cue ->
                        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
                            translated = cue.cleanText,
                            targetLanguage = targetLanguage,
                            originalSource = cue.cleanText
                        )
                        UniversalSubtitleParser.buildCue(
                            index = idx,
                            startMs = cue.startMs,
                            endMs = cue.endMs,
                            cleanText = polished.ifEmpty { cue.cleanText }
                        )
                    }
                )
            }

            val pairKey = "$sourceCode->$targetCode"
            val translator = translators.getOrPut(pairKey) {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(sourceCode)
                    .setTargetLanguage(targetCode)
                    .build()
                Translation.getClient(options)
            }

            if (readyPairs[pairKey] != true) {
                // Fast 0ms check: if both models are already cached on device, skip download completely!
                if (areModelsAlreadyDownloaded(sourceCode, targetCode)) {
                    readyPairs[pairKey] = true
                } else {
                    onStatusUpdate?.invoke("Downloading ${targetLanguage.nativeName} pack (one-time ~30MB)...")
                    val conditions = DownloadConditions.Builder().build()
                    downloadWithRetry(translator, conditions)
                    readyPairs[pairKey] = true
                }
            }

            // Translate in 8-way parallel waves with per-line fault isolation so 1 slow line never kills the batch
            val translated = ArrayList<SubtitleCue>(sourceCues.size)
            val indexedCues = sourceCues.withIndex().toList()
            for (wave in indexedCues.chunked(PARALLEL_WAVE_SIZE)) {
                val waveResults = coroutineScope {
                    wave.map { (idx, cue) ->
                        async(Dispatchers.IO) {
                            val smartOutput = try {
                                translateCueTextSmartly(
                                    rawText = cue.cleanText,
                                    translator = translator,
                                    sourceCode = sourceCode,
                                    targetLanguage = targetLanguage
                                )
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                Log.w(TAG, "Per-line AI Sub fallback for cue #$idx: ${e.message}")
                                cue.cleanText
                            }
                            if (smartOutput.isEmpty()) {
                                null
                            } else {
                                UniversalSubtitleParser.buildCue(
                                    index = idx,
                                    startMs = cue.startMs,
                                    endMs = cue.endMs,
                                    cleanText = smartOutput
                                )
                            }
                        }
                    }.awaitAll()
                }
                for (built in waveResults) {
                    if (built != null) translated.add(built)
                }
            }
            Result.success(translated)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "On-device ML Kit subtitle translation failed", e)
            Result.failure(
                IllegalStateException(
                    "Need internet once to download ${targetLanguage.nativeName} offline pack (~30MB), then it works 100% offline.",
                    e
                )
            )
        }
    }

    private suspend fun areModelsAlreadyDownloaded(sourceCode: String, targetCode: String): Boolean {
        return try {
            withTimeout(MODEL_CHECK_TIMEOUT_MS) {
                val manager = RemoteModelManager.getInstance()
                val srcModel = TranslateRemoteModel.Builder(sourceCode).build()
                val tgtModel = TranslateRemoteModel.Builder(targetCode).build()
                val srcReady = sourceCode == TranslateLanguage.ENGLISH || manager.isModelDownloaded(srcModel).awaitTask()
                val tgtReady = targetCode == TranslateLanguage.ENGLISH || manager.isModelDownloaded(tgtModel).awaitTask()
                srcReady && tgtReady
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun translateCueTextSmartly(
        rawText: String,
        translator: Translator,
        sourceCode: String,
        targetLanguage: AiSubtitleLanguage
    ): String {
        val rawLines = rawText.replace("\\N", "\n").replace("\\n", "\n").split('\n')
        val isMultiSpeaker = rawLines.size >= 2 && rawLines.count { it.trim().startsWith("-") } >= 2
        if (isMultiSpeaker) {
            val outLines = rawLines.mapNotNull { line ->
                val cleanedLine = line.trim().removePrefix("-").trim()
                if (cleanedLine.isEmpty()) return@mapNotNull null
                val translatedLine = translateSingleLineSmartly(cleanedLine, translator, sourceCode, targetLanguage)
                if (translatedLine.isEmpty()) null else "- $translatedLine"
            }
            if (outLines.isNotEmpty()) return outLines.joinToString("\n")
        }
        return translateSingleLineSmartly(rawText, translator, sourceCode, targetLanguage)
    }

    private suspend fun translateSingleLineSmartly(
        rawLine: String,
        translator: Translator,
        sourceCode: String,
        targetLanguage: AiSubtitleLanguage
    ): String {
        if (targetLanguage == AiSubtitleLanguage.BENGALI) {
            BanglaSubtitlePolisher.tryDirectSmartBangla(rawLine)?.let { return it }
        }
        val preparedInput = BanglaSubtitlePolisher.prepareSourceForTranslation(rawLine)
        if (preparedInput.isEmpty()) return ""
        if (targetLanguage == AiSubtitleLanguage.BENGALI) {
            BanglaSubtitlePolisher.tryDirectSmartBangla(preparedInput)?.let { return it }
        }

        val cacheKey = "$sourceCode:${targetLanguage.code}:$preparedInput"
        lineTranslationCache[cacheKey]?.let { return it }

        val rawOutput = try {
            withTimeout(TRANSLATE_LINE_TIMEOUT_MS) {
                translator.translate(preparedInput).awaitTask()
            }.trim().ifEmpty { preparedInput }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Single cue translation timeout/fallback: ${e.message}")
            return preparedInput
        }

        val polished = BanglaSubtitlePolisher.polishTranslatedSubtitle(
            translated = rawOutput,
            targetLanguage = targetLanguage,
            originalSource = rawLine
        ).ifEmpty { rawOutput }

        if (lineTranslationCache.size >= MAX_CACHE_ENTRIES) {
            lineTranslationCache.clear()
        }
        lineTranslationCache[cacheKey] = polished
        return polished
    }

    private suspend fun downloadWithRetry(
        translator: Translator,
        conditions: DownloadConditions
    ) {
        var lastError: Throwable? = null
        for (attempt in 1..2) {
            try {
                withTimeout(MODEL_DOWNLOAD_TIMEOUT_MS) {
                    translator.downloadModelIfNeeded(conditions).awaitTask()
                }
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "ML Kit model download attempt #$attempt failed: ${e.message}")
                if (attempt < 2) delay(600L)
            }
        }
        throw lastError ?: IllegalStateException("Could not download on-device language model.")
    }

    private suspend fun resolveSourceLanguageFast(
        cues: List<SubtitleCue>,
        videoCacheKey: String?,
        sourceLanguageHint: String?
    ): String {
        if (!videoCacheKey.isNullOrBlank()) {
            sourceLangByVideoKey[videoCacheKey]?.let { return it }
        }
        val detected = detectSourceLanguage(cues, sourceLanguageHint)
        if (!videoCacheKey.isNullOrBlank()) {
            if (sourceLangByVideoKey.size > 64) sourceLangByVideoKey.clear()
            sourceLangByVideoKey[videoCacheKey] = detected
        }
        return detected
    }

    private suspend fun detectSourceLanguage(
        cues: List<SubtitleCue>,
        sourceLanguageHint: String?
    ): String {
        val sample = cues.asSequence()
            .map { BanglaSubtitlePolisher.prepareSourceForTranslation(it.cleanText) }
            .filter { it.length >= 4 && !it.startsWith("[") && !it.startsWith("(") }
            .take(16)
            .joinToString(" ")
            .take(480)
            .ifBlank {
                cues.asSequence()
                    .map { BanglaSubtitlePolisher.prepareSourceForTranslation(it.cleanText) }
                    .filter { it.length >= 2 }
                    .take(8)
                    .joinToString(" ")
                    .take(360)
            }

        // 1. Instant 0ms Unicode script detection (Japanese, Korean, Bengali, Hindi, Arabic, Chinese, Russian, Thai, etc.)
        val scriptGuess = if (sample.isNotBlank()) detectScriptLanguageFallback(sample) else null
        if (scriptGuess != null) return scriptGuess

        // 2. Instant 0ms track metadata language hint (e.g. "eng", "en", "es", "fr", "de", "tr", "id")
        val hintCode = normalizeIsoLanguageHint(sourceLanguageHint)
        if (hintCode != null) return hintCode

        if (sample.isBlank()) return TranslateLanguage.ENGLISH

        // 3. Instant 0ms English heuristic so Latin English dialogue NEVER triggers a random 30MB Danish/Dutch download
        if (isLikelyEnglishLatinSample(sample)) {
            return TranslateLanguage.ENGLISH
        }

        // 4. Fallback to ML Kit LanguageID with tight 1.5s timeout
        return try {
            val tag = withTimeout(LANG_ID_TIMEOUT_MS) {
                languageIdentifier.identifyLanguage(sample).awaitTask()
            }
            if (tag == "und" || tag.isBlank()) {
                TranslateLanguage.ENGLISH
            } else {
                TranslateLanguage.fromLanguageTag(tag) ?: TranslateLanguage.ENGLISH
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Source language detection fallback: ${e.message}")
            TranslateLanguage.ENGLISH
        }
    }

    /**
     * Fast Unicode script detector fallback when ML Kit LanguageID returns "und"
     * (e.g., short 1-2 word cues in Bengali, Hindi, Japanese, Korean, Chinese, Arabic, Thai, etc.).
     */
    internal fun detectScriptLanguageFallback(sample: String): String? {
        var bengali = 0
        var devanagari = 0
        var arabic = 0
        var urduSpecific = 0
        var persianSpecific = 0
        var kana = 0
        var hangul = 0
        var cjk = 0
        var cyrillic = 0
        var thai = 0
        var tamil = 0
        var telugu = 0
        var gujarati = 0
        var kannada = 0
        var greek = 0
        var hebrew = 0
        var georgian = 0

        for (ch in sample) {
            when (ch) {
                in '\u0980'..'\u09FF' -> bengali++
                in '\u0900'..'\u097F' -> devanagari++
                in '\u0600'..'\u06FF' -> {
                    arabic++
                    if (ch in "ٹڈڑںےھ") urduSpecific++
                    if (ch in "پچژگی") persianSpecific++
                }
                in '\u3040'..'\u30FF' -> kana++
                in '\uAC00'..'\uD7AF' -> hangul++
                in '\u4E00'..'\u9FFF' -> cjk++
                in '\u0400'..'\u04FF' -> cyrillic++
                in '\u0E00'..'\u0E7F' -> thai++
                in '\u0B80'..'\u0BFF' -> tamil++
                in '\u0C00'..'\u0C7F' -> telugu++
                in '\u0A80'..'\u0AFF' -> gujarati++
                in '\u0C80'..'\u0CFF' -> kannada++
                in '\u0370'..'\u03FF' -> greek++
                in '\u0590'..'\u05FF' -> hebrew++
                in '\u10A0'..'\u10FF' -> georgian++
            }
        }

        if (kana > 0) return TranslateLanguage.JAPANESE
        if (hangul >= 2) return TranslateLanguage.KOREAN
        val counts = listOf(
            bengali to TranslateLanguage.BENGALI,
            devanagari to TranslateLanguage.HINDI,
            arabic to when {
                urduSpecific > 0 -> TranslateLanguage.URDU
                persianSpecific > 0 -> TranslateLanguage.PERSIAN
                else -> TranslateLanguage.ARABIC
            },
            cjk to TranslateLanguage.CHINESE,
            cyrillic to TranslateLanguage.RUSSIAN,
            thai to TranslateLanguage.THAI,
            tamil to TranslateLanguage.TAMIL,
            telugu to TranslateLanguage.TELUGU,
            gujarati to TranslateLanguage.GUJARATI,
            kannada to TranslateLanguage.KANNADA,
            greek to TranslateLanguage.GREEK,
            hebrew to TranslateLanguage.HEBREW,
            georgian to TranslateLanguage.GEORGIAN
        )
        val best = counts.maxByOrNull { it.first } ?: return null
        return if (best.first >= 2) best.second else null
    }

    /**
     * Translates a short UI text (e.g. Break Reminder advice) from English into [targetLangCode]
     * using ML Kit if the model is already cached or downloads quickly; returns null cleanly on timeout/offline.
     */
    suspend fun translateTextIfReadyOrFast(
        text: String,
        targetLangCode: String
    ): String? = withContext(Dispatchers.Default) {
        val clean = text.trim()
        if (clean.isBlank()) return@withContext null
        val targetMlKit = ISO_TO_MLKIT[targetLangCode.trim().lowercase()] ?: return@withContext null
        if (targetMlKit == TranslateLanguage.ENGLISH) return@withContext clean

        val cacheKey = "en->$targetMlKit::$clean"
        lineTranslationCache[cacheKey]?.let { return@withContext it }

        runCatching {
            val pairKey = "${TranslateLanguage.ENGLISH}->$targetMlKit"
            val translator = translators.getOrPut(pairKey) {
                Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(TranslateLanguage.ENGLISH)
                        .setTargetLanguage(targetMlKit)
                        .build()
                )
            }
            if (readyPairs[pairKey] != true) {
                val manager = RemoteModelManager.getInstance()
                val alreadyDownloaded = withTimeout(MODEL_CHECK_TIMEOUT_MS) {
                    manager.isModelDownloaded(TranslateRemoteModel.Builder(targetMlKit).build()).awaitTask()
                }
                if (!alreadyDownloaded) {
                    withTimeout(4_000L) {
                        translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitTask()
                    }
                }
                readyPairs[pairKey] = true
            }
            val result = withTimeout(2_500L) {
                translator.translate(clean).awaitTask()
            }.trim()
            if (result.isNotBlank()) {
                lineTranslationCache[cacheKey] = result
                result
            } else null
        }.getOrNull()
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { value ->
            if (cont.isActive) cont.resume(value)
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWithException(err)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
