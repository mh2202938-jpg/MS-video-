package com.example.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Always-active speed/pitch AudioProcessor wrapping Media3's [SonicAudioProcessor].
 *
 * Why this eliminates the millisecond audio cutout on 2x hold & release:
 * - Android's `AudioTrack.setPlaybackParams` forces AudioFlinger to tear down and re-route the
 *   audio track on `1.0x <-> 2.0x` transitions on many devices (~100-250ms audio drop).
 * - Media3's default [SonicAudioProcessor] flips `isActive()` from `false -> true -> false`
 *   across `1.0x <-> 2.0x`, causing `DefaultAudioSink` to flush the pipeline.
 * - By keeping `isActive() == true` continuously (passing 1.0x PCM straight through with zero
 *   flush and switching immediately to Sonic time-stretch at != 1.0x), `AudioTrack` stays open
 *   and uninterrupted at native sample rate with zero silence gap on both press and release.
 */
@OptIn(UnstableApi::class)
internal class SeamlessSpeedAudioProcessor : AudioProcessor {

    private val sonic = SonicAudioProcessor()
    private var activeFormat: AudioFormat = AudioFormat.NOT_SET
    private var currentSpeed: Float = 1.0f
    private var currentPitch: Float = 1.0f
    private var stagingBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var passthroughOutput: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var inputEnded: Boolean = false

    private fun isTimeStretching(): Boolean {
        return abs(currentSpeed - 1.0f) >= 0.0001f || abs(currentPitch - 1.0f) >= 0.0001f
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        if (abs(currentSpeed - clamped) < 0.0001f) return
        currentSpeed = clamped
        sonic.setSpeed(clamped)
        if (activeFormat != AudioFormat.NOT_SET && isTimeStretching()) {
            // Synchronously initialize/update Sonic for the new speed without flushing AudioTrack
            sonic.flush()
        }
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.25f, 4.0f)
        if (abs(currentPitch - clamped) < 0.0001f) return
        currentPitch = clamped
        sonic.setPitch(clamped)
        if (activeFormat != AudioFormat.NOT_SET && isTimeStretching()) {
            sonic.flush()
        }
    }

    fun getMediaDuration(playoutDuration: Long): Long {
        return if (isTimeStretching() && sonic.isActive) {
            sonic.getMediaDuration(playoutDuration)
        } else {
            playoutDuration
        }
    }

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        val configured = sonic.configure(inputAudioFormat)
        activeFormat = configured
        return configured
    }

    override fun isActive(): Boolean = activeFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        if (isTimeStretching()) {
            sonic.queueInput(inputBuffer)
        } else {
            val count = inputBuffer.remaining()
            if (stagingBuffer.capacity() < count) {
                stagingBuffer = ByteBuffer.allocateDirect(count).order(ByteOrder.nativeOrder())
            } else {
                stagingBuffer.clear()
            }
            stagingBuffer.put(inputBuffer)
            stagingBuffer.flip()
            passthroughOutput = stagingBuffer
        }
    }

    override fun queueEndOfStream() {
        inputEnded = true
        if (isTimeStretching()) {
            sonic.queueEndOfStream()
        }
    }

    override fun getOutput(): ByteBuffer {
        if (passthroughOutput.hasRemaining()) {
            val out = passthroughOutput
            passthroughOutput = AudioProcessor.EMPTY_BUFFER
            return out
        }
        return if (isTimeStretching()) {
            sonic.getOutput()
        } else {
            AudioProcessor.EMPTY_BUFFER
        }
    }

    override fun isEnded(): Boolean {
        return if (isTimeStretching()) {
            inputEnded && !passthroughOutput.hasRemaining() && sonic.isEnded
        } else {
            inputEnded && !passthroughOutput.hasRemaining()
        }
    }

    override fun flush() {
        passthroughOutput = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        sonic.flush()
    }

    override fun reset() {
        currentSpeed = 1.0f
        currentPitch = 1.0f
        activeFormat = AudioFormat.NOT_SET
        stagingBuffer = AudioProcessor.EMPTY_BUFFER
        passthroughOutput = AudioProcessor.EMPTY_BUFFER
        inputEnded = false
        sonic.reset()
    }
}

@OptIn(UnstableApi::class)
internal class SeamlessSpeedAudioProcessorChain : AudioProcessorChain {

    private val speedProcessor = SeamlessSpeedAudioProcessor()
    private val processors: Array<AudioProcessor> = arrayOf(speedProcessor)

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        speedProcessor.setSpeed(playbackParameters.speed)
        speedProcessor.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean = false

    override fun getMediaDuration(playoutDuration: Long): Long {
        return speedProcessor.getMediaDuration(playoutDuration)
    }

    override fun getSkippedOutputFrameCount(): Long = 0L
}
