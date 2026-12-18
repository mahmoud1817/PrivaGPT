package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AssistantCaptureHandoffTest {
    @get:Rule val folder = TemporaryFolder()

    private val snapshot = ScreenSnapshot(
        pkg = "com.example.reader",
        ts = 1_234L,
        extractionMs = 20,
        source = ScreenSource.ASSIST_STRUCTURE,
        nodes = emptyList(),
        screenshotPath = "/untrusted.jpg"
    )

    @Test fun readsAndConsumesPrivateCaptureOnce() {
        val dir = folder.newFolder()
        val image = folder.newFile().apply { writeText("image fixture") }
        val token = AssistantCaptureHandoff.prepareIn(dir, snapshot, image)
        assertNotNull(token)
        val result = AssistantCaptureHandoff.consumeIn(dir, token)
        assertEquals(snapshot.copy(screenshotPath = null), result?.snapshot)
        assertEquals("image fixture", result?.image?.readText())
        assertNull(AssistantCaptureHandoff.consumeIn(dir, token))
    }

    @Test fun rejectsUntrustedTokenAndExpiredCapture() {
        val dir = folder.newFolder()
        assertNull(AssistantCaptureHandoff.consumeIn(dir, "../private"))
        val token = checkNotNull(AssistantCaptureHandoff.prepareIn(dir, snapshot, null))
        val timestamp = File(dir, "$token.json").lastModified()
        assertNull(AssistantCaptureHandoff.consumeIn(dir, token, now = timestamp + 10_001L))
    }
}
