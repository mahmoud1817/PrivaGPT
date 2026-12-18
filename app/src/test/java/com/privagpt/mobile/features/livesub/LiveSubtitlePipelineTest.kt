package com.privagpt.mobile.features.livesub

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSubtitlePipelineTest {
    @Test
    fun fullPcmQueueKeepsOnlyFourMostRecentFramesInOrder() {
        val queue = newLiveSubtitlePcmQueue<ShortArray>()
        repeat(7) { assertTrue(queue.trySend(shortArrayOf(it.toShort())).isSuccess) }
        assertEquals(listOf(3, 4, 5, 6), List(4) { queue.tryReceive().getOrThrow().single().toInt() })
        assertTrue(queue.tryReceive().isFailure)
        queue.close()
    }

    @Test
    fun freshCaptionCancelsSlowPreviousTranslation() {
        runBlocking {
            withTimeout(5_000) {
                val started = CompletableDeferred<Unit>()
                val cancelled = CompletableDeferred<Unit>()
                val latest = CompletableDeferred<LiveCaption>()
                val requests = Channel<LiveCaption>(Channel.CONFLATED)
                val first = LiveCaption(0, "old")
                val second = LiveCaption(1, "new")
                val worker = launch {
                    requests.collectLatestCaption { caption ->
                        if (caption == first) {
                            try {
                                started.complete(Unit)
                                awaitCancellation()
                            } finally {
                                cancelled.complete(Unit)
                            }
                        } else latest.complete(caption)
                    }
                }
                requests.send(first)
                started.await()
                requests.send(second)
                assertEquals(second, latest.await())
                assertTrue(cancelled.isCompleted)
                requests.close()
                worker.join()
            }
        }
    }

    @Test
    fun staleOrMismatchedTranslationCannotReplaceFreshTranscript() {
        val log = mutableListOf(SubtitleSegment(11, "first", ""), SubtitleSegment(22, "second", ""))
        assertFalse(log.applyLatestCaptionTranslation(LiveCaption(0, "first"), "stale"))
        assertFalse(log.applyLatestCaptionTranslation(LiveCaption(1, "old session"), "stale"))
        assertEquals(listOf("first", "second"), log.map { it.original })
        assertTrue(log.applyLatestCaptionTranslation(LiveCaption(1, "second"), "valid"))
        assertEquals(listOf("", "valid"), log.map { it.translated })
        assertEquals(listOf(11L, 22L), log.map { it.timestampMs })
    }

    @Test
    fun responsiveMicQueueKeepsNewestPendingAudioAndCountsDrops() {
        var drops = 0
        val queue = newResponsiveMicQueue { drops++ }
        repeat(4) { assertTrue(queue.trySend(TimedLiveMicSegment(shortArrayOf(it.toShort()), 0L, 0L)).isSuccess) }
        assertEquals(3, drops)
        assertEquals(3, queue.tryReceive().getOrThrow().samples.single().toInt())
        assertTrue(queue.tryReceive().isFailure)
        queue.close()
    }

    @Test
    fun micTimingSeparatesSegmentationWaitTranscriptionAndTotal() {
        val chunk = TimedLiveMicSegment(shortArrayOf(1), 1_000_000_000L, 1_300_000_000L)
        assertEquals(MicCaptionTiming(300, 35, 460, 802),
            MicCaptionTiming.measure(chunk, 1_335_000_000L, 1_795_000_000L, 1_802_000_000L))
    }

    @Test
    fun completedMicTranslationStaysOnItsOwnCueEvenAfterLaterSpeech() {
        val log = mutableListOf(SubtitleSegment(11, "first", ""), SubtitleSegment(22, "second", ""))
        assertTrue(log.storeResponsiveMicTranslation(0, "one"))
        assertFalse(log.storeResponsiveMicTranslation(1, ""))
        assertEquals(listOf("one", ""), log.map { it.translated })
    }

    @Test
    fun localMicTranslationFinishesCurrentThenProcessesOnlyLatestPending() {
        runBlocking {
            withTimeout(5_000) {
                val firstStarted = CompletableDeferred<Unit>()
                val releaseFirst = CompletableDeferred<Unit>()
                val calls = mutableListOf<Int>()
                val requests = Channel<LiveCaption>(Channel.CONFLATED)
                val worker = launch {
                    requests.collectResponsiveMicCaption {
                        calls += it.logIndex
                        if (it.logIndex == 0) {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                        }
                    }
                }
                requests.send(LiveCaption(0, "first"))
                firstStarted.await()
                requests.send(LiveCaption(1, "middle"))
                requests.send(LiveCaption(2, "latest"))
                assertEquals(listOf(0), calls)
                releaseFirst.complete(Unit)
                requests.close()
                worker.join()
                assertEquals(listOf(0, 2), calls)
            }
        }
    }
}
