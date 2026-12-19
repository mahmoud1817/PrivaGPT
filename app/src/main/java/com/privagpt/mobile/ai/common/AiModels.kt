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

    private val CODE_FENCE_REGEX = Regex("""```(?:json|tool_call)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
    private val TOOL_CALL_TAG_REGEX = Regex("""<tool_call>\s*([\s\S]*?)\s*</tool_call>""", RegexOption.IGNORE_CASE)
    private val FUNCTION_GEMMA_TAG_REGEX = Regex(
        """<start_function_call>\s*([\s\S]*?)\s*<end_function_call>""",
        RegexOption.IGNORE_CASE
    )
    private val FUNCTION_GEMMA_CALL_REGEX = Regex(
        """call:([A-Za-z][A-Za-z0-9_.-]{0,63})\s*\{([\s\S]*?)\}"""
    )
    private val PYTHONIC_CALL_REGEX = Regex(
        """\b([A-Za-z][A-Za-z0-9_]{1,40})\s*\(([^()\n]{0,400})\)"""
    )
    private val TRAILING_COMMA_REGEX = Regex(""",\s*([}\]])""")
    private val VALID_TOOL_NAME = Regex("^[A-Za-z][A-Za-z0-9_.-]{0,63}$")
    private val NON_TOOL_NAMES = setOf(
        "none", "null", "no_tool", "noop", "n/a", "reply", "answer", "done", "finish", "respond"
    )
    private val META_OBJECT_KEYS = setOf(
        "tool", "name", "action", "type", "id", "reply", "answer", "thought", "reasoning",
        "done", "plan", "steps", "tool_calls", "function", "args", "arguments", "params", "parameters"
    )
    private val TOOL_NAME_ALIASES = mapOf(
        "open_app" to "launch_app",
        "start_app" to "launch_app",
        "run_app" to "launch_app",
        "open" to "launch_app",
        "schedule_app_open" to "launch_app",
        "schedule_app" to "launch_app",
        "send_whatsapp" to "whatsapp_message",
        "whatsapp" to "whatsapp_message",
        "whatsapp_send" to "whatsapp_message",
        "schedule_whatsapp" to "whatsapp_message",
        "schedule_whatsapp_message" to "whatsapp_message",
        "send_telegram" to "telegram_message",
        "telegram" to "telegram_message",
        "telegram_send" to "telegram_message",
        "schedule_telegram" to "telegram_message",
        "schedule_telegram_message" to "telegram_message",
        "search_web" to "browser_search",
        "web_search" to "browser_search",
        "google_search" to "browser_search",
        "search_google" to "browser_search",
        "search_browser" to "browser_search",
        "schedule_search" to "browser_search",
        "schedule_browser_search" to "browser_search",
        "call" to "make_call",
        "dial" to "make_call",
        "phone_call" to "make_call",
        "call_contact" to "make_call",
        "schedule_call" to "make_call",
        "add_task" to "manage_task",
        "create_task" to "manage_task",
        "new_task" to "manage_task",
        "list_tasks" to "manage_task",
        "complete_task" to "manage_task",
        "delete_task" to "manage_task",
        "task" to "manage_task",
        "todo" to "manage_task",
        "search_youtube" to "youtube_search",
        "play_youtube" to "youtube_search",
        "youtube" to "youtube_search",
        "screenshot" to "take_screenshot",
        "capture_screen" to "take_screenshot",
        "save_pdf" to "save_screen_pdf",
        "screen_pdf" to "save_screen_pdf",
        "click_text" to "tap_text",
        "click" to "tap_text",
        "tap" to "tap_text",
        "press_text" to "tap_text",
        "type_text" to "input_text",
        "type" to "input_text",
        "enter_text" to "input_text",
        "write_text" to "input_text",
        "set_text" to "input_text",
        "go_back" to "back",
        "navigate_back" to "back",
        "press_back" to "back",
        "go_home" to "home",
        "press_home" to "home",
        "home_screen" to "home",
        "get_screen" to "read_screen",
        "inspect_screen" to "read_screen",
        "screen_text" to "read_screen"
    )
    private val KNOWN_CANONICAL_TOOLS = setOf(
        "launch_app", "whatsapp_message", "telegram_message", "send_message",
        "make_call", "manage_task",
        "browser_search", "youtube_search", "open_url", "take_screenshot", "save_screen_pdf",
        "tap_text", "input_text", "scroll", "back", "home", "wait", "read_screen",
        "tap_node", "swipe", "press_key"
    )

    fun canonicalizeToolName(rawName: String): String {
        val trimmed = rawName.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return TOOL_NAME_ALIASES[lower] ?: trimmed
    }

    fun findJsonElements(rawText: String): List<Pair<JsonElement, String>> {
        if (rawText.isBlank()) return emptyList()
        val candidates = LinkedHashSet<String>()
        TOOL_CALL_TAG_REGEX.findAll(rawText).forEach { candidates.add(it.groupValues[1].trim()) }
        CODE_FENCE_REGEX.findAll(rawText).forEach { candidates.add(it.groupValues[1].trim()) }
        extractTopLevelJsonBlocks(rawText).forEach { candidates.add(it) }
        candidates.add(rawText.trim())

        return candidates.mapNotNull { candidate ->
            parseJsonElementLenient(candidate)
                ?.takeIf { it is JsonObject || it is JsonArray }
                ?.let { it to candidate }
        }
    }

    private fun parseJsonElementLenient(candidate: String): JsonElement? {
        runCatching { JSON.parseToJsonElement(candidate) }.getOrNull()?.let { return it }
        val noTrailingComma = TRAILING_COMMA_REGEX.replace(candidate, "$1")
        if (noTrailingComma != candidate) {
            runCatching { JSON.parseToJsonElement(noTrailingComma) }.getOrNull()?.let { return it }
        }
        return null
    }

    fun removeToolJsonFromReply(text: String, toolCalls: List<ToolCallRequest>): String {
        val allowed = toolCalls.map { it.tool }.toSet()
        fun isToolBlock(block: String) = extractToolCalls(block).any { it.tool in allowed }
        var cleaned = FUNCTION_GEMMA_TAG_REGEX.replace(text) { match ->
            if (isToolBlock(match.value)) "" else match.value
        }
        cleaned = TOOL_CALL_TAG_REGEX.replace(cleaned) { match ->
            if (isToolBlock(match.groupValues[1])) "" else match.value
        }
        cleaned = CODE_FENCE_REGEX.replace(cleaned) { match ->
            if (isToolBlock(match.groupValues[1])) "" else match.value
        }
        cleaned = findJsonElements(cleaned).fold(cleaned) { reply, (_, raw) ->
            if (isToolBlock(raw)) reply.replace(raw, "") else reply
        }
        cleaned = FUNCTION_GEMMA_CALL_REGEX.replace(cleaned) { match ->
            if (canonicalizeToolName(match.groupValues[1]) in allowed) "" else match.value
        }
        cleaned = cleaned.replace("<start_function_call>", "").replace("<end_function_call>", "")
        for (call in toolCalls) {
            if (call.rawJson.isNotBlank() && cleaned.contains(call.rawJson)) {
                cleaned = cleaned.replace(call.rawJson, "")
            }
        }
        cleaned = cleaned.replace(Regex("""```(?:json|tool_call)?\s*$""", RegexOption.IGNORE_CASE), "")
        cleaned = cleaned.replace(Regex("""^\s*```(?:json|tool_call)?\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)), "")
        return cleaned.trim()
    }

    fun extractToolCalls(rawText: String): List<ToolCallRequest> {
        if (rawText.isBlank()) return emptyList()
        val gemmaCalls = extractFunctionGemmaCalls(rawText)
        if (gemmaCalls.isNotEmpty()) return gemmaCalls

        for ((el, raw) in findJsonElements(rawText)) {
            val out = mutableListOf<ToolCallRequest>()
            collect(el, raw, out)
            if (out.isNotEmpty()) return out
        }

        val pythonic = extractPythonicCalls(rawText)
        if (pythonic.isNotEmpty()) return pythonic
        return emptyList()
    }

    private fun extractFunctionGemmaCalls(rawText: String): List<ToolCallRequest> {
        if (!rawText.contains("call:", ignoreCase = false)) return emptyList()
        val sources = buildList {
            FUNCTION_GEMMA_TAG_REGEX.findAll(rawText).forEach { add(it.groupValues[1]) }
            if (isEmpty()) add(rawText)
        }
        val out = mutableListOf<ToolCallRequest>()
        for (src in sources) {
            FUNCTION_GEMMA_CALL_REGEX.findAll(src).forEach { match ->
                val name = match.groupValues[1]
                val body = match.groupValues[2].trim()
                val args = parseFunctionGemmaArgs(body)
                add(name, args, match.value, out)
            }
        }
        return out
    }

    private fun parseFunctionGemmaArgs(body: String): Map<String, String> {
        if (body.isBlank()) return emptyMap()
        val args = LinkedHashMap<String, String>()
        var i = 0
        val n = body.length
        while (i < n) {
            while (i < n && (body[i].isWhitespace() || body[i] == ',')) i++
            if (i >= n) break
            val keyStart = i
            while (i < n && body[i] != ':' && body[i] != ',') i++
            if (i >= n || body[i] != ':') break
            val key = body.substring(keyStart, i).trim().trim('"', '\'')
            i++ // skip ':'
            while (i < n && body[i].isWhitespace()) i++
            if (i >= n) break

            val value: String = when {
                body.startsWith("<escape>", i) -> {
                    i += "<escape>".length
                    val endEsc = body.indexOf("<escape>", i)
                    val endCloseEsc = body.indexOf("</escape>", i)
                    val endIdx = when {
                        endEsc >= 0 && endCloseEsc >= 0 -> minOf(endEsc, endCloseEsc)
                        endEsc >= 0 -> endEsc
                        endCloseEsc >= 0 -> endCloseEsc
                        else -> n
                    }
                    val v = body.substring(i, endIdx)
                    i = when {
                        endIdx == endEsc && endEsc >= 0 -> endEsc + "<escape>".length
                        endIdx == endCloseEsc && endCloseEsc >= 0 -> endCloseEsc + "</escape>".length
                        else -> n
                    }
                    v
                }
                body[i] == '"' || body[i] == '\'' -> {
                    val quote = body[i++]
                    val sb = StringBuilder()
                    var escaped = false
                    while (i < n) {
                        val c = body[i++]
                        if (escaped) {
                            sb.append(c)
                            escaped = false
                        } else if (c == '\\') {
                            escaped = true
                        } else if (c == quote) {
                            break
                        } else {
                            sb.append(c)
                        }
                    }
                    sb.toString()
                }
                else -> {
                    val valStart = i
                    while (i < n && body[i] != ',' && body[i] != '}') i++
                    body.substring(valStart, i).trim()
                }
            }
            if (key.isNotBlank()) args[key] = value
        }
        return args
    }

    private fun extractPythonicCalls(rawText: String): List<ToolCallRequest> {
        val out = mutableListOf<ToolCallRequest>()
        PYTHONIC_CALL_REGEX.findAll(rawText).forEach { match ->
            val rawName = match.groupValues[1].trim()
            val canonical = canonicalizeToolName(rawName)
            if (canonical !in KNOWN_CANONICAL_TOOLS) return@forEach
            val body = match.groupValues[2].trim()
            val args = LinkedHashMap<String, String>()
            if (body.isNotEmpty()) {
                val kvRegex = Regex("""([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?:"([^"\\]*(?:\\.[^"\\]*)*)"|'([^'\\]*(?:\\.[^'\\]*)*)'|([^,\s)]+))""")
                val matches = kvRegex.findAll(body).toList()
                if (matches.isNotEmpty()) {
                    for (m in matches) {
                        val k = m.groupValues[1]
                        val v = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
                        args[k] = v
                    }
                } else {
                    val singlePos = body.trim().trim('"', '\'')
                    if (singlePos.isNotBlank() && !singlePos.contains(',')) {
                        val defaultKey = when (canonical) {
                            "launch_app" -> "packageName"
                            "make_call" -> "target"
                            "manage_task" -> "title"
                            "tap_text", "input_text" -> "text"
                            "browser_search", "youtube_search" -> "query"
                            "open_url" -> "url"
                            "scroll" -> "direction"
                            else -> null
                        }
                        if (defaultKey != null) args[defaultKey] = singlePos
                    }
                }
            }
            add(canonical, args, match.value, out)
        }
        return out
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
                val planArr = (el["plan"] as? JsonArray) ?: (el["steps"] as? JsonArray)
                if (planArr != null) {
                    planArr.forEach { collect(it, it.toString(), out) }
                    if (out.isNotEmpty()) return
                }
                (el["tool_calls"] as? JsonArray)?.let { arr ->
                    arr.forEach { collect(it, it.toString(), out) }
                    if (out.isNotEmpty()) return
                }
                (el["function"] as? JsonObject)?.let { fn ->
                    add(str(fn["name"]), parseArgs(fn["arguments"] ?: fn["args"] ?: fn["parameters"]), raw, out)
                    return
                }
                val name = str(el["tool"]) ?: str(el["name"]) ?: str(el["action"])
                val argsEl = el["args"] ?: el["arguments"] ?: el["params"] ?: el["parameters"]
                val parsedArgs = if (argsEl != null) {
                    parseArgs(argsEl)
                } else {
                    // Small models frequently emit flat args: {"tool":"launch_app","packageName":"WhatsApp"}
                    el.entries
                        .filter { (k, _) -> k.lowercase(Locale.ROOT) !in META_OBJECT_KEYS }
                        .associate { (k, v) -> k to if (v is JsonPrimitive) v.content else v.toString() }
                }
                add(name, parsedArgs, raw, out)
            }
            else -> Unit
        }
    }

    private fun add(name: String?, args: Map<String, String>, raw: String, out: MutableList<ToolCallRequest>) {
        val rawTrim = name?.trim().orEmpty()
        if (rawTrim.isEmpty() || rawTrim.lowercase(Locale.ROOT) in NON_TOOL_NAMES || !VALID_TOOL_NAME.matches(rawTrim)) return
        val canonical = canonicalizeToolName(rawTrim)
        out.add(ToolCallRequest(tool = canonical, args = args, rawJson = raw))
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
