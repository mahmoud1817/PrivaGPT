package com.privagpt.mobile.features.autoreply

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoReplyEngineTest {

    @Test
    fun `callScreenScript provides localized scripts for all scenarios and languages`() {
        CallScreenScenario.entries.forEach { scenario ->
            listOf("Arabic", "English", "French", "German", "Spanish", "Turkish").forEach { lang ->
                val script = AutoReplyEngine.callScreenScript(scenario, lang)
                assertTrue("Expected non-blank script for $scenario/$lang", script.isNotBlank())
            }
        }
        val arDelivery = AutoReplyEngine.callScreenScript(CallScreenScenario.DELIVERY_COURIER, "Arabic")
        assertTrue(arDelivery.contains("الطلب"))
    }

    @Test
    fun `generateInstantReplies classifies Arabic courier message and returns 4 natural Arabic replies`() {
        val (intent, replies) = AutoReplyEngine.generateInstantReplies(
            "السلام عليكم، معاك مندوب التوصيل ومعايا الاوردر"
        )
        assertEquals(MessageIntentKind.DELIVERY, intent)
        assertEquals(4, replies.size)
        assertTrue(replies.all { it.replyText.any { ch -> ch in '\u0600'..'\u06FF' } })
    }

    @Test
    fun `generateInstantReplies classifies English meeting invite and returns English replies`() {
        val (intent, replies) = AutoReplyEngine.generateInstantReplies(
            "Can we schedule a Zoom meeting tomorrow at 2 PM?"
        )
        assertEquals(MessageIntentKind.MEETING, intent)
        assertEquals(4, replies.size)
        assertTrue(replies.any { it.replyText.contains("confirmed", ignoreCase = true) })
    }

    @Test
    fun `generateInstantReplies prioritizes Urgent over other hints`() {
        val (intent, replies) = AutoReplyEngine.generateInstantReplies(
            "Urgent problem: invoice payment failed!"
        )
        assertEquals(MessageIntentKind.URGENT_HELP, intent)
        assertTrue(replies.first().replyText.contains("immediately", ignoreCase = true))
    }

    @Test
    fun `generateInstantReplies prepends matching custom auto-rules cleanly with normalization`() {
        val rules = listOf(
            CustomAutoReplyRule("1", "انستاباي", "حسابي: mahmoud@instapay"),
            CustomAutoReplyRule("2", "wifi", "Guest Wi-Fi: PrivaNet")
        )
        val (_, replies) = AutoReplyEngine.generateInstantReplies("ممكن بيانات التحويل على إنستاباي؟", rules)
        assertEquals(5, replies.size)
        assertTrue(replies.first().badge.contains("Auto-Rule"))
        assertEquals("حسابي: mahmoud@instapay", replies.first().replyText)
    }

    @Test
    fun `generateInstantReplies handles blank input cleanly without errors`() {
        val (intent, replies) = AutoReplyEngine.generateInstantReplies("   ")
        assertEquals(MessageIntentKind.GENERAL, intent)
        assertTrue(replies.isEmpty())
    }
}
