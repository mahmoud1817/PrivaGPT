package com.privagpt.mobile.features.magicportal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagicPortalEngineTest {

    @Test
    fun `normalizeWhatsAppDigits converts Egyptian local plus and double-zero formats accurately`() {
        assertEquals("201001234567", MagicPortalEngine.normalizeWhatsAppDigits("0100 123 4567"))
        assertEquals("201001234567", MagicPortalEngine.normalizeWhatsAppDigits("+20 100-123-4567"))
        assertEquals("201001234567", MagicPortalEngine.normalizeWhatsAppDigits("00201001234567"))
        assertEquals("14155550199", MagicPortalEngine.normalizeWhatsAppDigits("+1 (415) 555-0199"))
    }

    @Test
    fun `analyze detects phone numbers for WhatsApp and Dial while ignoring ISO dates`() {
        val result = MagicPortalEngine.analyze(
            "Contact Ahmed on 01001234567 before 2026-11-26"
        )
        assertFalse(result.isSensitive)
        assertTrue(result.actions.any { it.kind == MagicActionKind.WHATSAPP_DIRECT && it.payload == "https://wa.me/201001234567" })
        assertTrue(result.actions.any { it.kind == MagicActionKind.DIAL_PHONE && it.payload == "tel:01001234567" })
        // ISO date should never become a WhatsApp link
        assertFalse(result.actions.any { it.payload.contains("20261126") })
    }

    @Test
    fun `analyze extracts URLs and Emails accurately`() {
        val result = MagicPortalEngine.analyze(
            "Docs: https://privagpt.dev/docs. Email team@privagpt.dev!"
        )
        assertTrue(result.actions.any { it.kind == MagicActionKind.OPEN_URL && it.payload == "https://privagpt.dev/docs" })
        assertTrue(result.actions.any { it.kind == MagicActionKind.SEND_EMAIL && it.payload == "mailto:team@privagpt.dev" })
    }

    @Test
    fun `analyze extracts Arabic street addresses and coordinates for Maps routing`() {
        val coords = MagicPortalEngine.analyze("Location: 30.0444, 31.2357")
        val mapsActionCoords = coords.actions.firstOrNull { it.kind == MagicActionKind.OPEN_MAPS }
        assertTrue(mapsActionCoords != null && mapsActionCoords.payload.startsWith("geo:0,0?q="))

        val arabicAddress = MagicPortalEngine.analyze("العنوان: 15 شارع جامعة الدول العربية المهندسين الجيزة")
        val mapsActionAr = arabicAddress.actions.firstOrNull { it.kind == MagicActionKind.OPEN_MAPS }
        assertTrue(mapsActionAr != null && mapsActionAr.payload.startsWith("geo:0,0?q="))
    }

    @Test
    fun `analyze routes long snippets to SMART_NOTES and short text to WEB_SEARCH`() {
        val longNote =
            "Q4 engineering review agenda: finalize latency budget, approve on-device quantization, and deliver benchmark summary before Thursday afternoon."
        val longResult = MagicPortalEngine.analyze(longNote)
        assertTrue(longResult.actions.any { it.kind == MagicActionKind.SMART_NOTES })
        assertFalse(longResult.actions.any { it.kind == MagicActionKind.WEB_SEARCH })

        val shortQuery = MagicPortalEngine.analyze("Kotlin coroutines StateFlow")
        assertTrue(shortQuery.actions.any { it.kind == MagicActionKind.WEB_SEARCH })
        assertFalse(shortQuery.actions.any { it.kind == MagicActionKind.SMART_NOTES })
    }

    @Test
    fun `analyze blocks external sharing and cloud actions for API keys OTPs cards and sensitive clipboard flag`() {
        val secrets = listOf(
            MagicPortalEngine.analyze("sk-proj_1234567890abcdefghijklmnop"),
            MagicPortalEngine.analyze("Your OTP verification code is 492817 — contact +201001234567"),
            MagicPortalEngine.analyze("4532 1100 9988 7766"),
            MagicPortalEngine.analyze("https://example.com +201001234567", isClipboardFlaggedSensitive = true)
        )
        secrets.forEach { res ->
            assertTrue(res.isSensitive)
            assertTrue(res.summaryBadge.contains("Sensitive"))
            assertFalse(res.actions.any {
                it.kind in setOf(
                    MagicActionKind.WHATSAPP_DIRECT,
                    MagicActionKind.DIAL_PHONE,
                    MagicActionKind.SEND_EMAIL,
                    MagicActionKind.OPEN_URL,
                    MagicActionKind.OPEN_MAPS,
                    MagicActionKind.WEB_SEARCH
                )
            })
        }
    }

    @Test
    fun `detectedSecretActionNeverRoutesToPlaintextRagIndex`() {
        val secrets = listOf(
            MagicPortalEngine.analyze("sk-proj_1234567890abcdefghijklmnop"),
            MagicPortalEngine.analyze("4532 1100 9988 7766"),
            MagicPortalEngine.analyze("anything", isClipboardFlaggedSensitive = true)
        )
        secrets.forEach { res ->
            assertTrue(res.isSensitive)
            assertFalse(res.actions.any { it.kind == MagicActionKind.SAVE_TO_FILES })
            assertTrue(res.actions.any { it.kind == MagicActionKind.OPEN_ENCRYPTED_VAULT })
        }
    }}
