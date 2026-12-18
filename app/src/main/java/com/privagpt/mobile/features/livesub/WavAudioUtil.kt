package com.privagpt.mobile.features.livesub

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

object WavAudioUtil {

    fun computeRms(samples: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble() / Short.MAX_VALUE.toDouble()
            sumSq += s * s
        }
        return sqrt(sumSq / count)
    }

    fun isAllSilence(samples: ShortArray, count: Int): Boolean {
        for (i in 0 until count) {
            if (samples[i].toInt() != 0) return false
        }
        return true
    }

    fun writePcm16MonoWav(samples: ShortArray, sampleRate: Int, outFile: File) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) pcmBytes.putShort(s)

        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            fos.write(pcmBytes.array())
        }
    }

    /** Downsamples 16kHz mono PCM to 8kHz using pairwise averaging, cutting cloud audio payload size by 50%. */
    fun downsample16kTo8k(samples16k: ShortArray): ShortArray {
        if (samples16k.size < 2) return samples16k
        val outLen = samples16k.size / 2
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val s0 = samples16k[i * 2].toInt()
            val s1 = samples16k[i * 2 + 1].toInt()
            out[i] = ((s0 + s1) / 2).toShort()
        }
        return out
    }
}

/** Allocation-free growable PCM buffer (avoids boxing 16k `Short` objects per second). */
class PcmAccumulator(initialCapacity: Int) {
    private var data = ShortArray(initialCapacity.coerceAtLeast(1024))
    var size: Int = 0
        private set

    fun append(src: ShortArray, count: Int) {
        if (count <= 0) return
        if (size + count > data.size) {
            data = data.copyOf(maxOf(data.size * 2, size + count))
        }
        System.arraycopy(src, 0, data, size, count)
        size += count
    }

    fun drain(): ShortArray {
        val out = data.copyOf(size)
        size = 0
        return out
    }

    /** Drains all buffered samples while retaining the tail [overlapSamples] to avoid mid-word splits. */
    fun drainWithOverlap(overlapSamples: Int): ShortArray {
        val out = data.copyOf(size)
        val keep = overlapSamples.coerceIn(0, size)
        if (keep > 0) {
            System.arraycopy(data, size - keep, data, 0, keep)
        }
        size = keep
        return out
    }

    fun clear() {
        size = 0
    }
}

/**
 * Adaptive energy voice-activity detector: tracks the ambient noise floor so it works both on
 * quiet media streams and noisy speakerphone calls without manual threshold tuning.
 */
class EnergyVad(
    private val minThreshold: Double = 0.010,
    private val ratio: Double = 3.0
) {
    var noiseFloor: Double = 0.004
        private set

    fun isSpeech(rms: Double): Boolean {
        val threshold = maxOf(minThreshold, noiseFloor * ratio)
        val speech = rms > threshold
        if (!speech) {
            noiseFloor = (noiseFloor * 0.95 + rms * 0.05).coerceIn(0.0005, 0.2)
        }
        return speech
    }
}
