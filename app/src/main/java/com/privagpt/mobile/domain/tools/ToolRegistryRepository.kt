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
        appendLine("AVAILABLE TOOLS (emit strict JSON {\"tool\":\"<name>\",\"args\":{...}} when calling a tool):")
        tools.forEach { tool ->
            val params = decodeParams(tool.paramSchemaJson)
            val paramList = params.joinToString(", ") { "${it.name}:${it.type}" }
            appendLine("- ${tool.name}($paramList): ${tool.description}")
        }
        if (installedAppHint.isNotBlank()) {
            appendLine(installedAppHint)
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
                description = "Search the web in the mobile browser immediately",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:browser_search",
                paramSchemaJson = schema(
                    ToolParamSpec("query", "string", "Search query text")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "youtube_search",
                description = "Search videos or channels directly on YouTube",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:youtube_search",
                paramSchemaJson = schema(
                    ToolParamSpec("query", "string", "YouTube search query")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "open_url",
                description = "Open a specific web URL in the browser",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:open_url",
                paramSchemaJson = schema(
                    ToolParamSpec("url", "string", "Full http(s) URL or domain")
                ),
                requiresConfirmation = false,
                enabled = true
            ),
            ToolEntity(
                name = "whatsapp_message",
                description = "Send a WhatsApp message to a contact name or phone number.",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:whatsapp_message",
                paramSchemaJson = schema(
                    ToolParamSpec("target", "string", "Contact name or phone number"),
                    ToolParamSpec("message", "string", "Message text to send", required = false)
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
                description = "Launch an installed Android app by app name (e.g. WhatsApp, YouTube, Settings) or packageName",
                kind = ToolKind.BUILTIN,
                commandTemplate = "builtin:launch_app",
                paramSchemaJson = schema(
                    ToolParamSpec("packageName", "string", "App name or packageName (e.g. com.whatsapp, Settings)")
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
