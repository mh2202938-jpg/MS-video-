package com.example.subtitle

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class AudioSyncStatus {
    data object Idle : AudioSyncStatus()
    data class Listening(val languageName: String, val offlinePreferred: Boolean) : AudioSyncStatus()
    data class PartialText(val text: String) : AudioSyncStatus()
    data class Matched(val match: AudioMatchResult) : AudioSyncStatus()
    data class NoMatch(val recognizedText: String) : AudioSyncStatus()
    data class Error(val message: String) : AudioSyncStatus()
    data object Unavailable : AudioSyncStatus()
}

/**
 * Real Android SpeechRecognizer wrapper for optional AI Audio-to-Subtitle Matching.
 *
 * - Checks real device SpeechRecognizer availability honestly (never simulates or fakes results).
 * - Captures exact ExoPlayer playback timestamp when spoken audio begins.
 * - Supports Online recognition and Offline recognition fallback (EXTRA_PREFER_OFFLINE).
 * - Extensible to any BCP-47 language (Bengali, English, Hindi, Japanese, Korean, Arabic, etc.).
 */
class SpeechSyncRecognizer(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private val _status = MutableStateFlow<AudioSyncStatus>(AudioSyncStatus.Idle)
    val status: StateFlow<AudioSyncStatus> = _status.asStateFlow()

    fun isAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
    }

    fun startListening(
        language: SpeechSyncLanguage,
        preferOffline: Boolean,
        cues: List<SubtitleCue>,
        currentOffsetMs: Long,
        playbackTimestampProvider: () -> Long,
        onMatchFound: (AudioMatchResult) -> Unit
    ) {
        if (!isAvailable()) {
            _status.value = AudioSyncStatus.Unavailable
            return
        }

        stopAndRelease()

        val speechRecognizer = runCatching {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        }.getOrNull()

        if (speechRecognizer == null) {
            _status.value = AudioSyncStatus.Unavailable
            return
        }

        recognizer = speechRecognizer
        var speechStartPlaybackMs = playbackTimestampProvider()
        var didRecordSpeechStart = false

        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                speechStartPlaybackMs = playbackTimestampProvider()
                _status.value = AudioSyncStatus.Listening(language.displayName, preferOffline)
            }

            override fun onBeginningOfSpeech() {
                if (!didRecordSpeechStart) {
                    didRecordSpeechStart = true
                    speechStartPlaybackMs = playbackTimestampProvider()
                }
            }

            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio capture error. Please try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for Audio Match."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network unavailable for online speech recognition. Try Offline mode or Tap-to-Sync."
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No clear spoken words detected. Keep volume up or use Tap-to-Sync."
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Speech model for ${language.displayName} is not installed on this device."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again in a moment."
                    else -> "Speech recognition unavailable (code $error). Use Tap-to-Sync instead."
                }
                _status.value = AudioSyncStatus.Error(msg)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                if (matches.isEmpty()) {
                    _status.value = AudioSyncStatus.Error("No spoken words detected. Use Tap-to-Sync instead.")
                    return
                }
                val alignTimeMs = if (didRecordSpeechStart) speechStartPlaybackMs else playbackTimestampProvider()
                val match = SubtitleSyncEngine.matchSpokenTextToSubtitle(
                    recognizedCandidates = matches,
                    cues = cues,
                    speechTimestampMs = alignTimeMs,
                    currentOffsetMs = currentOffsetMs
                )
                if (match != null) {
                    _status.value = AudioSyncStatus.Matched(match)
                    onMatchFound(match)
                } else {
                    _status.value = AudioSyncStatus.NoMatch(matches.first())
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }
                if (partial != null) {
                    if (!didRecordSpeechStart) {
                        didRecordSpeechStart = true
                        speechStartPlaybackMs = playbackTimestampProvider()
                    }
                    _status.value = AudioSyncStatus.PartialText(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47Tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.bcp47Tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        }

        _status.value = AudioSyncStatus.Listening(language.displayName, preferOffline)
        runCatching {
            speechRecognizer.startListening(intent)
        }.onFailure {
            _status.value = AudioSyncStatus.Unavailable
        }
    }

    fun stopListening() {
        runCatching { recognizer?.stopListening() }
        if (_status.value is AudioSyncStatus.Listening || _status.value is AudioSyncStatus.PartialText) {
            _status.value = AudioSyncStatus.Idle
        }
    }

    fun resetStatus() {
        _status.value = AudioSyncStatus.Idle
    }

    fun stopAndRelease() {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }
}
