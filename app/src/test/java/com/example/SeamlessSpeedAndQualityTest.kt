package com.example

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import com.example.player.SeamlessSpeedAudioProcessor
import com.example.player.SeamlessSpeedAudioProcessorChain
import com.example.player.StreamingQualityCap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

class SeamlessSpeedAndQualityTest {

    private fun createSinePcmBuffer(sampleRate: Int, channels: Int, frames: Int, freqHz: Double = 440.0): ByteBuffer {
        val byteCount = frames * channels * 2
        val buffer = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val sample = (sin(2.0 * Math.PI * freqHz * i / sampleRate) * 16000.0).toInt().toShort()
            repeat(channels) {
                buffer.putShort(sample)
            }
        }
        buffer.flip()
        return buffer
    }

    private fun drainAvailableBytes(processor: SeamlessSpeedAudioProcessor): Long {
        var totalBytes = 0L
        while (true) {
            val out = processor.getOutput()
            if (!out.hasRemaining()) break
            totalBytes += out.remaining()
            out.position(out.limit())
        }
        return totalBytes
    }

    @Test
    fun seamlessSpeedAudioProcessor_remainsAlwaysActiveAndStreamsSmoothlyAcrossSpeedChanges() {
        val processor = SeamlessSpeedAudioProcessor()
        val inputFormat = AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        val outputFormat = processor.configure(inputFormat)

        assertEquals(inputFormat, outputFormat)
        // Must remain active at 1.0x so AudioTrack never tears down/restarts on speed transitions
        assertTrue(processor.isActive)

        var totalEmittedBytes = 0L
        val speeds = listOf(1.0f, 1.5f, 2.0f, 3.0f, 4.0f, 1.0f)

        for (speed in speeds) {
            processor.setSpeed(speed)
            assertTrue("Processor must stay active at ${speed}x", processor.isActive)
            // Drain any samples flushed out of Sonic during the speed switch immediately
            totalEmittedBytes += drainAvailableBytes(processor)

            // Feed 250ms of 48kHz stereo PCM per speed phase
            repeat(5) {
                val pcm = createSinePcmBuffer(sampleRate = 48_000, channels = 2, frames = 2_400)
                processor.queueInput(pcm)
                totalEmittedBytes += drainAvailableBytes(processor)
            }
        }

        processor.queueEndOfStream()
        totalEmittedBytes += drainAvailableBytes(processor)

        assertTrue("Expected non-zero audio output across all speed transitions, got $totalEmittedBytes", totalEmittedBytes > 0L)
        assertTrue(processor.isEnded)

        processor.flush()
        assertFalse(processor.isEnded)
    }

    @Test
    fun seamlessSpeedAudioProcessorChain_appliesSpeedsWithoutDisablingProcessor() {
        val chain = SeamlessSpeedAudioProcessorChain()
        assertEquals(1, chain.audioProcessors.size)
        val processor = chain.audioProcessors.first()
        processor.configure(AudioFormat(44_100, 2, C.ENCODING_PCM_16BIT))

        val params15 = chain.applyPlaybackParameters(PlaybackParameters(1.5f, 1.0f))
        val params20 = chain.applyPlaybackParameters(PlaybackParameters(2.0f, 1.0f))
        val params10 = chain.applyPlaybackParameters(PlaybackParameters(1.0f, 1.0f))

        assertEquals(1.5f, params15.speed, 0.001f)
        assertEquals(2.0f, params20.speed, 0.001f)
        assertEquals(1.0f, params10.speed, 0.001f)
        assertTrue(processor.isActive)
    }

    @Test
    fun streamingQualityCap_exposesExpectedTiersAndRoundTripsFromName() {
        val caps = StreamingQualityCap.entries
        assertEquals(7, caps.size)
        assertEquals(0, StreamingQualityCap.AUTO.maxHeight)
        assertEquals(1080, StreamingQualityCap.P1080.maxHeight)
        assertEquals(720, StreamingQualityCap.P720.maxHeight)
        assertEquals(480, StreamingQualityCap.P480.maxHeight)
        assertEquals(360, StreamingQualityCap.P360.maxHeight)
        assertEquals(240, StreamingQualityCap.P240.maxHeight)
        assertEquals(144, StreamingQualityCap.P144.maxHeight)

        caps.forEach { cap ->
            assertEquals(cap, StreamingQualityCap.fromName(cap.name))
            assertEquals(cap, StreamingQualityCap.fromName(cap.name.lowercase()))
        }
        assertEquals(StreamingQualityCap.AUTO, StreamingQualityCap.fromName("invalid"))
        assertEquals(StreamingQualityCap.AUTO, StreamingQualityCap.fromName(null))
    }
}
