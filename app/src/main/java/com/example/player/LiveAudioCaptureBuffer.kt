package com.example.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CapturedPcmSegment(
    val pcm16Bytes: ByteArray,
    val sampleRate: Int,
    val actualStartMs: Long,
    val actualDurationMs: Long
)

/**
 * Lightweight 16kHz Mono PCM ring buffer tapping ExoPlayer's live decoded audio stream
 * strictly when Voice AI subtitles are active. Enables live voice-to-subtitle transcription
 * even for HLS (.m3u8) / DASH (.mpd) online streams where Android MediaExtractor cannot parse playlists.
 */
object LiveAudioCaptureBuffer {
    const val TARGET_SAMPLE_RATE = 16_000
    private const val BUFFER_CAPACITY_SECONDS = 16
    private const val CAPACITY_SAMPLES = TARGET_SAMPLE_RATE * BUFFER_CAPACITY_SECONDS

    private val lock = Any()
    @Volatile
    var isEnabled: Boolean = false
        private set

    private var sessionUri: String? = null
    private var ringBuffer: ShortArray? = null
    private var writeIndex: Int = 0
    private var validSamples: Int = 0
    private var resamplePhase: Double = 0.0
    private var latestPositionMs: Long = 0L

    fun setSession(uri: String?, enabled: Boolean) {
        synchronized(lock) {
            isEnabled = enabled
            if (!enabled) {
                validSamples = 0
                writeIndex = 0
                resamplePhase = 0.0
                sessionUri = null
                return
            }
            if (ringBuffer == null) {
                ringBuffer = ShortArray(CAPACITY_SAMPLES)
            }
            if (uri != sessionUri) {
                sessionUri = uri
                validSamples = 0
                writeIndex = 0
                resamplePhase = 0.0
                latestPositionMs = 0L
            }
        }
    }

    fun updatePlaybackPosition(uri: String?, positionMs: Long) {
        if (!isEnabled || uri.isNullOrBlank()) return
        synchronized(lock) {
            if (sessionUri == null) sessionUri = uri
            if (sessionUri == uri && positionMs >= 0L) {
                latestPositionMs = positionMs
            }
        }
    }

    fun resetSamples() {
        synchronized(lock) {
            validSamples = 0
            writeIndex = 0
            resamplePhase = 0.0
        }
    }

    fun onPcm16Input(inputBuffer: ByteBuffer, sampleRate: Int, channelCount: Int) {
        if (!isEnabled || sampleRate <= 0 || channelCount <= 0 || !inputBuffer.hasRemaining()) return
        val dup = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val totalShorts = dup.remaining() / 2
        val frames = totalShorts / channelCount
        if (frames <= 0) return

        synchronized(lock) {
            if (!isEnabled) return
            val buf = ringBuffer ?: ShortArray(CAPACITY_SAMPLES).also { ringBuffer = it }
            val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            var frame = 0
            while (frame < frames) {
                var sum = 0
                val baseIdx = frame * channelCount
                for (ch in 0 until channelCount) {
                    sum += dup.getShort((baseIdx + ch) * 2).toInt()
                }
                val mono = (sum / channelCount).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                resamplePhase += 1.0
                if (resamplePhase >= ratio) {
                    resamplePhase -= ratio
                    buf[writeIndex] = mono
                    writeIndex = (writeIndex + 1) % CAPACITY_SAMPLES
                    if (validSamples < CAPACITY_SAMPLES) validSamples++
                }
                frame++
            }
        }
    }

    fun extractCapturedWavSegment(
        uri: String,
        minDurationMs: Long = 3_000L,
        maxDurationMs: Long = 12_000L
    ): CapturedPcmSegment? {
        synchronized(lock) {
            if (!isEnabled || sessionUri != uri) return null
            val buf = ringBuffer ?: return null
            val minSamples = ((minDurationMs * TARGET_SAMPLE_RATE) / 1000L).toInt().coerceAtLeast(1)
            if (validSamples < minSamples) return null

            val maxSamples = ((maxDurationMs * TARGET_SAMPLE_RATE) / 1000L).toInt().coerceIn(minSamples, CAPACITY_SAMPLES)
            val takeSamples = min(validSamples, maxSamples)

            val pcmBytes = ByteArray(takeSamples * 2)
            val startReadIdx = (writeIndex - takeSamples + CAPACITY_SAMPLES) % CAPACITY_SAMPLES
            for (i in 0 until takeSamples) {
                val sample = buf[(startReadIdx + i) % CAPACITY_SAMPLES].toInt()
                pcmBytes[i * 2] = (sample and 0xFF).toByte()
                pcmBytes[i * 2 + 1] = ((sample ushr 8) and 0xFF).toByte()
            }
            val durMs = ((takeSamples.toDouble() / TARGET_SAMPLE_RATE.toDouble()) * 1000.0).roundToInt().toLong().coerceAtLeast(1_000L)
            val startMs = max(0L, latestPositionMs - durMs)
            return CapturedPcmSegment(
                pcm16Bytes = pcmBytes,
                sampleRate = TARGET_SAMPLE_RATE,
                actualStartMs = startMs,
                actualDurationMs = durMs
            )
        }
    }
}
