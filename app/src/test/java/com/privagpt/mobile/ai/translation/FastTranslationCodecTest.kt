package com.privagpt.mobile.ai.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FastTranslationCodecTest {

    @Test
    fun `resolveEffectiveTargetLanguage auto-flips same-language pages and handles Auto`() {
        assertEquals(
            "Arabic",
            FastTranslationCodec.resolveEffectiveTargetLanguage(
                "Create engaging content with Adobe Creative Cloud Pro.",
                "English",
                autoFlipSameLang = true
            )
        )
        assertEquals(
            "English",
            FastTranslationCodec.resolveEffectiveTargetLanguage(
                "مرحباً بكم في تطبيق المساعد الذكي برايفا جي بي تي",
                "Arabic",
                autoFlipSameLang = true
            )
        )
        assertEquals(
            "Arabic",
            FastTranslationCodec.resolveEffectiveTargetLanguage(
                "Special offer 50% off for new members",
                "Auto"
            )
        )
        assertEquals(
            "English",
            FastTranslationCodec.resolveEffectiveTargetLanguage(
                "عرض خاص لفترة محدودة",
                "Auto"
            )
        )
    }

    @Test
    fun `parses Google GTX and MyMemory payloads and preserves batch separation`() {
        val gtx = """[[["مرحباً بكم ","Welcome everyone ",null,null,1],["في العالم","to the world",null,null,1]],null,"en"]"""
        assertEquals("مرحباً بكم في العالم", FastTranslationCodec.parseGtxJson(gtx))

        val myMemOk = """{"responseData":{"translatedText":"الذكاء الاصطناعي المحلي"}}"""
        assertEquals("الذكاء الاصطناعي المحلي", FastTranslationCodec.parseMyMemoryJson(myMemOk))

        val myMemWarn = """{"responseData":{"translatedText":"MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS"}}"""
        assertNull(FastTranslationCodec.parseMyMemoryJson(myMemWarn))

        val encoded = FastTranslationCodec.encodeBatchSeparator(listOf("Sign In", "Free Shipping"))
        val decoded = FastTranslationCodec.decodeBatchSeparator(
            translatedBlob = "تسجيل الدخول\n⟦#PRIVA#⟧\nشحن مجاني",
            expectedCount = 2
        )
        assertEquals(listOf("تسجيل الدخول", "شحن مجاني"), decoded)
        assertEquals(2, encoded.lines().count { it.contains("PRIVA") } + 1)
    }
}
