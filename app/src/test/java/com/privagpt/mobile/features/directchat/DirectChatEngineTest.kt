package com.privagpt.mobile.features.directchat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectChatEngineTest {

    @Test
    fun `normalizes egyptian arabic and international phone numbers reliably`() {
        assertEquals("201012345678", DirectChatEngine.normalizePhone("010 1234 5678", "20"))
        assertEquals("201012345678", DirectChatEngine.normalizePhone("٠١٠١٢٣٤٥٦٧٨", "20"))
        assertEquals("966501234567", DirectChatEngine.normalizePhone("+966 50-123-4567", "20"))
        assertEquals("971501234567", DirectChatEngine.normalizePhone("00971501234567", "20"))

        val wa = DirectChatEngine.buildWhatsAppUrl("201012345678", "Hello World")
        assertEquals("https://wa.me/201012345678?text=Hello%20World", wa)
        assertEquals("https://t.me/+201012345678", DirectChatEngine.buildTelegramPhoneUrl("201012345678"))
        assertEquals("https://t.me/privagpt_dev", DirectChatEngine.buildTelegramUsernameUrl("@privagpt_dev"))
        assertEquals("smsto:+201012345678", DirectChatEngine.buildSmsUri("201012345678"))

        val recent = DirectChatEngine.addRecent(emptyList(), "201012345678", "+201012345678", 10L)
        assertTrue(DirectChatEngine.decodeRecent(DirectChatEngine.encodeRecent(recent)).size == 1)
    }

    @Test
    fun `parses natural arabic and english whatsapp voice commands including delays`() {
        val c1 = DirectChatEngine.parseNaturalCommand("ابعت رسالة لمحمود قوله أنا وصلت تحت البيت")
        assertEquals("محمود", c1?.recipientQuery)
        assertEquals("أنا وصلت تحت البيت", c1?.messageBody)
        assertEquals(null, c1?.delayMinutes)

        val c2 = DirectChatEngine.parseNaturalCommand("ممكن تبعت لماما بعد 15 دقيقة طمنيني عليكي")
        assertEquals("ماما", c2?.recipientQuery)
        assertEquals("طمنيني عليكي", c2?.messageBody)
        assertEquals(15, c2?.delayMinutes)

        val c3 = DirectChatEngine.parseNaturalCommand("ارسل لأحمد علي: السلام عليكم")
        assertEquals("أحمد علي", c3?.recipientQuery)
        assertEquals("السلام عليكم", c3?.messageBody)

        val c4 = DirectChatEngine.parseNaturalCommand("send whatsapp to Omar saying meeting starts now")
        assertEquals("Omar", c4?.recipientQuery)
        assertEquals("meeting starts now", c4?.messageBody)
    }

    @Test
    fun `scores fuzzy arabic names and persists scheduled whatsapp queue`() {
        assertEquals(100, DirectChatEngine.scoreContactMatch("أحمد طارق", "احمد طارق"))
        assertTrue(DirectChatEngine.scoreContactMatch("أحمد", "أحمد محمد على") >= 75)

        val item = ScheduledWhatsAppMessage(
            id = "sched-1",
            recipientName = "محمود",
            normalizedDigits = "201012345678",
            message = "صباح الخير",
            triggerAtEpochMs = 1_900_000_000_000L,
            autoSend = true,
            repeatDaily = true
        )
        val encoded = DirectChatEngine.encodeScheduled(DirectChatEngine.upsertScheduled(emptyList(), item))
        val decoded = DirectChatEngine.decodeScheduled(encoded)
        assertEquals(1, decoded.size)
        assertEquals("محمود", decoded.first().recipientName)
        assertTrue(decoded.first().repeatDaily)
    }
}
