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
            appendLine(
                "Reply in plain text for normal questions. " +
                    "When the user asks to perform an action on the phone, invoke the single best tool " +
                    "(prefer semantic tools: launch_app, tap_text, scroll, back, home, input_text, read_screen, browser_search, youtube_search, open_url, whatsapp_message; use tap_node coordinates only as last resort). " +
                    "Only launch apps that actually appear in the installed apps list."
            )
            if (mode == PreferredAiMode.LOCAL_GGUF) {
                appendLine("Emit ONE ```json block: {\"tool\":\"<name>\",\"args\":{...}} when calling a tool.")
            }
        }
    }.trim()

}
