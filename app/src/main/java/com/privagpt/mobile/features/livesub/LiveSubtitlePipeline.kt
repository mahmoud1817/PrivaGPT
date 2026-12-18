package com.privagpt.mobile.features.livesub

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow

/** Old audio is less useful than current audio when inference can't keep up. */
internal fun <T> newLiveSubtitlePcmQueue(): Channel<T> =
    Channel(capacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

internal data class LiveCaption(val logIndex: Int, val original: String, val speechEndNs: Long = 0L)

/** Serializes model work, cancelling obsolete translations instead of building a FIFO backlog. */
internal suspend fun ReceiveChannel<LiveCaption>.collectLatestCaption(
    translate: suspend (LiveCaption) -> Unit
) = receiveAsFlow().collectLatest(translate)

/** Commit safeguard in addition to cancellation; model code may be slow to observe cancellation. */
internal fun MutableList<SubtitleSegment>.applyLatestCaptionTranslation(
    caption: LiveCaption,
    translation: String
): Boolean {
    val prior = getOrNull(caption.logIndex) ?: return false
    if (caption.logIndex != lastIndex || prior.original != caption.original) return false
    this[caption.logIndex] = prior.copy(translated = translation)
    return true
}

/** Do not cancel running mic translation on each new original; keep one pending latest. */
internal suspend fun ReceiveChannel<LiveCaption>.collectResponsiveMicCaption(
    translate: suspend (LiveCaption) -> Unit
) {
    for (caption in this) translate(caption)
}

/** Retain one in-flight segment plus one recent pending segment for low-latency local mic. */
internal fun newResponsiveMicQueue(onDrop: () -> Unit): Channel<TimedLiveMicSegment> =
    Channel(capacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST, onUndeliveredElement = { onDrop() })

internal data class TimedLiveMicSegment(
    val samples: ShortArray,
    val speechEndNs: Long,
    val enqueuedNs: Long,
)

/** Compare times only against the same monotonic clock; no audio or speech text in diagnostics. */
internal data class MicCaptionTiming(
    val segmentWaitMs: Long,
    val queueWaitMs: Long,
    val asrWorkMs: Long,
    val originalVisibleMs: Long,
) {
    companion object {
        fun measure(chunk: TimedLiveMicSegment, dequeuedNs: Long, asrFinishedNs: Long, shownNs: Long) =
            MicCaptionTiming(
                msBetween(chunk.speechEndNs, chunk.enqueuedNs),
                msBetween(chunk.enqueuedNs, dequeuedNs),
                msBetween(dequeuedNs, asrFinishedNs),
                msBetween(chunk.speechEndNs, shownNs),
            )
    }
}

internal fun msBetween(earlierNs: Long, laterNs: Long): Long =
    ((laterNs - earlierNs).coerceAtLeast(0L)) / 1_000_000L

/** Keep any completed mic translation on its own line/cue, even when a newer original has arrived. */
internal fun MutableList<SubtitleSegment>.storeResponsiveMicTranslation(logIndex: Int, translation: String): Boolean {
    val entry = getOrNull(logIndex) ?: return false
    if (translation.isBlank()) return false
    this[logIndex] = entry.copy(translated = translation)
    return true
}

internal data class MicTimingUiState(
    val original: MicCaptionTiming,
    val droppedPcmSegments: Int,
    val lastTranslation: MicTranslationTiming?,
)

internal data class MicTranslationTiming(val totalMs: Long, val workMs: Long)
