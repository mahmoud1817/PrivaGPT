package com.privagpt.mobile.ai.orchestrator

import com.privagpt.mobile.ai.common.ToolCallParser
import com.privagpt.mobile.ai.common.ToolCallRequest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/**
 * Functional/Semantic multi-step plan support for BOTH cloud models (Gemini Flash) and
 * small on-device models (1B-4B GGUF / LiteRT).
 *
 * Instead of running an expensive, brittle per-click UI loop (5-6 LLM round-trips), the model
 * emits ONE compact functional plan — either multiple OpenAI tool_calls in one turn, or a
 * JSON object `{"plan": [{"tool":"...","args":{...}}, ...]}`.
 *
 * Kotlin executes every step deterministically with smart waits between steps, and only
 * re-enters the model if a step actually fails (single-step semantic recovery).
 */
internal object SemanticPlan {

    private val COMPOUND_INDICATORS = Regex(
        """(?:\band\s+then\b|\bthen\b|\bafter\s+that\b|\bثم\b|\bوبعدها\b|\bوبعد\s+كده\b|\bوياخد\b|\bوخد\b|\bواحفظ\b|\bوابعت\b|\bوارسل\b|\bوقول\b|\bوصوّر\b|\bوصور\b)""",
        RegexOption.IGNORE_CASE
    )

    fun looksCompound(prompt: String): Boolean = COMPOUND_INDICATORS.containsMatchIn(prompt.trim())

    /**
     * Normalizes a list of tool calls returned by the provider (or parsed from a `{"plan":[...]}`
     * JSON block in text) into a clean ordered execution queue.
     */
    fun extractExecutionQueue(
        detectedCalls: List<ToolCallRequest>,
        completedText: String,
        allowedTools: Set<String>
    ): List<ToolCallRequest> {
        val raw = if (detectedCalls.isNotEmpty()) {
            detectedCalls
        } else {
            parsePlanFromText(completedText)
        }
        return raw.filter { allowedTools.isEmpty() || it.tool in allowedTools }
    }

    /**
     * Extracts a `{"plan": [...]}` or raw JSON array `[...]` of functional steps from model output.
     * Falls back to ToolCallParser.extractToolCalls for single-call formats.
     */
    fun parsePlanFromText(rawText: String): List<ToolCallRequest> {
        if (rawText.isBlank()) return emptyList()
        for ((el, _) in ToolCallParser.findJsonElements(rawText)) {
            if (el is JsonObject) {
                val planArr = el["plan"] as? JsonArray ?: el["steps"] as? JsonArray
                if (planArr != null) {
                    val out = mutableListOf<ToolCallRequest>()
                    planArr.forEach { item ->
                        val obj = item as? JsonObject ?: return@forEach
                        val tool = ((obj["tool"] ?: obj["name"] ?: obj["action"]) as? JsonPrimitive)?.contentOrNull?.trim()
                            ?: return@forEach
                        val argsEl = (obj["args"] ?: obj["arguments"] ?: obj["params"]) as? JsonObject
                        val args = argsEl?.mapValues { (_, v) ->
                            if (v is JsonPrimitive) v.content else v.toString()
                        }.orEmpty()
                        if (tool.isNotBlank()) {
                            out += ToolCallRequest(tool = tool, args = args, rawJson = obj.toString())
                        }
                    }
                    if (out.isNotEmpty()) return out
                }
            }
        }
        return ToolCallParser.extractToolCalls(rawText)
    }

    /**
     * Decides how long to wait after executing [currentTool] before moving to [nextTool] in a
     * deterministic multi-step plan (so e.g. a browser page or app loads before a screenshot/tap).
     */
    fun transitionDelayMs(currentTool: String, nextTool: String?): Long {
        if (nextTool == null) return 0L
        val cur = currentTool.lowercase(Locale.ROOT)
        val next = nextTool.lowercase(Locale.ROOT)
        return when {
            cur in setOf("browser_search", "open_url", "youtube_search") &&
                next in setOf("take_screenshot", "save_screen_pdf", "read_screen") -> 2_600L
            cur == "launch_app" && next in setOf("tap_text", "input_text", "read_screen", "take_screenshot", "save_screen_pdf") -> 1_100L
            cur in setOf("launch_app", "browser_search", "youtube_search", "open_url") -> 750L
            else -> 350L
        }
    }

    /**
     * A step should stop the autonomous loop immediately only if it is the entire single-shot
     * plan (no queued steps remaining) and the user prompt is not a compound multi-step request.
     */
    fun shouldFinishAfterQueue(
        queueSize: Int,
        allSucceeded: Boolean,
        lastTool: String,
        singleShotTools: Set<String>
    ): Boolean {
        if (!allSucceeded) return false
        if (queueSize > 1) return true
        return lastTool in singleShotTools
    }
}
