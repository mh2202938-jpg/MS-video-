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
 * Always-active, zero-drop speed/pitch AudioProcessor wrapping Media3's [SonicAudioProcessor].
 *
 * Why this eliminates the brief audio pause/cutout on 1x <-> 1.5x <-> 2x <-> 4x speed switches:
 * 1. Keeps `isActive() == true` at all times so `DefaultAudioSink` never tears down or flushes
 *    the hardware `AudioTrack` across speed transitions.
 * 2. Before recreating Sonic on a speed/pitch change while time-stretching is active, cleanly
 *    drains all buffered Sonic samples via `queueEndOfStream()` + `getOutput()` into an ordered
 *    FIFO queue (`pendingOutputQueue`) instead of discarding them with an un-drained `sonic.flush()`.
 * 3. Emits queued drained samples ahead of any subsequent passthrough or new-speed buffers so
 *    there is zero silence gap, zero frame loss, and continuous A/V sync.
 */
@OptIn(UnstableApi::class)
internal class SeamlessSpeedAudioProcessor : AudioProcessor {

    private val lock = Any()
    private val sonic = SonicAudioProcessor()
    private var activeFormat: AudioFormat = AudioFormat.NOT_SET
    @Volatile
    private var currentSpeed: Float = 1.0f
    @Volatile
    private var currentPitch: Float = 1.0f
    private val pendingOutputQueue = ArrayDeque<ByteBuffer>()
    private var inputEnded: Boolean = false

    private fun isTimeStretching(
        speed: Float = currentSpeed,
        pitch: Float = currentPitch
    ): Boolean {
        return abs(speed - 1.0f) >= 0.0001f || abs(pitch - 1.0f) >= 0.0001f
    }

    private fun drainSonicIntoQueueLocked() {
        if (activeFormat == AudioFormat.NOT_SET || !sonic.isActive) return
        sonic.queueEndOfStream()
        while (true) {
            val out = sonic.getOutput()
            if (!out.hasRemaining()) break
            val copy = ByteBuffer.allocateDirect(out.remaining()).order(ByteOrder.nativeOrder())
            copy.put(out)
            copy.flip()
            pendingOutputQueue.addLast(copy)
        }
    }

    fun setSpeed(speed: Float) {
        synchronized(lock) {
            val clamped = speed.coerceIn(0.25f, 4.0f)
            if (abs(currentSpeed - clamped) < 0.0001f) return
            val wasStretching = isTimeStretching()
            if (wasStretching && activeFormat != AudioFormat.NOT_SET) {
                drainSonicIntoQueueLocked()
            }
            currentSpeed = clamped
            sonic.setSpeed(clamped)
            if (activeFormat != AudioFormat.NOT_SET && isTimeStretching()) {
                sonic.flush()
            } else if (wasStretching && activeFormat != AudioFormat.NOT_SET) {
                // Returning to 1.0x after draining Sonic: ensure Sonic is reset cleanly at 1.0x
                sonic.flush()
            }
        }
    }

    fun setPitch(pitch: Float) {
        synchronized(lock) {
            val clamped = pitch.coerceIn(0.25f, 4.0f)
            if (abs(currentPitch - clamped) < 0.0001f) return
            val wasStretching = isTimeStretching()
            if (wasStretching && activeFormat != AudioFormat.NOT_SET) {
                drainSonicIntoQueueLocked()
            }
            currentPitch = clamped
            sonic.setPitch(clamped)
            if (activeFormat != AudioFormat.NOT_SET) {
                sonic.flush()
            }
        }
    }

    fun getMediaDuration(playoutDuration: Long): Long {
        synchronized(lock) {
            return if (isTimeStretching() && sonic.isActive) {
                sonic.getMediaDuration(playoutDuration)
            } else {
                playoutDuration
            }
        }
    }

    override fun configure(inputAudioFormat: AudioFormat): AudioFormat {
        synchronized(lock) {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
                throw UnhandledAudioFormatException(inputAudioFormat)
            }
            val configured = sonic.configure(inputAudioFormat)
            activeFormat = configured
            pendingOutputQueue.clear()
            return configured
        }
    }

    override fun isActive(): Boolean = activeFormat != AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        synchronized(lock) {
            if (!inputBuffer.hasRemaining()) return
            if (LiveAudioCaptureBuffer.isEnabled && activeFormat != AudioFormat.NOT_SET) {
                LiveAudioCaptureBuffer.onPcm16Input(
                    inputBuffer = inputBuffer,
                    sampleRate = activeFormat.sampleRate,
                    channelCount = activeFormat.channelCount
                )
            }
            if (isTimeStretching()) {
                sonic.queueInput(inputBuffer)
            } else {
                val count = inputBuffer.remaining()
                val copy = ByteBuffer.allocateDirect(count).order(ByteOrder.nativeOrder())
                copy.put(inputBuffer)
                copy.flip()
                pendingOutputQueue.addLast(copy)
            }
        }
    }

    override fun queueEndOfStream() {
        synchronized(lock) {
            inputEnded = true
            if (isTimeStretching()) {
                sonic.queueEndOfStream()
            }
        }
    }

    override fun getOutput(): ByteBuffer {
        synchronized(lock) {
            while (pendingOutputQueue.isNotEmpty()) {
                val head = pendingOutputQueue.first()
                if (head.hasRemaining()) {
                    pendingOutputQueue.removeFirst()
                    return head
                }
                pendingOutputQueue.removeFirst()
            }
            return if (isTimeStretching()) {
                sonic.getOutput()
            } else {
                AudioProcessor.EMPTY_BUFFER
            }
        }
    }

    override fun isEnded(): Boolean {
        synchronized(lock) {
            return if (isTimeStretching()) {
                inputEnded && pendingOutputQueue.isEmpty() && sonic.isEnded
            } else {
                inputEnded && pendingOutputQueue.isEmpty()
            }
        }
    }

    override fun flush() {
        synchronized(lock) {
            pendingOutputQueue.clear()
            inputEnded = false
            sonic.flush()
        }
    }

    override fun reset() {
        synchronized(lock) {
            currentSpeed = 1.0f
            currentPitch = 1.0f
            activeFormat = AudioFormat.NOT_SET
            pendingOutputQueue.clear()
            inputEnded = false
            sonic.reset()
        }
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
