package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.AiStreamEvent
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.ai.common.limitToolCalls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionIntentClassifierTest {
    @Test
    fun `provider calls outside the request scope cannot reach execution`() {
        val offered = ToolCallRequest("offered")
        val other = ToolCallRequest("other")
        val calls = listOf(offered, other)
        assertNull(AiStreamEvent.ToolCallsDetected(calls).limitToolCalls(emptySet()))
        val answer = AiStreamEvent.Completed("Answer", calls)
        assertEquals(answer.copy(toolCalls = emptyList()), answer.limitToolCalls(emptySet()))
        assertEquals(answer.copy(toolCalls = listOf(offered)), answer.limitToolCalls(setOf("offered")))
    }


    @Test
    fun `fast routes Arabic and English browser, YouTube, URL, and WhatsApp commands`() {
        val waEn = ActionIntentClassifier.tryFastDeterministicRoute("Open WhatsApp and send a message to Ahmed saying Salam Alaikum")
        assertNotNull(waEn)
        assertEquals("whatsapp_message", waEn?.tool)
        assertEquals("Ahmed", waEn?.args?.get("target"))
        assertEquals("Salam Alaikum", waEn?.args?.get("message"))

        val waAr = ActionIntentClassifier.tryFastDeterministicRoute("ابعت رسالة على واتساب لأحمد: وصلت البيت")
        assertNotNull(waAr)
        assertEquals("whatsapp_message", waAr?.tool)
        assertEquals("أحمد", waAr?.args?.get("target"))
        assertEquals("وصلت البيت", waAr?.args?.get("message"))

        val ytAr = ActionIntentClassifier.tryFastDeterministicRoute("ابحث في يوتيوب عن شرح الذكاء الاصطناعي")
        assertEquals("youtube_search", ytAr?.tool)
        assertEquals("شرح الذكاء الاصطناعي", ytAr?.args?.get("query"))

        val webEn = ActionIntentClassifier.tryFastDeterministicRoute("Search browser for Cairo weather forecast")
        assertEquals("browser_search", webEn?.tool)
        assertEquals("Cairo weather forecast", webEn?.args?.get("query"))

        val urlCall = ActionIntentClassifier.tryFastDeterministicRoute("open https://openai.com")
        assertEquals("open_url", urlCall?.tool)
        assertEquals("https://openai.com", urlCall?.args?.get("url"))
    }

    @Test
    fun `does not hijack pure Q and A or RAG queries as OS actions`() {
        assertNull(ActionIntentClassifier.tryFastDeterministicRoute("Explain how TCP congestion control works"))
        assertFalse(ActionIntentClassifier.looksLikeActionRequest("What is stored in my Offline RAG notes?"))
        assertNull(ActionIntentClassifier.tryFastDeterministicRoute("ابحث عن ملاحظاتي في RAG"))
    }

    @Test
    fun `fast routes single app launch but leaves compound tasks to multi-step agent`() {
        val single = ActionIntentClassifier.tryFastDeterministicRoute("افتح الإعدادات")
        assertEquals("launch_app", single?.tool)

        val compound = ActionIntentClassifier.tryFastDeterministicRoute("افتح واتساب وابعت رسالة لمحمد")
        assertNull(compound)
        assertTrue(ActionIntentClassifier.looksLikeActionRequest("افتح واتساب وابعت رسالة لمحمد"))
    }

    @Test
    fun `fast routes polite Egyptian Arabic and English custom app launch phrasings without hijacking how-to questions`() {
        val politeAr1 = ActionIntentClassifier.tryFastDeterministicRoute("ممكن تفتح الواتساب لو سمحت")
        assertEquals("launch_app", politeAr1?.tool)
        assertEquals("واتساب", politeAr1?.args?.get("packageName"))

        val bareWa = ActionIntentClassifier.tryFastDeterministicRoute("افتح واتس")
        assertEquals("launch_app", bareWa?.tool)
        assertEquals("واتس", bareWa?.args?.get("packageName"))

        val politeAr2 = ActionIntentClassifier.tryFastDeterministicRoute("عايز افتحلي تطبيق واتس اب")
        assertEquals("launch_app", politeAr2?.tool)
        assertEquals("واتس اب", politeAr2?.args?.get("packageName"))

        val politeEn = ActionIntentClassifier.tryFastDeterministicRoute("Can you please open the WhatsApp app?")
        assertEquals("launch_app", politeEn?.tool)
        assertEquals("WhatsApp", politeEn?.args?.get("packageName"))

        val politeWa = ActionIntentClassifier.tryFastDeterministicRoute("ممكن تبعت رسالة على واتساب لأحمد: وصلت")
        assertEquals("whatsapp_message", politeWa?.tool)
        assertEquals("أحمد", politeWa?.args?.get("target"))
        assertEquals("وصلت", politeWa?.args?.get("message"))

        val waMom = ActionIntentClassifier.tryFastDeterministicRoute("ابعت رسالة لأمي على الواتساب فيها ازيك")
        assertEquals("whatsapp_message", waMom?.tool)
        assertEquals("أمي", waMom?.args?.get("target"))
        assertEquals("ازيك", waMom?.args?.get("message"))

        assertNull(ActionIntentClassifier.tryFastDeterministicRoute("ازاي افتح واتساب ويب على الموبايل؟"))
        assertNull(ActionIntentClassifier.tryFastDeterministicRoute("How to open WhatsApp without internet?"))
    }

    @Test
    fun `telegram send and delay are not reduced to an app launch`() {
        val compound = "open telegram app and send to a sample contact\nhey\n*after 2 minutes"
        assertTrue(ActionIntentClassifier.isUnsupportedTelegramMessageRequest(compound))
        assertNull(ActionIntentClassifier.tryFastDeterministicRoute(compound))
        assertTrue(ActionIntentClassifier.isUnsupportedTelegramMessageRequest("افتح تليجرام وابعت رسالة بعد دقيقتين"))
        assertFalse(ActionIntentClassifier.isUnsupportedTelegramMessageRequest("open telegram"))
        assertFalse(ActionIntentClassifier.isUnsupportedTelegramMessageRequest("Explain how to send a Telegram message"))
        assertFalse(ActionIntentClassifier.isUnsupportedTelegramMessageRequest("Send a WhatsApp message: open Telegram"))
        assertEquals("launch_app", ActionIntentClassifier.tryFastDeterministicRoute("open telegram")?.tool)
    }

    @Test
    fun `Egyptian address particle is not part of the requested app`() {
        val call = ActionIntentClassifier.tryFastDeterministicRoute("افتح الجيميناي يا اسطى")
        assertEquals("launch_app", call?.tool)
        assertEquals("جيميناي", call?.args?.get("packageName"))
    }
}
