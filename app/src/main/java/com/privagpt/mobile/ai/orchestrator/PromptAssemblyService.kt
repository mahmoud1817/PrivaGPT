package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ReplyLanguageCleaner
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.PromptInjectionGuard

/** Pure prompt formatting. The orchestrator remains responsible for collecting approved inputs. */
internal object PromptAssemblyService {
    fun contextBlock(ragContext: String, compactScreen: String?): String {
        val screenContext = compactScreen?.takeIf { it.isNotBlank() }
            ?.let(PromptInjectionGuard::wrapUntrustedScreen).orEmpty()
        return listOf(ragContext, screenContext).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    fun stepPrompt(userPrompt: String, stepHistory: List<String>): String = if (stepHistory.isEmpty()) {
        userPrompt
    } else {
        buildString {
            appendLine("ORIGINAL_USER_GOAL: $userPrompt")
            appendLine("EXECUTED_STEPS_SO_FAR:")
            stepHistory.forEach { appendLine("- $it") }
            append("Inspect the updated untrusted screen above. If the goal is achieved, reply concisely in Arabic or English with NO tool calls. Otherwise invoke ONLY the single next tool needed. Browser, YouTube, and URL navigation are not completion by themselves: inspect the loaded screen and return the useful visible result before finishing.")
        }
    }

    fun systemPrompt(
        hasTools: Boolean,
        mode: PreferredAiMode,
        hasUntrustedScreen: Boolean,
        userPrompt: String,
        appLanguageTag: String
    ): String = buildString {
        val targetLang = ReplyLanguageCleaner.detectPromptLanguage(userPrompt, appLanguageTag)
        val askedTranslation = ReplyLanguageCleaner.userAskedForTranslation(userPrompt)
        val langPolicy = when {
            askedTranslation -> "Follow the user's requested language cleanly."
            targetLang == "ar" -> "Reply ONLY in natural Arabic. Do NOT add English translations or parenthetical notes such as '(بالإنجليزية: ...)' or '(In English: ...)'."
            else -> "Reply ONLY in clear English. Do NOT append translations or parenthetical notes in other languages."
        }
        if (!hasTools && !hasUntrustedScreen) {
            append("You are PrivaGPT. Answer directly and concisely. $langPolicy")
            return@buildString
        }
        if (!hasTools && mode == PreferredAiMode.LOCAL_GGUF) {
            append("You are PrivaGPT, a concise assistant. $langPolicy")
            if (hasUntrustedScreen) {
                append("\n")
                append(PromptInjectionGuard.UNTRUSTED_SCREEN_POLICY)
            }
            return@buildString
        }
        appendLine("You are PrivaGPT, a fast local-first Android OS AI Assistant.")
        appendLine("Answer clearly and concisely. $langPolicy")
        if (hasUntrustedScreen) {
            appendLine(PromptInjectionGuard.UNTRUSTED_SCREEN_POLICY)
        }
        if (hasTools) {
            if (mode == PreferredAiMode.LOCAL_GGUF) {
                appendLine(
                    "If the user asks a normal question, reply briefly in plain text. " +
                        "If the user asks for an Android action (open app, send/schedule WhatsApp or Telegram, make/schedule a phone call, manage tasks, search web/YouTube, tap, type, scroll, screenshot), " +
                        "do NOT explain — Emit ONE ```json block ONLY: " +
                        "{\"tool\":\"<name>\",\"args\":{...}} for a single tool, or " +
                        "{\"plan\":[{\"tool\":\"...\",\"args\":{...}},...]} for multi-step UI tasks. " +
                        "Use delayMinutes for any delayed/scheduled task (e.g. 'كمان دقيقة' -> delayMinutes:\"1\"). " +
                        "Use whatsapp_message/telegram_message ONCE for messaging, make_call for calls, manage_task for to-dos, browser_search for web search, launch_app to open apps."
                )
            } else {
                appendLine(
                    "Reply in plain text for normal questions. " +
                        "When the user asks to perform an action or multi-step task, plan using high-level functional tools " +
                        "(send_message, whatsapp_message, telegram_message, make_call, manage_task, browser_search, youtube_search, open_url, take_screenshot, save_screen_pdf, launch_app, tap_text, input_text, scroll, back, home, read_screen; tap_node only as last resort). " +
                        "PREFER ONE functional call or a compact multi-step plan instead of step-by-step UI clicking. " +
                        "Pass delayMinutes for any scheduled/delayed action (WhatsApp, Telegram, calls, browser/YouTube search, app open). " +
                        "For ANY messaging request (WhatsApp, Telegram, Saved Messages, etc.), use send_message(app, target, message, delayMinutes?) or whatsapp_message/telegram_message ONCE — never launch_app + tap_text + input_text. " +
                        "For multi-step tasks (e.g. search then screenshot/PDF), emit ALL steps in ONE turn as multiple tool calls or ONE JSON plan: " +
                        "{\"plan\":[{\"tool\":\"browser_search\",\"args\":{\"query\":\"...\"}},{\"tool\":\"take_screenshot\",\"args\":{}}]}. " +
                        "Only launch apps that actually appear in the installed apps list."
                )
            }
        }
    }.trim()

}
