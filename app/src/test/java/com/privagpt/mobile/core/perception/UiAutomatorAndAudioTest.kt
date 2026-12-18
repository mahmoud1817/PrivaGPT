package com.privagpt.mobile.core.perception

import com.privagpt.mobile.features.livesub.WavAudioUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UiAutomatorAndAudioTest {

    @Test
    fun `parses uiautomator xml and redacts password nodes`() {
        val sampleXml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <hierarchy rotation="0">
              <node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.example.demo" clickable="false" scrollable="false" password="false" bounds="[0,0][1080,2400]">
                <node index="0" text="Sign In" resource-id="com.example.demo:id/btn_login" class="android.widget.Button" package="com.example.demo" clickable="true" scrollable="false" password="false" bounds="[100,800][980,940]" />
                <node index="1" text="hunter2" resource-id="com.example.demo:id/et_pass" class="android.widget.EditText" package="com.example.demo" clickable="true" scrollable="false" password="true" bounds="[100,500][980,620]" />
              </node>
            </hierarchy>
        """.trimIndent()

        val snap = UiAutomatorXmlParser.parse(sampleXml, redactSensitive = true)
        assertEquals("com.example.demo", snap.pkg)
        assertEquals(2, snap.nodes.size)
        assertEquals(listOf(540, 870), snap.nodes[0].center)
        assertEquals("Sign In", snap.nodes[0].text)
        assertEquals(PrivacyRedactor.REDACTED_TOKEN, snap.nodes[1].text)
        assertTrue(snap.nodes[1].isPassword)
        assertEquals(1, snap.redactedCount)
    }

    @Test
    fun `wav audio writer produces valid RIFF header and detects silence vs speech`() {
        val silence = ShortArray(160)
        assertTrue(WavAudioUtil.isAllSilence(silence, silence.size))
        assertEquals(0.0, WavAudioUtil.computeRms(silence, silence.size), 1e-6)

        val tone = ShortArray(160) { 10_000 }
        assertFalse(WavAudioUtil.isAllSilence(tone, tone.size))
        assertTrue(WavAudioUtil.computeRms(tone, tone.size) > 0.25)

        val tmp = File.createTempFile("privagpt_test", ".wav")
        try {
            WavAudioUtil.writePcm16MonoWav(tone, 16_000, tmp)
            val bytes = tmp.readBytes()
            assertEquals(44 + tone.size * 2, bytes.size)
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        } finally {
            tmp.delete()
        }
    }
}
