package com.privagpt.mobile.domain.tools

import kotlin.math.roundToInt

/**
 * Validates and normalizes LLM-produced tool arguments against the registered parameter schema:
 * - rejects calls missing required arguments
 * - converts floats like "540.0" (common LLM output) into proper integers for coordinates/keycodes
 */
object ToolArgValidator {
    private val DELAY_DIGITS_REGEX = Regex("""(\d+(?:\.\d+)?)""")

    private fun parseDelayMinutesValue(raw: String): String {
        val ascii = buildString(raw.length) {
            for (c in raw.trim()) {
                when (c) {
                    in '٠'..'٩' -> append(('0'.code + (c.code - '٠'.code)).toChar())
                    in '۰'..'۹' -> append(('0'.code + (c.code - '۰'.code)).toChar())
                    else -> append(c)
                }
            }
        }.lowercase()
        if (ascii.isEmpty()) return ""
        val num = DELAY_DIGITS_REGEX.find(ascii)?.groupValues?.get(1)?.toDoubleOrNull()
        return when {
            ascii.contains("ساعتين") -> "120"
            ascii.contains("نصف ساع") || ascii.contains("نص ساع") || ascii.contains("half hour") || ascii.contains("half an hour") -> "30"
            ascii.contains("ربع ساع") || ascii.contains("quarter hour") -> "15"
            ascii.contains("دقيقتين") || ascii.contains("دقيقتان") -> "2"
            ascii.contains("ساع") || ascii.contains("hour") || ascii.contains("hr") -> ((num ?: 1.0) * 60.0).roundToInt().toString()
            num != null -> num.roundToInt().toString()
            ascii.contains("دقيق") || ascii.contains("min") || ascii == "a" || ascii == "one" || ascii == "واحدة" -> "1"
            else -> raw.trim()
        }
    }

    private fun normalizeDelayArg(out: MutableMap<String, String>) {
        val existing = out["delayMinutes"]?.trim()
        if (!existing.isNullOrBlank()) {
            out["delayMinutes"] = parseDelayMinutesValue(existing)
            return
        }
        val aliasKey = listOf("delay_minutes", "delay", "minutes", "after_minutes", "in_minutes", "after")
            .firstOrNull { !out[it].isNullOrBlank() }
        if (aliasKey != null) {
            val raw = out.remove(aliasKey).orEmpty()
            val parsed = parseDelayMinutesValue(raw)
            if (parsed.isNotBlank()) out["delayMinutes"] = parsed
        }
    }

    /** Compatibility is scoped to known built-in parameters; never guess other args. */
    fun canonicalizeBuiltinArgs(tool: String?, args: Map<String, String>): Map<String, String> {
        return when (tool) {
            "whatsapp_message", "telegram_message", "send_message" -> {
                val out = args.toMutableMap()
                if (tool == "send_message" && out["app"].isNullOrBlank()) {
                    val appAlias = listOf("platform", "service", "application", "packageName", "package_name")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (appAlias != null) out["app"] = appAlias
                }
                if (out["target"].isNullOrBlank()) {
                    val alias = listOf("contact", "recipient", "to", "name", "chat", "phone", "person", "user")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["target"] = alias
                }
                if (out["target"].isNullOrBlank() && tool == "telegram_message") {
                    out["target"] = "saved messages"
                }
                if (out["message"].isNullOrBlank()) {
                    val alias = listOf("text", "body", "msg", "content")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["message"] = alias
                }
                normalizeDelayArg(out)
                out
            }
            "launch_app" -> {
                val out = args.toMutableMap()
                val canonical = out["packageName"]?.trim()
                val aliasKeys = listOf("package_name", "app", "app_name", "appName", "name", "package")
                val foundAliases = aliasKeys.mapNotNull { k -> out[k]?.trim()?.takeIf(String::isNotBlank)?.let { k to it } }
                if (foundAliases.isNotEmpty()) {
                    val distinctValues = foundAliases.map { it.second }.distinct()
                    foundAliases.forEach { out.remove(it.first) }
                    when {
                        distinctValues.size > 1 -> out.remove("packageName")
                        canonical.isNullOrBlank() -> out["packageName"] = distinctValues.first()
                        canonical == distinctValues.first() -> Unit
                        else -> out.remove("packageName") // conflict, required-argument validation refuses it
                    }
                }
                normalizeDelayArg(out)
                out
            }
            "tap_text" -> {
                val out = args.toMutableMap()
                if (out["text"].isNullOrBlank()) {
                    val alias = listOf("label", "target", "button", "name", "element", "query")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["text"] = alias
                }
                out
            }
            "input_text" -> {
                val out = args.toMutableMap()
                if (out["text"].isNullOrBlank()) {
                    val alias = listOf("value", "message", "content", "input", "query")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["text"] = alias
                }
                out
            }
            "make_call" -> {
                val out = args.toMutableMap()
                if (out["target"].isNullOrBlank()) {
                    val alias = listOf("contact", "name", "phone", "number", "recipient", "to", "person")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["target"] = alias
                }
                normalizeDelayArg(out)
                out
            }
            "manage_task" -> {
                val out = args.toMutableMap()
                if (out["title"].isNullOrBlank()) {
                    val alias = listOf("task", "text", "name", "description", "content")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["title"] = alias
                }
                if (out["priority"].isNullOrBlank()) {
                    val alias = listOf("quadrant", "urgency", "level")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["priority"] = alias
                }
                val rawAct = (out["action"] ?: out["op"] ?: out["operation"]).orEmpty().trim().lowercase()
                out["action"] = when {
                    rawAct in setOf("list", "show", "get", "view", "عرض", "قائمة") -> "list"
                    rawAct in setOf("complete", "done", "finish", "check", "انهاء", "مكتمل", "تم") -> "complete"
                    rawAct in setOf("delete", "remove", "cancel", "حذف", "مسح") -> "delete"
                    rawAct.isBlank() && out["title"].isNullOrBlank() -> "list"
                    else -> "add"
                }
                out
            }
            "browser_search", "youtube_search" -> {
                val out = args.toMutableMap()
                if (out["query"].isNullOrBlank()) {
                    val alias = listOf("q", "search", "keyword", "text", "topic")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["query"] = alias
                }
                if (out["folder"].isNullOrBlank()) {
                    val folderAlias = listOf("dir", "directory", "path", "save_folder", "folder_name", "subfolder")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (folderAlias != null) out["folder"] = folderAlias
                }
                normalizeDelayArg(out)
                out
            }
            "open_url" -> {
                val out = args.toMutableMap()
                if (out["url"].isNullOrBlank()) {
                    val alias = listOf("link", "uri", "href", "website", "address")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (alias != null) out["url"] = alias
                }
                if (out["folder"].isNullOrBlank()) {
                    val folderAlias = listOf("dir", "directory", "path", "save_folder", "folder_name", "subfolder")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (folderAlias != null) out["folder"] = folderAlias
                }
                if (out["afterAction"].isNullOrBlank()) {
                    val fmt = (out["format"] ?: out["convert_to"] ?: out["export"] ?: out["save_as"]).orEmpty().trim().lowercase()
                    val wantsPdf = fmt == "pdf" ||
                        out["to_pdf"].equals("true", true) ||
                        out["save_pdf"].equals("true", true) ||
                        !out["folder"].isNullOrBlank()
                    if (wantsPdf) out["afterAction"] = "pdf"
                }
                normalizeDelayArg(out)
                out
            }
            "save_screen_pdf" -> {
                val out = args.toMutableMap()
                if (out["folder"].isNullOrBlank()) {
                    val folderAlias = listOf("dir", "directory", "path", "save_folder", "folder_name", "subfolder")
                        .firstNotNullOfOrNull { out[it]?.takeIf(String::isNotBlank) }
                    if (folderAlias != null) out["folder"] = folderAlias
                }
                out
            }
            "scroll" -> {
                val out = args.toMutableMap()
                if (out["direction"].isNullOrBlank()) {
                    val alias = out["dir"]?.takeIf(String::isNotBlank)
                    if (alias != null) out["direction"] = alias
                }
                out["direction"] = when (out["direction"]?.trim()?.lowercase()) {
                    "تحت", "لتحت", "أسفل", "اسفل", "لأسفل", "لاسفل" -> "down"
                    "فوق", "لفوق", "أعلى", "اعلى", "لأعلى", "لاعلى" -> "up"
                    "يمين", "لليمين" -> "right"
                    "يسار", "شمال", "لليسار", "للشمال" -> "left"
                    else -> out["direction"].orEmpty()
                }
                out
            }
            else -> args
        }
    }


    fun normalize(specs: List<ToolParamSpec>, args: Map<String, String>): Result<Map<String, String>> {
        val out = args.mapValues { it.value.trim() }.toMutableMap()

        val missing = specs.filter { it.required && out[it.name].isNullOrBlank() }.map { it.name }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("Missing required argument(s): ${missing.joinToString()}"))
        }

        for (spec in specs) {
            if (spec.type != "integer") continue
            val value = out[spec.name] ?: continue
            if (value.isBlank()) {
                out.remove(spec.name)
                continue
            }
            val number = value.toDoubleOrNull()
                ?: return Result.failure(
                    IllegalArgumentException("Argument '${spec.name}' must be an integer (got '$value')")
                )
            out[spec.name] = number.roundToInt().toString()
        }
        return Result.success(out)
    }
}
