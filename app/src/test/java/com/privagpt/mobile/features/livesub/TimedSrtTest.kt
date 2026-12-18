package com.privagpt.mobile.features.livesub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimedSrtTest {
    @Test
    fun `keeps original offsets and gaps even when speech starts late`() {
        val out = TimedSrt.render(listOf(
            TimedSubtitle(18_200, 19_100, "English"),
            TimedSubtitle(7_250, 12_000, "こんにちは", "أهلاً")
        ))
        assertTrue(out.startsWith("1\n00:00:07,250 --> 00:00:12,000\nこんにちは\nأهلاً"))
        assertTrue(out.contains("2\n00:00:18,200 --> 00:00:19,100\nEnglish"))
    }

    @Test
    fun `invalid windows do not make blank cues or break numbering`() {
        val out = TimedSrt.render(listOf(
            TimedSubtitle(7_000, 7_000, "Invalid cue"),
            TimedSubtitle(9_000, 11_000, "Original\n\ntext", "Original text"),
            TimedSubtitle(12_000, 14_000, "   ")
        ))
        assertEquals("1\n00:00:09,000 --> 00:00:11,000\nOriginal text\n", out)
        assertFalse(out.contains("Invalid cue"))
    }

    @Test
    fun `preserves hours and round millisecond boundaries`() {
        assertEquals(
            "1\n00:59:59,999 --> 01:00:00,000\nlast\n",
            TimedSrt.render(listOf(TimedSubtitle(3_599_999, 3_600_000, "last")))
        )
        assertEquals("", TimedSrt.render(emptyList()))
        assertEquals("", TimedSrt.render(listOf(TimedSubtitle(1, 1, "invalid"))))
    }
}
