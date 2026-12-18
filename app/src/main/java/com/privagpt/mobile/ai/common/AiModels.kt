package com.privagpt.mobile.ai.common

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

@Serializable
data class ToolCallRequest(
    val tool: String,
    val args: Map<String, String> = emptyMap(),
    val rawJson: String = ""
)

data class ChatTurn(val role: String, val content: String) {
    companion object {
        const val USER = "user"
        const val ASSISTANT = "assistant"
    }
}

sealed interface AiStreamEvent {
    data class Token(val delta: String) : AiStreamEvent
    data class ToolCallsDetected(val calls: List<ToolCallRequest>) : AiStreamEvent
    data class Completed(
        val fullText: String,
        val toolCalls: List<ToolCallRequest>,
        val rawText: String = fullText,
        val latencyMs: Long = 0L,
        val tokensPerSec: Double? = null
    ) : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}

/** Only tool calls advertised for this particular request may reach a caller. */
internal fun AiStreamEvent.limitToolCalls(allowed: Set<String>): AiStreamEvent? = when (this) {
    is AiStreamEvent.ToolCallsDetected -> calls.filter { it.tool in allowed }
        .takeIf { it.isNotEmpty() }?.let { AiStreamEvent.ToolCallsDetected(it) }
    is AiStreamEvent.Completed -> copy(toolCalls = toolCalls.filter { it.tool in allowed })
    else -> this
}

enum class LocalModelFormat { GGUF, LITERT_LM }

data class LocalModelInfo(
    val displayName: String,
    val pathOrUri: String,
    val sizeBytes: Long,
    val sizeMb: Int,
    val isValidGguf: Boolean,
    val architecture: String = "unknown",
    val ggufVersion: Int = 0,
    val tensorCount: Long = 0L,
    val entryTierSafe: Boolean = sizeMb <= 500,
    val format: LocalModelFormat = LocalModelFormat.GGUF,
    val isValidLiteRtLm: Boolean = false,
    val liteRtVersion: String? = null,
    val liteRtTextGeneration: Boolean = false
) {
    val isValidLocalModel: Boolean
        get() = when (format) {
            LocalModelFormat.GGUF -> isValidGguf
            LocalModelFormat.LITERT_LM -> isValidLiteRtLm
        }
}

/** One decision produced by the Autopilot model for a single step. */
data class AgentDecision(
    val thought: String,
    val done: Boolean,
    val answer: String?,
    val call: ToolCallRequest?
)

/**
 * Robust extraction of tool calls / replies / agent decisions from LLM text or clipboard JSON.
 * Supports `{"tool":..,"args":{..}}`, `{"name":..,"arguments":..}`, OpenAI `{"function":{..}}`,
 * `{"tool_calls":[..]}`, JSON arrays, fenced ```json blocks and JSON embedded in prose.
 */
object ToolCallParser {

    private val JSON = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val CODE_FENCE_REGEX = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
    private val VALID_TOOL_NAME = Regex("^[A-Za-z][A-Za-z0-9_.-]{0,63}$")
    private val NON_TOOL_NAMES = setOf(
        "none", "null", "no_tool", "noop", "n/a", "reply", "answer", "done", "finish", "respond"
    )

    fun findJsonElements(rawText: String): List<Pair<JsonElement, String>> {
        if (rawText.isBlank()) return emptyList()
        val candidates = LinkedHashSet<String>()
        CODE_FENCE_REGEX.findAll(rawText).forEach { candidates.add(it.groupValues[1].trim()) }
        extractTopLevelJsonBlocks(rawText).forEach { candidates.add(it) }
        candidates.add(rawText.trim())

        return candidates.mapNotNull { candidate ->
            runCatching { JSON.parseToJsonElement(candidate) }.getOrNull()
                ?.takeIf { it is JsonObject || it is JsonArray }
                ?.let { it to candidate }
        }
    }

    fun removeToolJsonFromReply(text: String, toolCalls: List<ToolCallRequest>): String {
        val allowed = toolCalls.map { it.tool }.toSet()
        fun isToolBlock(block: String) = extractToolCalls(block).any { it.tool in allowed }
        val withoutFences = CODE_FENCE_REGEX.replace(text) { match ->
            if (isToolBlock(match.groupValues[1])) "" else match.value
        }
        return findJsonElements(withoutFences).fold(withoutFences) { reply, (_, raw) ->
            if (isToolBlock(raw)) reply.replace(raw, "") else reply
        }.trim()
    }

    fun extractToolCalls(rawText: String): List<ToolCallRequest> {
        for ((el, raw) in findJsonElements(rawText)) {
            val out = mutableListOf<ToolCallRequest>()
            collect(el, raw, out)
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    fun extractReplyText(rawText: String): String? {
        for ((el, _) in findJsonElements(rawText)) {
            val obj = el as? JsonObject ?: continue
            val reply = str(obj["reply"]) ?: str(obj["answer"]) ?: str(obj["message"])
            if (!reply.isNullOrBlank()) return reply.trim()
        }
        return null
    }

    fun parseAgentDecision(rawText: String): AgentDecision? {
        for ((el, raw) in findJsonElements(rawText)) {
            val obj = el as? JsonObject ?: continue
            val thought = (str(obj["thought"]) ?: str(obj["reasoning"]) ?: "").trim()
            val doneEl = obj["done"] as? JsonPrimitive
            val done = doneEl?.booleanOrNull == true || doneEl?.contentOrNull.equals("true", ignoreCase = true)
            val answer = (str(obj["answer"]) ?: str(obj["reply"]))?.trim()
            if (done) return AgentDecision(thought, true, answer, null)

            val calls = mutableListOf<ToolCallRequest>()
            collect(obj, raw, calls)
            if (calls.isNotEmpty()) return AgentDecision(thought, false, answer, calls.first())
            if (!answer.isNullOrBlank() && obj.containsKey("answer")) {
                return AgentDecision(thought, true, answer, null)
            }
        }
        return null
    }

    private fun collect(el: JsonElement, raw: String, out: MutableList<ToolCallRequest>) {
        when (el) {
            is JsonArray -> el.forEach { collect(it, it.toString(), out) }
            is JsonObject -> {
                (el["tool_calls"] as? JsonArray)?.let { arr ->
                    arr.forEach { collect(it, it.toString(), out) }
                    if (out.isNotEmpty()) return
                }
                (el["function"] as? JsonObject)?.let { fn ->
                    add(str(fn["name"]), parseArgs(fn["arguments"]), raw, out)
                    return
                }
                val name = str(el["tool"]) ?: str(el["name"]) ?: str(el["action"])
                val argsEl = el["args"] ?: el["arguments"] ?: el["params"] ?: el["parameters"]
                add(name, parseArgs(argsEl), raw, out)
            }
            else -> Unit
        }
    }

    private fun add(name: String?, args: Map<String, String>, raw: String, out: MutableList<ToolCallRequest>) {
        val n = name?.trim().orEmpty()
        if (n.isEmpty() || n.lowercase(Locale.ROOT) in NON_TOOL_NAMES || !VALID_TOOL_NAME.matches(n)) return
        out.add(ToolCallRequest(tool = n, args = args, rawJson = raw))
    }

    private fun parseArgs(el: JsonElement?): Map<String, String> {
        val obj = when (el) {
            is JsonObject -> el
            is JsonPrimitive -> if (el.isString) {
                runCatching { JSON.parseToJsonElement(el.content) as? JsonObject }.getOrNull()
            } else {
                null
            }
            else -> null
        } ?: return emptyMap()
        return obj.mapValues { (_, v) -> if (v is JsonPrimitive) v.content else v.toString() }
    }

    private fun str(el: JsonElement?): String? = (el as? JsonPrimitive)?.contentOrNull

    private fun extractTopLevelJsonBlocks(text: String): List<String> {
        val blocks = mutableListOf<String>()
        var depth = 0
        var start = -1
        var inString = false
        var escaped = false

        for (i in text.indices) {
            val c = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (inString) continue

            if (c == '{' || c == '[') {
                if (depth == 0) start = i
                depth++
            } else if (c == '}' || c == ']') {
                depth--
                if (depth == 0 && start != -1) {
                    blocks.add(text.substring(start, i + 1))
                    start = -1
                } else if (depth < 0) {
                    depth = 0
                    start = -1
                }
            }
        }
        return blocks
    }
}

/**
 * Incrementally extracts the human-readable `"reply"` value from a JSON object that is still
 * being streamed token-by-token, so constrained-JSON local models still stream nicely in the UI.
 */
object StreamingReplyExtractor {
    private val KEY = Regex("\"(?:reply|answer)\"\\s*:\\s*\"")

    fun extract(partial: String): String? {
        val match = KEY.find(partial) ?: return null
        val sb = StringBuilder()
        var i = match.range.last + 1
        var escaped = false
        while (i < partial.length) {
            val c = partial[i]
            if (escaped) {
                when (c) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> Unit
                    'u' -> {
                        if (i + 4 < partial.length) {
                            partial.substring(i + 1, i + 5).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 4
                        } else {
                            return sb.toString()
                        }
                    }
                    else -> sb.append(c)
                }
                escaped = false
            } else if (c == '\\') {
                escaped = true
            } else if (c == '"') {
                break
            } else {
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
