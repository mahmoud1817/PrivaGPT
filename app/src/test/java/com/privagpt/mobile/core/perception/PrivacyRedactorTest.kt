package com.privagpt.mobile.core.perception

import com.privagpt.mobile.ai.provider.HybridPrivacyBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyRedactorTest {

    @Test
    fun `redacts passwords, OTP codes, credit cards, and API keys while keeping safe nodes`() {
        val snapshot = ScreenSnapshot(
            pkg = "com.example.checkout",
            ts = 1000L,
            extractionMs = 5L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(
                ScreenNode(id = "title", text = "Order Total: 450 EGP", center = listOf(200, 100)),
                ScreenNode(id = "user_pass", text = "MySecret123!", center = listOf(200, 200), isPassword = true),
                ScreenNode(id = "sms", text = "Your verification OTP code is 492817", center = listOf(200, 300)),
                ScreenNode(id = "card", text = "Card: 4532 1100 8822 4419", center = listOf(200, 400)),
                ScreenNode(id = "token", text = "Key sk-proj-abcdefghijklmnop123456", center = listOf(200, 500))
            )
        )

        val redacted = PrivacyRedactor.redactSnapshot(snapshot, enabled = true)
        assertFalse(redacted.blockedApp)
        assertEquals(4, redacted.redactedCount)
        assertEquals("Order Total: 450 EGP", redacted.nodes[0].text)
        assertEquals(PrivacyRedactor.REDACTED_TOKEN, redacted.nodes[1].text)
        assertFalse(redacted.nodes[2].text.orEmpty().contains("492817"))
        assertFalse(redacted.nodes[3].text.orEmpty().contains("4532"))
        assertFalse(redacted.nodes[4].text.orEmpty().contains("sk-proj"))
    }

    @Test
    fun `blocks authenticator and banking packages completely`() {
        val snapshot = ScreenSnapshot(
            pkg = "com.google.android.apps.authenticator2",
            title = "Google Authenticator",
            ts = 1000L,
            extractionMs = 4L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(ScreenNode(id = "pin", text = "839201", center = listOf(100, 100)))
        )

        val redacted = PrivacyRedactor.redactSnapshot(snapshot, enabled = true)
        assertTrue(redacted.blockedApp)
        assertTrue(redacted.nodes.isEmpty())
        assertEquals(PrivacyRedactor.REDACTED_TOKEN, redacted.title)
    }

    @Test
    fun `user blocklist is independent of optional text redaction`() {
        val snapshot = ScreenSnapshot(
            pkg = "com.example.private",
            title = "Private",
            ts = 1000L,
            extractionMs = 4L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(ScreenNode(text = "private synthetic test", center = listOf(0, 0)))
        )
        val blocked = PrivacyRedactor.redactSnapshot(snapshot, false, setOf("COM.EXAMPLE.PRIVATE"))
        assertTrue(blocked.blockedApp)
        assertTrue(blocked.nodes.isEmpty())
        assertEquals(PrivacyRedactor.REDACTED_TOKEN, blocked.title)
        assertEquals(snapshot, PrivacyRedactor.redactSnapshot(snapshot, false))
    }

    @Test
    fun `clipboard sensitivity helper handles null safely and ScreenSnapshot roundtrips JSON`() {
        assertFalse(PrivacyRedactor.isClipboardMarkedSensitive(null))

        val snap = ScreenSnapshot(
            pkg = "com.whatsapp",
            title = "Chat",
            ts = 123456L,
            extractionMs = 3L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(ScreenNode(id = "entry", cls = "EditText", text = "Salam", center = listOf(100, 200), editable = true))
        )
        val json = snap.toCompactJson()
        val decoded = ScreenSnapshot.fromJson(json)
        assertEquals(snap, decoded)
    }

    @Test
    fun redactsGroqGskApiTokenInTextAndHybridBoundary() {
        val sample = "My Groq key is gsk_1234567890abcdefGHIJKL99"
        val (redacted, hit) = PrivacyRedactor.redactText(sample)
        assertTrue(hit)
        assertFalse(redacted.orEmpty().contains("gsk_"))
        assertTrue(redacted.orEmpty().contains(PrivacyRedactor.REDACTED_TOKEN))
        assertTrue(
            HybridPrivacyBoundary.containsPrivateMaterial(
                screenAttached = false,
                localExcerpts = "",
                prompt = sample,
                recentTurns = emptyList()
            )
        )
    }
}
