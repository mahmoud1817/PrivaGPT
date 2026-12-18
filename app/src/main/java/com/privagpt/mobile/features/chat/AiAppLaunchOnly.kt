package com.privagpt.mobile.features.chat

import java.util.Locale

/** An installed-app launcher command, never a model route or a text handoff. */
internal object AiAppLaunchOnly {
    enum class Target(val packageName: String, val label: String) {
        CHATGPT("com.openai.chatgpt", "ChatGPT"),
        GEMINI("com.google.android.apps.bard", "Gemini")
    }

    sealed interface Command {
        data class Open(val target: Target) : Command
        data object NoHandoff : Command
    }

    private val open = Regex("""^(?:(?:ممكن|please) )?(?:افتح|شغل|open|launch|start) +(?:لي |the )?(?:تطبيق |ابلكيشن )?(.+)$""")
    private val aliases = mapOf(
        "chatgpt" to Target.CHATGPT, "chat gpt" to Target.CHATGPT,
        "شات جي بي تي" to Target.CHATGPT, "شات جي بيتي" to Target.CHATGPT,
        "تشات جي بي تي" to Target.CHATGPT, "تشات جي بيتي" to Target.CHATGPT,
        "gemini" to Target.GEMINI, "google gemini" to Target.GEMINI, "جيميني" to Target.GEMINI,
        "جيميناي" to Target.GEMINI, "جيمينى" to Target.GEMINI, "جيمناي" to Target.GEMINI,
        "الجيمناي" to Target.GEMINI, "جميني" to Target.GEMINI
    )
    private val handingOff = Regex("""^(?:(?:please|ممكن) )?(?:send|share|paste|ask|ابعت|ابعث|ارسل|شارك|الصق|اسال|اطلب|قول|قل|خلي)\s""")

    fun parse(prompt: String): Command? {
        val text = prompt.trim().lowercase(Locale.ROOT).replace('إ', 'ا').replace('أ', 'ا')
            .replace(Regex("""\s+"""), " ").trimEnd('.', '!', '؟', '?')
        val targetText = open.matchEntire(text)?.groupValues?.get(1)?.removeSuffix(" app")
        if (targetText != null) {
            aliases[targetText]?.let { return Command.Open(it) }
            if (aliases.keys.any { targetText.startsWith("$it ") || targetText.startsWith("$it،") ||
                    targetText.startsWith("$it,") || targetText.startsWith("$it:") ||
                    targetText.startsWith("$it!") || targetText.startsWith("$it.") }) {
                return Command.NoHandoff
            }
        }
        val handoffVerb = handingOff.find(text)
        if (handoffVerb != null) {
            val rest = text.substring(handoffVerb.range.last + 1)
            val target = aliases.keys.any { name ->
                val alias = Regex.escape(name)
                Regex("""^(?:(?:to|from|من) )?$alias(?![\p{L}\p{N}])""").containsMatchIn(rest) ||
                    Regex("""(?:^|\s)(?:(?:to|in|into|with|الى|الي|في|مع|من|ل) +|ل)$alias(?:$|[.!؟!?])""").containsMatchIn(rest)
            }
            if (target) return Command.NoHandoff
        }
        return null
    }
}
