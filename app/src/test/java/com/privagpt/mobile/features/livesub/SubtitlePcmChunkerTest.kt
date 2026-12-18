package com.privagpt.mobile.features.livesub

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlePcmChunkerTest {
    private val playback = SubtitlePcmChunker(16_000, useMic = false)
    private val quiet = ShortArray(800)
    private val speech = ShortArray(800) { 4096 }

    @Test
    fun playbackSilenceWarnsAtFiftyAndResetsAfterNonZeroFrame() {
        repeat(2) {
            repeat(49) { assertFalse(playback.shouldWarnPlaybackSilence(quiet, 800)) }
            assertTrue(playback.shouldWarnPlaybackSilence(quiet, 800))
            assertFalse(playback.shouldWarnPlaybackSilence(quiet, 800))
            assertFalse(playback.shouldWarnPlaybackSilence(speech, 800))
        }
    }

    @Test
    fun microphoneSilenceNeverRaisesPlaybackWarning() {
        val mic = SubtitlePcmChunker(16_000, useMic = true)
        repeat(55) { assertFalse(mic.shouldWarnPlaybackSilence(quiet, 800)) }
    }

    @Test
    fun pauseFlushNeedsMinimumLengthAndDoesNotRetainOverlap() {
        repeat(4) { assertNull(playback.appendFrame(quiet, 800, 0.0)) }
        repeat(4) { assertNull(playback.appendFrame(speech, 800, 0.125)) }
        repeat(7) { assertNull(playback.appendFrame(quiet, 800, 0.0)) }
        val segment = requireNotNull(playback.appendFrame(quiet, 800, 0.0))
        assertEquals(9_600, segment.size)
        assertArrayEquals(ShortArray(3_200) { 4096 }, segment.copyOfRange(0, 3_200))
        assertArrayEquals(ShortArray(6_400), segment.copyOfRange(3_200, 9_600))
        repeat(12) { assertNull(playback.appendFrame(quiet, 800, 0.0)) }
    }

    @Test
    fun fullWindowRetainsExactOverlapForNextSegment() {
        repeat(79) { assertNull(playback.appendFrame(speech, 800, 0.125)) }
        val last = ShortArray(800) { 8192 }
        val first = requireNotNull(playback.appendFrame(last, 800, 0.25))
        assertEquals(64_000, first.size)
        repeat(77) { assertNull(playback.appendFrame(speech, 800, 0.125)) }
        val next = requireNotNull(playback.appendFrame(speech, 800, 0.125))
        assertEquals(64_000, next.size)
        assertArrayEquals(first.copyOfRange(62_400, 64_000), next.copyOfRange(0, 1_600))
    }

    @Test
    fun localMicFlushesAfter300msOfSilenceEvenWithPartialReads() {
        val mic = SubtitlePcmChunker(16_000, useMic = true)
        repeat(4) { assertNull(mic.appendTimedFrame(speech, 800, 0.125)) }
        repeat(11) { assertNull(mic.appendTimedFrame(quiet, 400, 0.0)) }
        val chunk = requireNotNull(mic.appendTimedFrame(quiet, 400, 0.0))
        assertEquals(8_000, chunk.samples.size)
        assertEquals(0L, chunk.startSample)
        assertEquals(3_200L, chunk.endSample)
        repeat(12) { assertNull(mic.appendTimedFrame(quiet, 800, 0.0)) }
    }

    @Test
    fun localMicCapsContinuousSpeechAt1800MsAndKeeps120MsTail() {
        val mic = SubtitlePcmChunker(16_000, useMic = true)
        repeat(35) { assertNull(mic.appendTimedFrame(speech, 800, 0.125)) }
        val first = requireNotNull(mic.appendTimedFrame(ShortArray(800) { 8192 }, 800, 0.25))
        assertEquals(28_800, first.samples.size)
        assertEquals(28_800L, first.endSample)
        repeat(2) { assertNull(mic.appendTimedFrame(speech, 800, 0.125)) }
        repeat(5) { assertNull(mic.appendTimedFrame(quiet, 800, 0.0)) }
        val next = requireNotNull(mic.appendTimedFrame(quiet, 800, 0.0))
        assertEquals(26_880L, next.startSample)
        assertEquals(30_400L, next.endSample)
        assertArrayEquals(first.samples.takeLast(1920).toShortArray(), next.samples.copyOfRange(0, 1920))
    }

    @Test
    fun localMicIgnoresOverlapOnlyAndSingleNoiseSpike() {
        val mic = SubtitlePcmChunker(16_000, useMic = true)
        repeat(36) { mic.appendTimedFrame(speech, 800, 0.125) }
        repeat(12) { assertNull(mic.appendTimedFrame(quiet, 800, 0.0)) }
        assertNull(mic.appendTimedFrame(speech, 800, 0.125))
        repeat(12) { assertNull(mic.appendTimedFrame(quiet, 800, 0.0)) }
    }
}
