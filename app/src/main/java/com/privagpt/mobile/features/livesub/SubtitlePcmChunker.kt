package com.privagpt.mobile.features.livesub

/** Per-session PCM segmentation state. Capture, scheduling, and inference stay with the pipeline. */
internal class SubtitlePcmChunker(
    private val sampleRate: Int,
    private val useMic: Boolean,
    private val responsiveMic: Boolean = useMic,
) {
    private val acc = PcmAccumulator(sampleRate * 2)
    private val vad = EnergyVad(minThreshold = 0.010, ratio = 2.6)
    private var zeroReads = 0
    private var silentFrames = 0
    private var quietSamples = 0
    private var newSpeechSamples = 0
    private var startSample = 0L
    private var readSamples = 0L

    data class Segment(val samples: ShortArray, val startSample: Long, val endSample: Long)

    /** True once per uninterrupted streak of 50 all-zero playback frames; never for the mic. */
    fun shouldWarnPlaybackSilence(samples: ShortArray, count: Int): Boolean {
        if (!useMic && WavAudioUtil.isAllSilence(samples, count)) {
            zeroReads++
            return zeroReads == 50
        }
        zeroReads = 0
        return false
    }

    /** Legacy PCM cadence stays unchanged for playback and explicitly selected API. */
    fun appendFrame(samples: ShortArray, count: Int, rms: Double): ShortArray? =
        appendTimedFrame(samples, count, rms)?.samples

    fun appendTimedFrame(samples: ShortArray, count: Int, rms: Double): Segment? {
        require(count in 1..samples.size)
        val frameStart = readSamples
        readSamples += count
        if (vad.isSpeech(rms)) {
            if (acc.size == 0) startSample = frameStart
            silentFrames = 0
            quietSamples = 0
            newSpeechSamples += count
            acc.append(samples, count)
        } else if (acc.size > 0) {
            silentFrames++
            quietSamples += count
            acc.append(samples, count)
        }

        val speechPauseFlush = if (responsiveMic) {
            quietSamples >= sampleRate * 300 / 1000
        } else acc.size >= sampleRate * 60 / 100 && silentFrames >= 8
        val maxWindow = if (responsiveMic) sampleRate * 1800 / 1000 else sampleRate * 4
        val maxWindowFlush = acc.size >= maxWindow
        if (!speechPauseFlush && !maxWindowFlush) return null
        // An overlap tail alone (or a single noise spike) must not trigger another decode.
        if (responsiveMic && newSpeechSamples < sampleRate * 100 / 1000) {
            acc.clear()
            silentFrames = 0
            quietSamples = 0
            newSpeechSamples = 0
            return null
        }

        val start = startSample
        val end = readSamples - quietSamples
        val segment = if (maxWindowFlush && !speechPauseFlush) {
            val overlap = if (responsiveMic) sampleRate * 120 / 1000 else 1_600
            acc.drainWithOverlap(overlapSamples = overlap).also { startSample = readSamples - acc.size }
        } else {
            acc.drain()
        }
        silentFrames = 0
        quietSamples = 0
        newSpeechSamples = 0
        return Segment(segment, start, end)
    }
}
