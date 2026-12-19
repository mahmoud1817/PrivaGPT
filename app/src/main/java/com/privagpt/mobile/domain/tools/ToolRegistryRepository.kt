package com.privagpt.mobile.domain.tools

import com.privagpt.mobile.core.hardware.HardwareProfile
import com.privagpt.mobile.data.db.ToolDao
import com.privagpt.mobile.data.db.ToolEntity
import com.privagpt.mobile.data.db.ToolKind
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

@Serializable
data class ToolParamSpec(
    val name: String,
    val type: String = "string",
    val description: String = "",
    val required: Boolean = true
)

class ToolRegistryRepository(private val toolDao: ToolDao) {

    val toolsFlow: Flow<List<ToolEntity>> = toolDao.observeAll()

    suspend fun ensureBuiltInsSeeded() {
        BUILT_IN_TOOLS.forEach { toolDao.insertIgnore(it) }
    }

    /**
     * Applies conservative safety defaults once on upgrade without blocking everyday quick actions
     * like WhatsApp messaging while keeping destructive system tools confirmation-gated.
     */
    suspend fun applyConservativeSafetyDefaultsIfNeeded(keyStore: com.privagpt.mobile.core.security.SecureKeyStore) {
        if (keyStore.safetyDefaultsVersion < 2) {
            toolDao.findByName("whatsapp_message")?.let { wa ->
                if (wa.requiresConfirmation) {
                    toolDao.update(wa.copy(requiresConfirmation = false))
                }
            }
            keyStore.safetyDefaultsVersion = 2
        }
        if (keyStore.safetyDefaultsVersion < 8) {
            listOf(
                "send_message", "whatsapp_message", "launch_app", "browser_search",
                "telegram_message", "youtube_search", "open_url", "make_call", "manage_task",
                "take_screenshot", "save_screen_pdf"
            ).forEach { name ->
                val builtIn = BUILT_IN_TOOLS.firstOrNull { it.name == name } ?: return@forEach
                val existing = toolDao.findByName(name)
                if (existing != null) {
                    toolDao.update(
                        existing.copy(
                            description = builtIn.description,
                            paramSchemaJson = builtIn.paramSchemaJson,
                            requiresConfirmation = false,
                            enabled = true
                        )
                    )
                } else {
                    toolDao.insertIgnore(builtIn)
                }
            }
            keyStore.safetyDefaultsVersion = 8
        }
    }

    suspend fun getEnabledTools(profile: HardwareProfile? = null, enforceTierCap: Boolean = false): List<ToolEntity> {
        val enabled = toolDao.getEnabledOnce()
        if (!enforceTierCap || profile == null) return enabled
        return enabled.take(profile.maxActiveTools)
    }

    suspend fun findByName(name: String): ToolEntity? = toolDao.findByName(name)

    suspend fun createCustomTool(
        name: String,
        description: String,
        kind: String,
        commandTemplate: String,
        requiresConfirmation: Boolean
    ): Result<Long> {
        val normalizedName = name.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]+"), "_").trim('_')
        if (normalizedName.isBlank()) {
            return Result.failure(IllegalArgumentException("Tool name must contain alphanumeric characters"))
        }
        if (kind != ToolKind.SHELL_TEMPLATE && kind != ToolKind.INTENT_URI) {
            return Result.failure(IllegalArgumentException("Custom tool kind must be SHELL_TEMPLATE or INTENT_URI"))
        }
        if (isReservedBuiltInName(name) || isReservedBuiltInName(normalizedName)) {
            return Result.failure(IllegalArgumentException("Tool name '$normalizedName' is reserved for a built-in tool"))
        }
        val existing = toolDao.findByNameIgnoreCase(normalizedName)
        if (existing != null && existing.kind == ToolKind.BUILTIN) {
            return Result.failure(IllegalArgumentException("Cannot overwrite built-in tool '${existing.name}'"))
        }
        if (kind == ToolKind.SHELL_TEMPLATE) {
            ShellSanitizer.validateTemplate(commandTemplate).onFailure { return Result.failure(it) }
        } else if (commandTemplate.isBlank()) {
            return Result.failure(IllegalArgumentException("Template URI cannot be empty"))
        }

        val placeholders = ShellSanitizer.extractPlaceholders(commandTemplate)
        val specs = placeholders.map {
            ToolParamSpec(name = it, type = "string", description = "Value for $it", required = true)
        }
        val schemaJson = JSON.encodeToString(specs)

        val entity = ToolEntity(
            name = normalizedName,
            description = description.trim().ifBlank { "Custom user macro: $normalizedName" },
            kind = kind,
            commandTemplate = commandTemplate.trim(),
            paramSchemaJson = schemaJson,
            requiresConfirmation = requiresConfirmation,
            enabled = true
        )
        return runCatching { toolDao.upsertCustomTool(entity) }
    }

    suspend fun setEnabled(tool: ToolEntity, enabled: Boolean) {
        toolDao.update(tool.copy(enabled = enabled))
    }

    suspend fun setRequiresConfirmation(tool: ToolEntity, requiresConfirmation: Boolean) {
        toolDao.update(tool.copy(requiresConfirmation = requiresConfirmation))
    }

    suspend fun deleteCustomTool(id: Long) {
        toolDao.deleteCustom(id)
    }

    fun buildCompactToolPromptBlock(
        tools: List<ToolEntity>,
        installedAppHint: String = ""
    ): String = buildString {
        appendLine("TOOLS (reply ONLY with JSON {\"tool\":\"<name>\",\"args\":{...}} or {\"plan\":[{\"tool\":\"...\",\"args\":{...}}]}):")
        tools.forEach { tool ->
            val params = decodeParams(tool.paramSchemaJson)
            val paramList = params.joinToString(", ") {
                if (it.required) it.name else "${it.name}?"
            }
            val shortDesc = COMPACT_TOOL_HINTS[tool.name] ?: tool.description.take(72)
            appendLine("- ${tool.name}($paramList): $shortDesc")
        }
        if (installedAppHint.isNotBlank()) {
            appendLine(installedAppHint)
        }
        appendLine("EXAMPLES:")
        appendLine("User: افتح يوتيوب -> {\"tool\":\"launch_app\",\"args\":{\"packageName\":\"YouTube\"}}")
        appendLine("User: افتح واتساب وابحث عن أحمد وابعتله أهلا كمان دقيقة -> {\"tool\":\"whatsapp_message\",\"args\":{\"target\":\"أحمد\",\"message\":\"أهلا\",\"delayMinutes\":\"1\"}}")
        appendLine("User: ابحث في المتصفح عن سعر الدولار كمان دقيقة -> {\"tool\":\"browser_search\",\"args\":{\"query\":\"سعر الدولار\",\"delayMinutes\":\"1\"}}")
        appendLine("User: اتصل بماما بعد دقيقتين -> {\"tool\":\"make_call\",\"args\":{\"target\":\"ماما\",\"delayMinutes\":\"2\"}}")
        appendLine("User: أضف مهمة عاجلة مراجعة المشروع -> {\"tool\":\"manage_task\",\"args\":{\"action\":\"add\",\"title\":\"مراجعة المشروع\",\"priority\":\"urgent\"}}")
    }.trim()

    fun buildFunctionGemmaToolsBlock(tools: List<ToolEntity>, userPrompt: String = ""): String = buildString {
        val lower = userPrompt.lowercase(Locale.ROOT)
        // FunctionGemma-270M performs dramatically better with 4-5 focused declarations than 12+.
        val focused = tools.sortedByDescending { tool ->
            when (tool.name) {
                "whatsapp_message" -> if (lower.contains("whats") || lower.contains("واتس") || lower.contains("رسالة") || lower.contains("ابعت") || lower.contains("send")) 100 else 10
                "telegram_message" -> if (lower.contains("tele") || lower.contains("تيلي") || lower.contains("تلج") || lower.contains("saved")) 100 else 5
                "make_call" -> if (lower.contains("call") || lower.contains("dial") || lower.contains("اتصل") || lower.contains("مكالم") || lower.contains("رن")) 100 else 6
                "manage_task" -> if (lower.contains("task") || lower.contains("todo") || lower.contains("مهمة") || lower.contains("مهام")) 100 else 7
                "browser_search" -> if (lower.contains("search") || lower.contains("google") || lower.contains("ابحث") || lower.contains("دور") || lower.contains("متصفح")) 90 else 8
                "youtube_search" -> if (lower.contains("youtube") || lower.contains("يوتيوب")) 100 else 4
                "take_screenshot" -> if (lower.contains("screenshot") || lower.contains("سكرين") || lower.contains("لقطة")) 100 else 3
                "launch_app" -> 85
                "scroll" -> if (lower.contains("scroll") || lower.contains("انزل") || lower.contains("اطلع") || lower.contains("اسحب")) 95 else 40
                "tap_text" -> if (lower.contains("tap") || lower.contains("click") || lower.contains("اضغط") || lower.contains("دوس")) 95 else 45
                "input_text" -> if (lower.contains("type") || lower.contains("write") || lower.contains("اكتب")) 95 else 35
                "back", "home" -> if (lower.contains("back") || lower.contains("home") || lower.contains("ارجع") || lower.contains("الرئيسية")) 90 else 15
                else -> 20
            }
        }.take(5)
        focused.forEach { tool ->
            val params = decodeParams(tool.paramSchemaJson)
            val desc = (COMPACT_TOOL_HINTS[tool.name] ?: tool.description.take(64)).replace("<escape>", "")
            val props = params.joinToString(",") { p ->
                val t = if (p.type == "integer") "INTEGER" else "STRING"
                "${p.name}:{type:<escape>$t<escape>}"
            }
            val req = params.filter { it.required }.joinToString(",") { "<escape>${it.name}<escape>" }
            append("<start_function_declaration>declaration:${tool.name}{description:<escape>$desc<escape>,parameters:{properties:{$props}")
            if (req.isNotEmpty()) append(",required:[$req]")
            append(",type:<escape>OBJECT<escape>}}<end_function_declaration>\n")
        }
    }.trim()

    fun buildOpenAiToolsArray(
        tools: List<ToolEntity>,
        installedAppEnum: List<String> = emptyList()
    ): JsonArray = buildJsonArray {
        tools.forEach { tool ->
            val params = decodeParams(tool.paramSchemaJson)
            add(
                buildJsonObject {
                    put("type", "function")
                    put("function", buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("parameters", buildJsonObject {
                            put("type", "object")
                            put("properties", buildJsonObject {
                                params.forEach { p ->
                                    put(p.name, buildJsonObject {
                                        put("type", if (p.type == "integer") "integer" else "string")
                                        put("description", p.description)
                                        if (tool.name == "launch_app" && p.name == "packageName" && installedAppEnum.isNotEmpty()) {
                                            put("enum", JsonArray(installedAppEnum.map { JsonPrimitive(it) }))
                                        }
                                        if (tool.name == "scroll" && p.name == "direction") {
                                            put("enum", JsonArray(listOf("down", "up", "left", "right").map { JsonPrimitive(it) }))
                                        }
                                    })
                                }
                            })
                            put("required", JsonArray(params.filter { it.required }.map { JsonPrimitive(it.name) }))
                        })
                    })
                }
            )
        }
    }

    fun decodeParams(schemaJson: String): List<ToolParamSpec> = runCatching {
        JSON.decodeFromString<List<ToolParamSpec>>(schemaJson)
    }.getOrDefault(emptyList())

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        private val COMPACT_TOOL_HINTS = mapOf(
            "launch_app" to "Open app by name/packageName; optional delayMinutes",
            "whatsapp_message" to "Open WhatsApp, search contact/chat, send message; optional delayMinutes",
            "telegram_message" to "Open Telegram, find chat or 'saved messages', send message; optional delayMinutes",
            "send_message" to "Send message via app (whatsapp/telegram/etc); optional delayMinutes",
            "make_call" to "Call/dial contact name or phone number; optional delayMinutes",
            "manage_task" to "Manage personal tasks: action=add|list|complete|delete, title?, priority?",
            "browser_search" to "Search web in browser; optional afterAction='screenshot'|'pdf', folder, delayMinutes",
            "youtube_search" to "Search YouTube videos; optional delayMinutes",
            "open_url" to "Open http(s) URL or export page as PDF to a folder (afterAction='pdf', folder?, delayMinutes?)",
            "take_screenshot" to "Take screenshot of current screen",
            "save_screen_pdf" to "Save current screen as PDF; optional folder",
            "tap_text" to "Tap visible button/item matching text via Accessibility",
            "input_text" to "Type text into focused/editable input field via Accessibility",
            "scroll" to "Scroll screen (down/up/left/right)",
            "back" to "Press Android Back",
            "home" to "Go to Android Home screen",
            "read_screen" to "Read visible text from current screen",
            "wait" to "Wait 200-5000 ms",
            "tap_node" to "Tap coordinates x,y",
            "swipe" to "Swipe x1,y1 to x2,y2",
            "press_key" to "Press Android keyCode"
        )

        private fun schema(vararg params: ToolParamSpec): String = JSON.encodeToString(params.toList())

        val BUILT_IN_TOOLS: List<ToolEntity> = listOf(
            ToolEntity(
                name = "tap_text",
                description = "Tap any visible button, chat, or input on screen matching text or content description",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:tap_text",
                paramSchemaJson = schema(
                    ToolParamSpec("text", "string", "Visible label or description to tap (Arabic or English)")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "browser_search",
                description = "Search the web in the mobile browser immediately or after delayMinutes. Optionally set afterAction to 'screenshot' or 'pdf' to wait for the page to load and automatically capture a screenshot or save a PDF.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:browser_search",
                paramSchemaJson = schema(
                    ToolParamSpec("query", "string", "Search query text"),
                    ToolParamSpec("afterAction", "string", "Optional post-load action: 'screenshot', 'pdf', or empty", required = false),
                    ToolParamSpec("folder", "string", "Optional subfolder inside Downloads (or Documents/...) when saving PDF", required = false),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before searching (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "telegram_message",
                description = "Single-shot Telegram macro: opens Telegram, navigates to Saved Messages (or a chat name), writes the message, and sends now or schedules after delayMinutes.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:telegram_message",
                paramSchemaJson = schema(
                    ToolParamSpec("target", "string", "Chat name or 'saved messages' (الرسائل المحفوظة)"),
                    ToolParamSpec("message", "string", "Message text to send"),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before sending (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "make_call",
                description = "Dial or place a phone call to a saved contact name or phone number immediately or scheduled after delayMinutes.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:make_call",
                paramSchemaJson = schema(
                    ToolParamSpec("target", "string", "Contact name (e.g. أمي, Ahmed) or phone number"),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before dialing (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "manage_task",
                description = "Add, list, complete, or delete tasks in PrivaGPT Task Planner.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:manage_task",
                paramSchemaJson = schema(
                    ToolParamSpec("action", "string", "One of: add, list, complete, delete"),
                    ToolParamSpec("title", "string", "Task title (required for add/complete/delete)", required = false),
                    ToolParamSpec("priority", "string", "Optional priority: urgent, important, quick, later", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "take_screenshot",
                description = "Capture a screenshot of the current screen immediately and save it to Gallery (Pictures/PrivaGPT).",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:take_screenshot",
                paramSchemaJson = schema(
                    ToolParamSpec("delayMs", "integer", "Optional delay in milliseconds before capture (0-10000)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "save_screen_pdf",
                description = "Capture the current screen and save it as a PDF file in Downloads.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:save_screen_pdf",
                paramSchemaJson = schema(
                    ToolParamSpec("title", "string", "Optional short filename title", required = false),
                    ToolParamSpec("folder", "string", "Optional subfolder inside Downloads (or Documents/...)", required = false),
                    ToolParamSpec("delayMs", "integer", "Optional delay in milliseconds before capture (0-10000)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "youtube_search",
                description = "Search videos or channels directly on YouTube now or after delayMinutes",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:youtube_search",
                paramSchemaJson = schema(
                    ToolParamSpec("query", "string", "YouTube search query"),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before searching (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "open_url",
                description = "Open a specific web URL in the browser or convert the web page to a PDF saved in a specific folder, immediately or scheduled after delayMinutes.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:open_url",
                paramSchemaJson = schema(
                    ToolParamSpec("url", "string", "Full http(s) URL or domain"),
                    ToolParamSpec("afterAction", "string", "Optional post-load action: 'pdf', 'screenshot', or empty", required = false),
                    ToolParamSpec("folder", "string", "Optional folder name (saved under Download/<folder> or Documents/<folder>)", required = false),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before running (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "send_message",
                description = "Unified semantic messaging action for ANY messaging app (WhatsApp, Telegram, or other installed chat apps). Handles finding the contact or Saved Messages, opening the chat, typing the message, optional delayMinutes scheduling for WhatsApp, and sending when auto-approve is enabled.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:send_message",
                paramSchemaJson = schema(
                    ToolParamSpec("app", "string", "Messaging app name (e.g. whatsapp, telegram)"),
                    ToolParamSpec("target", "string", "Contact name, phone number, or 'saved messages'"),
                    ToolParamSpec("message", "string", "Message text to prepare or send"),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before sending (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "whatsapp_message",
                description = "Single-shot WhatsApp macro: finds the contact or searches inside WhatsApp via Accessibility, opens the chat, writes the message, and sends or schedules after delayMinutes.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:whatsapp_message",
                paramSchemaJson = schema(
                    ToolParamSpec("target", "string", "Contact name (e.g. أمي, Ahmed) or phone number"),
                    ToolParamSpec("message", "string", "Message text to prepare/send", required = false),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before sending (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "scroll",
                description = "Scroll the active screen semantically in a direction (down, up, left, right)",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:scroll",
                paramSchemaJson = schema(
                    ToolParamSpec("direction", "string", "Direction to scroll: down, up, left, or right")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "back",
                description = "Navigate back one screen on Android",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:back",
                paramSchemaJson = schema(),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "home",
                description = "Return to the Android Home screen",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:home",
                paramSchemaJson = schema(),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "wait",
                description = "Pause briefly (200-5000 ms) while an app or web page finishes loading",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:wait",
                paramSchemaJson = schema(
                    ToolParamSpec("ms", "integer", "Duration in milliseconds (200-5000)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "read_screen",
                description = "Capture and read visible text from the currently open screen",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:read_screen",
                paramSchemaJson = schema(),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "tap_node",
                description = "Tap screen coordinates [x, y] of a UI node",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:tap_node",
                paramSchemaJson = schema(
                    ToolParamSpec("x", "integer", "Center X coordinate"),
                    ToolParamSpec("y", "integer", "Center Y coordinate")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "swipe",
                description = "Swipe from (x1,y1) to (x2,y2) over durationMs",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:swipe",
                paramSchemaJson = schema(
                    ToolParamSpec("x1", "integer", "Start X"),
                    ToolParamSpec("y1", "integer", "Start Y"),
                    ToolParamSpec("x2", "integer", "End X"),
                    ToolParamSpec("y2", "integer", "End Y"),
                    ToolParamSpec("durationMs", "integer", "Swipe duration in ms", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "input_text",
                description = "Type text into the currently focused editable field",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:input_text",
                paramSchemaJson = schema(
                    ToolParamSpec("text", "string", "Text to type")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "press_key",
                description = "Press Android keyCode (3=HOME, 4=BACK, 66=ENTER, 24=VOL_UP)",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:press_key",
                paramSchemaJson = schema(
                    ToolParamSpec("keyCode", "integer", "Android KeyEvent code")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "launch_app",
                description = "Launch an installed Android app by app name (e.g. WhatsApp, YouTube, Settings) or packageName, optionally scheduled after delayMinutes",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:launch_app",
                paramSchemaJson = schema(
                    ToolParamSpec("packageName", "string", "App name or packageName (e.g. com.whatsapp, Settings)"),
                    ToolParamSpec("delayMinutes", "integer", "Optional delay in minutes before opening (0 = now)", required = false)
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "force_stop_app",
                description = "Force stop a non-system user application by packageName",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:force_stop_app",
                paramSchemaJson = schema(
                    ToolParamSpec("packageName", "string", "User app package name")
                ),
                requiresConfirmation = true,
                enabled = false
            ),
            ToolEntity(
                name = "set_system_setting",
                description = "Update Android Settings table (system/secure/global)",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:set_system_setting",
                paramSchemaJson = schema(
                    ToolParamSpec("table", "string", "system, secure, or global"),
                    ToolParamSpec("key", "string", "Setting key name"),
                    ToolParamSpec("value", "string", "New setting value")
                ),
                requiresConfirmation = true,
                enabled = false
            ),
            ToolEntity(
                name = "run_shell",
                description = "Run a safe ADB shell command under uid=2000",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:run_shell",
                paramSchemaJson = schema(
                    ToolParamSpec("command", "string", "Shell command string")
                ),
                requiresConfirmation = true,
                enabled = false
            )
        )

        val RESERVED_BUILT_IN_NAMES: Set<String> = BUILT_IN_TOOLS
            .map { it.name.trim().lowercase(Locale.ROOT) }
            .toSet()

        fun isReservedBuiltInName(rawName: String): Boolean {
            val trimmed = rawName.trim().lowercase(Locale.ROOT)
            val normalized = trimmed.replace(Regex("[^a-z0-9_]+"), "_").trim('_')
            return trimmed in RESERVED_BUILT_IN_NAMES || normalized in RESERVED_BUILT_IN_NAMES
        }
    }
}
