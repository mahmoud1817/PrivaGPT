package com.privagpt.mobile.features.incall

import com.privagpt.mobile.features.incall.VoiceCallPage.Asset
import org.junit.Assert.*
import org.junit.Test

class VoiceCallPageTest {
    @Test fun createsOnlyThreeExactResources() {
        val origin = VoiceCallPage.ORIGIN
        fun resource(url: String, frame: Boolean = false, method: String = "GET") =
            VoiceCallPage.localAsset(url, method, frame)
        assertEquals(Asset.PAGE, resource(VoiceCallPage.PAGE_URL, frame = true))
        assertEquals(Asset.SCRIPT, resource("$origin/voice_call.js"))
        assertEquals(Asset.STYLES, resource("$origin/voice_call.css"))
        assertNull(resource(VoiceCallPage.PAGE_URL))
        assertNull(resource("$origin/voice_call.js", frame = true))
        assertNull(resource("$origin/voice_call.js", method = "POST"))
        assertNull(resource("$origin/voice_call.js?v=1"))
        assertNull(resource("$origin/voice_call.css#default"))
        assertNull(resource("$origin/private.txt"))
        assertNull(resource("https://appassets.androidplatform.net.invalid/voice_call.js"))
        assertNull(resource("https://appassets.androidplatform.net@local.invalid/voice_call.js"))
    }

    @Test fun localizationDoesNotInterpolateUntrustedMarkup() {
        val template = "<html lang=\"ar\" dir=\"rtl\"><head></head>"
        assertEquals(template, VoiceCallPage.localizedPage(template, "ar-EG"))
        assertEquals("<html lang=\"en\" dir=\"ltr\"><head></head>", VoiceCallPage.localizedPage(template, "en-US"))
        assertEquals("<html lang=\"en\" dir=\"ltr\"><head></head>", VoiceCallPage.localizedPage(template, "\"><script>"))
    }

    @Test fun localPolicyRejectsInlineCodeAndUnnecessarySources() {
        val policy = VoiceCallPage.CONTENT_SECURITY_POLICY
        assertTrue(policy.startsWith("default-src 'none';"))
        assertTrue(policy.contains("script-src 'self'; style-src 'self';"))
        assertTrue(policy.contains("connect-src wss:;"))
        assertTrue(policy.contains("frame-ancestors 'none'"))
        assertFalse(policy.contains("unsafe-inline"))
        assertFalse(policy.contains("unsafe-eval"))
    }
}
