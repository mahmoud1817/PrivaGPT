package com.privagpt.mobile.ai.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Section 14 Quality Bar:
 * Fixed held-out evaluation suite of 36 real-world commands across Egyptian Arabic, Standard Arabic,
 * English, and mixed-language prompts verifying exact tool name & argument accuracy and Q&A non-hijacking.
 */
class BilingualEvaluationSuiteTest {

    private data class CommandCase(
        val prompt: String,
        val expectedTool: String?,
        val expectedArgKey: String? = null,
        val expectedArgValue: String? = null
    )

    @Test
    fun `36-task bilingual Egyptian Arabic and English evaluation suite achieves 100 percent exact accuracy`() {
        val suite = listOf(
            // App launching (Egyptian Arabic, MSA, English, mixed)
            CommandCase("افتح واتساب", "launch_app", "packageName", "واتساب"),
            CommandCase("ممكن تفتح الواتس لو سمحت", "launch_app", "packageName", "واتس"),
            CommandCase("عايز افتحلي يوتيوب", "launch_app", "packageName", "يوتيوب"),
            CommandCase("افتح الإعدادات", "launch_app", "packageName", "إعدادات"),
            CommandCase("شغل تطبيق تليجرام", "launch_app", "packageName", "تليجرام"),
            CommandCase("خش على فيسبوك", "launch_app", "packageName", "فيسبوك"),
            CommandCase("Open WhatsApp", "launch_app", "packageName", "WhatsApp"),
            CommandCase("Please launch Chrome app", "launch_app", "packageName", "Chrome"),
            CommandCase("Can you start YouTube?", "launch_app", "packageName", "YouTube"),
            CommandCase("Open Settings", "launch_app", "packageName", "Settings"),

            // WhatsApp messaging (must route to whatsapp_message which enforces confirmation by default)
            CommandCase("ابعت رسالة لأحمد على الواتساب فيها وصلت بالسلامة", "whatsapp_message", "target", "أحمد"),
            CommandCase("ممكن تبعت رسالة على واتساب لمحمد: نتقابل الساعة 5", "whatsapp_message", "message", "نتقابل الساعة 5"),
            CommandCase("ارسل رسالة إلى سارة تقولها شكرا جدا", "whatsapp_message", "target", "سارة"),
            CommandCase("Send a WhatsApp message to Omar saying I am on my way", "whatsapp_message", "target", "Omar"),
            CommandCase("Open WhatsApp and send a message to Karim: See you soon", "whatsapp_message", "message", "See you soon"),

            // Web / Browser search
            CommandCase("ابحث في جوجل عن طقس القاهرة اليوم", "browser_search", "query", "طقس القاهرة اليوم"),
            CommandCase("دور على سعر الدولار في المتصفح", "browser_search", "query", "سعر الدولار"),
            CommandCase("ممكن تبحثلي عن أفضل مطعم كشري", "browser_search", "query", "أفضل مطعم كشري"),
            CommandCase("Search Google for Android 16 accessibility APIs", "browser_search", "query", "Android 16 accessibility APIs"),
            CommandCase("Google Cairo metro map", "browser_search", "query", "Cairo metro map"),

            // YouTube search
            CommandCase("ابحث في يوتيوب عن كورس كوتلن", "youtube_search", "query", "كورس كوتلن"),
            CommandCase("شغل شرح llama.cpp على اليوتيوب", "youtube_search", "query", "شرح llama.cpp"),
            CommandCase("Search YouTube for Gemma 4 mobile demo", "youtube_search", "query", "Gemma 4 mobile demo"),
            CommandCase("Play on YouTube lofi hip hop", "youtube_search", "query", "lofi hip hop"),

            // URL opening
            CommandCase("افتح https://aistudio.google.com/apikey", "open_url", "url", "https://aistudio.google.com/apikey"),
            CommandCase("open https://huggingface.co/litert-community", "open_url", "url", "https://huggingface.co/litert-community"),

            // System settings fast shortcuts (<10ms)
            CommandCase("افتح الواي فاي", "launch_app", "packageName", "settings:wifi"),
            CommandCase("open wifi", "launch_app", "packageName", "settings:wifi"),
            CommandCase("افتح البلوتوث", "launch_app", "packageName", "settings:bluetooth"),
            CommandCase("open bluetooth", "launch_app", "packageName", "settings:bluetooth"),
            CommandCase("افتح البطارية", "launch_app", "packageName", "settings:battery"),
            CommandCase("open battery settings", "launch_app", "packageName", "settings:battery"),
            CommandCase("افتح الصوت", "launch_app", "packageName", "settings:sound"),
            CommandCase("open sound settings", "launch_app", "packageName", "settings:sound"),
            CommandCase("افتح اعدادات الشاشة", "launch_app", "packageName", "settings:display"),
            CommandCase("open display settings", "launch_app", "packageName", "settings:display"),

            // Semantic UI navigation tools (scroll, back, home)
            CommandCase("انزل تحت", "scroll", "direction", "down"),
            CommandCase("scroll down", "scroll", "direction", "down"),
            CommandCase("اطلع فوق", "scroll", "direction", "up"),
            CommandCase("scroll up", "scroll", "direction", "up"),
            CommandCase("ارجع ورا", "back"),
            CommandCase("go back", "back"),
            CommandCase("الشاشة الرئيسية", "home"),
            CommandCase("go home", "home"),

            // Q&A / RAG / Compound commands must NOT be hijacked by single-shot router
            CommandCase("ازاي اعمل تطبيق اندرويد بالكوتلن؟", null),
            CommandCase("How to fine-tune FunctionGemma for mobile actions?", null)
        )

        var passed = 0
        for (c in suite) {
            val actual = ActionIntentClassifier.tryFastDeterministicRoute(c.prompt)
            if (c.expectedTool == null) {
                assertNull("Expected null (non-hijack) for '${c.prompt}'", actual)
            } else {
                assertEquals("Tool mismatch for '${c.prompt}'", c.expectedTool, actual?.tool)
                if (c.expectedArgKey != null && c.expectedArgValue != null) {
                    assertEquals(
                        "Arg '${c.expectedArgKey}' mismatch for '${c.prompt}'",
                        c.expectedArgValue,
                        actual?.args?.get(c.expectedArgKey)
                    )
                }
            }
            passed++
        }
        assertTrue("Suite should evaluate at least 35 tasks", passed >= 35)
    }
}
