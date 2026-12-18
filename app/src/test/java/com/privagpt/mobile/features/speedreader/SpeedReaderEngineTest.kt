package com.privagpt.mobile.features.speedreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedReaderEngineTest {

    @Test
    fun `computes ORP pivot characters and sentence punctuation timing multipliers`() {
        val tokens = SpeedReaderEngine.tokenize("أهلاً بكم. Quick sentence!")
        assertEquals(4, tokens.size)
        val dotWord = tokens[1] // "بكم."
        assertEquals(2.3, dotWord.delayMultiplier, 0.01)
        assertEquals(dotWord.word, dotWord.prefix + dotWord.pivotChar + dotWord.suffix)

        val delayNormal = SpeedReaderEngine.computeDelayMs(300, tokens[0])
        val delayEnd = SpeedReaderEngine.computeDelayMs(300, dotWord)
        assertTrue(delayEnd > delayNormal * 2)
    }
}
