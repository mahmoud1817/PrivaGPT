package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ModelRole
import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import java.util.Locale

/** Canonical selection for a prompt; no provider is selected or called by this policy. */
internal object RequestRoutingEngine {
    data class Route(val mode: PreferredAiMode) {
        val isLocalPrimary: Boolean get() = mode == PreferredAiMode.LOCAL_GGUF
    }

    fun resolve(
        requestedMode: PreferredAiMode, role: ModelRole?, hasAssignedLocalModel: Boolean
    ): Route = Route(role?.resolveMode(requestedMode, hasAssignedLocalModel) ?: requestedMode)

    fun wantsRagNotes(includeRag: Boolean, userPrompt: String): Boolean =
        includeRag && (!ActionIntentClassifier.looksLikeActionRequest(userPrompt) || looksLikeExplicitRagQuery(userPrompt))

    fun wantsTools(isLocalPrimary: Boolean, includeTools: Boolean, userPrompt: String): Boolean =
        includeTools && (!isLocalPrimary || ActionIntentClassifier.looksLikeActionRequest(userPrompt))

    private fun looksLikeExplicitRagQuery(prompt: String): Boolean {
        val lower = prompt.lowercase(Locale.ROOT)
        return lower.contains("rag") || lower.contains("note") || lower.contains("ملاحظ") ||
            lower.contains("مدون") || lower.contains("ملف") || lower.contains("حفظ") || lower.contains("saved")
    }

    private val LOCAL_TOOL_PRIORITY = listOf(
        "launch_app",
        "whatsapp_message",
        "telegram_message",
        "make_call",
        "manage_task",
        "browser_search",
        "youtube_search",
        "send_message",
        "tap_text",
        "input_text",
        "open_url",
        "scroll",
        "back",
        "home",
        "read_screen",
        "take_screenshot",
        "save_screen_pdf",
        "wait",
        "tap_node",
        "swipe",
        "press_key"
    ).withIndex().associate { it.value to it.index }

    fun filterCompactToolsForLocal(
        tools: List<ToolEntity>,
        userPrompt: String,
        hasScreen: Boolean
    ): List<ToolEntity> {
        val lower = userPrompt.lowercase(Locale.ROOT)
        val wantsLowLevelUi = hasScreen || lower.contains("tap") || lower.contains("swipe") ||
            lower.contains("press") || lower.contains("اضغط") || lower.contains("دوس") || lower.contains("اسحب")
        return tools.filter { tool ->
            if (tool.kind != ToolKind.BUILTIN) return@filter true
            when (tool.name) {
                "launch_app", "send_message", "whatsapp_message", "telegram_message",
                "make_call", "manage_task",
                "browser_search", "youtube_search", "open_url", "take_screenshot",
                "save_screen_pdf", "tap_text", "input_text", "scroll", "back", "home", "read_screen" -> true
                "tap_node", "swipe", "press_key", "wait" -> wantsLowLevelUi
                else -> true
            }
        }.sortedBy { LOCAL_TOOL_PRIORITY[it.name] ?: 99 }
    }
}
