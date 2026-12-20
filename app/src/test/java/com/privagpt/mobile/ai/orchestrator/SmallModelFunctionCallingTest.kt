package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ToolCallParser
import com.privagpt.mobile.domain.tools.ToolArgValidator
import com.privagpt.mobile.domain.tools.ToolRegistryRepository
import com.privagpt.mobile.features.directchat.DirectChatEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallModelFunctionCallingTest {

    @Test
    fun `parses FunctionGemma native call syntax with escape delimiters`() {
        val raw = "<start_function_call>call:launch_app{packageName:<escape>WhatsApp<escape>}<end_function_call>"
        val calls = ToolCallParser.extractToolCalls(raw)
        assertEquals(1, calls.size)
        assertEquals("launch_app", calls[0].tool)
        assertEquals("WhatsApp", calls[0].args["packageName"])

        val waRaw = "<start_function_call>call:whatsapp_message{target:<escape>أحمد<escape>,message:<escape>أهلا بك<escape>,delayMinutes:1}<end_function_call>"
        val waCalls = ToolCallParser.extractToolCalls(waRaw)
        assertEquals(1, waCalls.size)
        assertEquals("whatsapp_message", waCalls[0].tool)
        assertEquals("أحمد", waCalls[0].args["target"])
        assertEquals("أهلا بك", waCalls[0].args["message"])
        assertEquals("1", waCalls[0].args["delayMinutes"])
    }

    @Test
    fun `parses Qwen tool_call tags, JSON plans, flat args, aliases, and pythonic calls`() {
        val qwenTag = """<tool_call>{"name":"open_app","arguments":{"app":"YouTube"}}</tool_call>"""
        val qwenCalls = ToolCallParser.extractToolCalls(qwenTag)
        assertEquals(1, qwenCalls.size)
        assertEquals("launch_app", qwenCalls[0].tool)
        assertEquals("YouTube", qwenCalls[0].args["app"])

        val flatJson = """{"tool":"whatsapp_message","target":"أمي","message":"وصلت","delayMinutes":2,}"""
        val flatCalls = ToolCallParser.extractToolCalls(flatJson)
        assertEquals(1, flatCalls.size)
        assertEquals("whatsapp_message", flatCalls[0].tool)
        assertEquals("أمي", flatCalls[0].args["target"])
        assertEquals("وصلت", flatCalls[0].args["message"])
        assertEquals("2", flatCalls[0].args["delayMinutes"])

        val planJson = """{"plan":[{"tool":"open_app","args":{"app":"Settings"}},{"tool":"click_text","args":{"label":"Wi-Fi"}}]}"""
        val planCalls = ToolCallParser.extractToolCalls(planJson)
        assertEquals(2, planCalls.size)
        assertEquals("launch_app", planCalls[0].tool)
        assertEquals("tap_text", planCalls[1].tool)

        val pythonic = """launch_app(packageName="Chrome")"""
        val pyCalls = ToolCallParser.extractToolCalls(pythonic)
        assertEquals(1, pyCalls.size)
        assertEquals("launch_app", pyCalls[0].tool)
        assertEquals("Chrome", pyCalls[0].args["packageName"])
    }

    @Test
    fun `canonicalizes small-model parameter aliases and delay units`() {
        val waArgs = ToolArgValidator.canonicalizeBuiltinArgs(
            "whatsapp_message",
            mapOf("recipient" to "محمود", "text" to "أهلا", "delay_minutes" to "دقيقة")
        )
        assertEquals("محمود", waArgs["target"])
        assertEquals("أهلا", waArgs["message"])
        assertEquals("1", waArgs["delayMinutes"])

        val launchArgs = ToolArgValidator.canonicalizeBuiltinArgs(
            "launch_app",
            mapOf("app" to "WhatsApp", "after" to "2 minutes")
        )
        assertEquals("WhatsApp", launchArgs["packageName"])
        assertEquals("2", launchArgs["delayMinutes"])

        val tapArgs = ToolArgValidator.canonicalizeBuiltinArgs("tap_text", mapOf("label" to "بحث"))
        assertEquals("بحث", tapArgs["text"])

        val scrollArgs = ToolArgValidator.canonicalizeBuiltinArgs("scroll", mapOf("dir" to "تحت"))
        assertEquals("down", scrollArgs["direction"])
    }

    @Test
    fun `routes Egyptian Arabic and English delayed WhatsApp search-and-send commands cleanly`() {
        val eg1 = ActionIntentClassifier.tryFastDeterministicRoute(
            "افتح الواتساب وابحث عن فلان وابعتله رسالة كذا كمان دقيقة"
        )
        assertNotNull(eg1)
        assertEquals("whatsapp_message", eg1?.tool)
        assertEquals("فلان", eg1?.args?.get("target"))
        assertEquals("كذا", eg1?.args?.get("message"))
        assertEquals("1", eg1?.args?.get("delayMinutes"))

        val eg2 = ActionIntentClassifier.tryFastDeterministicRoute(
            "افتح واتساب وابحث عن أحمد وابعتله أهلا بعد دقيقتين"
        )
        assertNotNull(eg2)
        assertEquals("whatsapp_message", eg2?.tool)
        assertEquals("أحمد", eg2?.args?.get("target"))
        assertEquals("أهلا", eg2?.args?.get("message"))
        assertEquals("2", eg2?.args?.get("delayMinutes"))

        val eg3 = ActionIntentClassifier.tryFastDeterministicRoute(
            "افتح الواتساب وابعت رسالة لماما فيها وصلت كمان 5 دقايق"
        )
        assertNotNull(eg3)
        assertEquals("whatsapp_message", eg3?.tool)
        assertEquals("ماما", eg3?.args?.get("target"))
        assertEquals("وصلت", eg3?.args?.get("message"))
        assertEquals("5", eg3?.args?.get("delayMinutes"))

        val en1 = ActionIntentClassifier.tryFastDeterministicRoute(
            "Open WhatsApp, search for Mom and send her: Hello in 1 minute"
        )
        assertNotNull(en1)
        assertEquals("whatsapp_message", en1?.tool)
        assertEquals("Mom", en1?.args?.get("target"))
        assertEquals("Hello", en1?.args?.get("message"))
        assertEquals("1", en1?.args?.get("delayMinutes"))

        val (mins, rest) = DirectChatEngine.extractDelayMinutes("ابعت لمحمد سلام كمان ربع ساعة")
        assertEquals(15, mins)
        assertFalse(rest.contains("ربع"))
    }

    @Test
    fun `prioritizes core launch and messaging tools first for small local models`() {
        val filtered = RequestRoutingEngine.filterCompactToolsForLocal(
            tools = ToolRegistryRepository.BUILT_IN_TOOLS.filter { it.enabled },
            userPrompt = "افتح واتساب وابعت رسالة لأحمد",
            hasScreen = false
        )
        val topNames = filtered.take(5).map { it.name }
        assertTrue("launch_app must be in top priority tools", "launch_app" in topNames)
        assertTrue("whatsapp_message must be in top priority tools", "whatsapp_message" in topNames)
    }

    @Test
    fun `priva keyboard emoji grid excludes folded hands and rainbow`() {
        val rows = com.privagpt.mobile.features.keyboardtranslate.KeyboardLayouts.rows(
            com.privagpt.mobile.features.keyboardtranslate.KeyboardLanguage.AR,
            com.privagpt.mobile.features.keyboardtranslate.KeyboardPage.EMOJI,
            com.privagpt.mobile.features.keyboardtranslate.Shift.OFF
        )
        val all = rows.flatten()
        assertFalse("Folded hands must be removed from Priva Keyboard", "\uD83D\uDE4F" in all)
        assertFalse("🌈 must be removed from Priva Keyboard", "\uD83C\uDF08" in all)
        assertTrue("🤲 should remain available", "\uD83E\uDD32" in all)
    }

    @Test
    fun `routes scheduled telegram, browser search, youtube, calls, and task management`() {
        val tgSched = ActionIntentClassifier.tryFastDeterministicRoute(
            "افتح التيليجرام وابعت لـ saved messages \"نجحت التجربة\" كمان دقيقة"
        )
        assertEquals("telegram_message", tgSched?.tool)
        assertEquals("saved messages", tgSched?.args?.get("target"))
        assertEquals("نجحت التجربة", tgSched?.args?.get("message"))
        assertEquals("1", tgSched?.args?.get("delayMinutes"))

        val webSched = ActionIntentClassifier.tryFastDeterministicRoute(
            "ابحث في المتصفح عن سعر الدولار كمان دقيقة"
        )
        assertEquals("browser_search", webSched?.tool)
        assertEquals("سعر الدولار", webSched?.args?.get("query"))
        assertEquals("1", webSched?.args?.get("delayMinutes"))

        val webShotSched = ActionIntentClassifier.tryFastDeterministicRoute(
            "ابحث في جوجل عن الذكاء الاصطناعي وخد سكرين شوت بعد دقيقتين"
        )
        assertEquals("browser_search", webShotSched?.tool)
        assertEquals("الذكاء الاصطناعي", webShotSched?.args?.get("query"))
        assertEquals("screenshot", webShotSched?.args?.get("afterAction"))
        assertEquals("2", webShotSched?.args?.get("delayMinutes"))

        val ytSched = ActionIntentClassifier.tryFastDeterministicRoute(
            "ابحث في يوتيوب عن شرح كوتلن بعد 3 دقايق"
        )
        assertEquals("youtube_search", ytSched?.tool)
        assertEquals("شرح كوتلن", ytSched?.args?.get("query"))
        assertEquals("3", ytSched?.args?.get("delayMinutes"))

        val callAr = ActionIntentClassifier.tryFastDeterministicRoute("اتصل بماما كمان دقيقة")
        assertEquals("make_call", callAr?.tool)
        assertEquals("ماما", callAr?.args?.get("target"))
        assertEquals("1", callAr?.args?.get("delayMinutes"))

        val callEn = ActionIntentClassifier.tryFastDeterministicRoute("call Mom in 2 minutes")
        assertEquals("make_call", callEn?.tool)
        assertEquals("Mom", callEn?.args?.get("target"))
        assertEquals("2", callEn?.args?.get("delayMinutes"))

        val addTask = ActionIntentClassifier.tryFastDeterministicRoute("أضف مهمة عاجلة مراجعة عرض المناقشة")
        assertEquals("manage_task", addTask?.tool)
        assertEquals("add", addTask?.args?.get("action"))
        assertEquals("مراجعة عرض المناقشة", addTask?.args?.get("title"))

        val listTask = ActionIntentClassifier.tryFastDeterministicRoute("اعرض مهامي")
        assertEquals("manage_task", listTask?.tool)
        assertEquals("list", listTask?.args?.get("action"))

        val completeTask = ActionIntentClassifier.tryFastDeterministicRoute("اكمل مهمة مراجعة العرض")
        assertEquals("manage_task", completeTask?.tool)
        assertEquals("complete", completeTask?.args?.get("action"))

        val delTask = ActionIntentClassifier.tryFastDeterministicRoute("احذف مهمة مراجعة العرض")
        assertEquals("manage_task", delTask?.tool)
        assertEquals("delete", delTask?.args?.get("action"))
    }

    @Test
    fun `routes scheduled URL to PDF export into a specific folder in Arabic and English`() {
        val arUrlPdf = ActionIntentClassifier.tryFastDeterministicRoute(
            "جدول الدخول على https://example.com وتحويل الصفحة لpdf في فولدر تقارير كمان دقيقة"
        )
        assertEquals("open_url", arUrlPdf?.tool)
        assertEquals("https://example.com", arUrlPdf?.args?.get("url"))
        assertEquals("pdf", arUrlPdf?.args?.get("afterAction"))
        assertEquals("تقارير", arUrlPdf?.args?.get("folder"))
        assertEquals("1", arUrlPdf?.args?.get("delayMinutes"))

        val arBareDomain = ActionIntentClassifier.tryFastDeterministicRoute(
            "ادخل على example.com وحول الصفحة لـ pdf في مجلد أبحاث بعد دقيقتين"
        )
        assertEquals("open_url", arBareDomain?.tool)
        assertEquals("https://example.com", arBareDomain?.args?.get("url"))
        assertEquals("pdf", arBareDomain?.args?.get("afterAction"))
        assertEquals("أبحاث", arBareDomain?.args?.get("folder"))
        assertEquals("2", arBareDomain?.args?.get("delayMinutes"))

        val enUrlPdf = ActionIntentClassifier.tryFastDeterministicRoute(
            "schedule opening https://example.com and convert page to pdf in folder PrivaDocs in 1 minute"
        )
        assertEquals("open_url", enUrlPdf?.tool)
        assertEquals("https://example.com", enUrlPdf?.args?.get("url"))
        assertEquals("pdf", enUrlPdf?.args?.get("afterAction"))
        assertEquals("PrivaDocs", enUrlPdf?.args?.get("folder"))
        assertEquals("1", enUrlPdf?.args?.get("delayMinutes"))

        val canon = com.privagpt.mobile.domain.tools.ToolArgValidator.canonicalizeBuiltinArgs(
            "open_url",
            mapOf("link" to "https://example.com", "dir" to "Research", "save_pdf" to "true", "delay_minutes" to "3")
        )
        assertEquals("https://example.com", canon["url"])
        assertEquals("pdf", canon["afterAction"])
        assertEquals("Research", canon["folder"])
        assertEquals("3", canon["delayMinutes"])
    }
}
