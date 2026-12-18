package com.privagpt.mobile.domain.tools

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Safely renders custom shell and Intent-URI tool templates with `{{arg}}` placeholders.
 * Enforces strict escaping and blocks command injection & Honor/system-package tampering.
 */
object ShellSanitizer {

    private val PLACEHOLDER_REGEX = Regex("""\{\{\s*([A-Za-z0-9_]+)\s*\}\}""")
    private val DANGEROUS_ARG_CHARS = listOf(";", "&&", "||", "|", "`", "$(", "\n", "\r")
    private val PROTECTED_TARGET_KEYWORDS = listOf(
        "com.hihonor.",
        "com.huawei.",
        "pm uninstall",
        "pm disable",
        "rm -rf /",
        "reboot"
    )

    fun extractPlaceholders(template: String): List<String> =
        PLACEHOLDER_REGEX.findAll(template)
            .map { it.groupValues[1] }
            .distinct()
            .toList()

    fun validateTemplate(template: String): Result<Unit> {
        val trimmed = template.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Command template cannot be empty"))
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if (PROTECTED_TARGET_KEYWORDS.any { lower.contains(it) }) {
            return Result.failure(IllegalArgumentException("Template violates device safety guardrail (protected Honor/system package)"))
        }
        return Result.success(Unit)
    }

    fun renderSafeCommand(template: String, args: Map<String, String>): Result<String> {
        validateTemplate(template).onFailure { return Result.failure(it) }

        val placeholders = extractPlaceholders(template)
        for (key in placeholders) {
            val rawVal = args[key]
                ?: return Result.failure(IllegalArgumentException("Missing required argument '$key'"))
            if (DANGEROUS_ARG_CHARS.any { rawVal.contains(it) }) {
                return Result.failure(IllegalArgumentException("Argument '$key' contains blocked shell metacharacters"))
            }
        }

        val rendered = PLACEHOLDER_REGEX.replace(template) { match ->
            val key = match.groupValues[1]
            val value = args[key].orEmpty()
            posixSingleQuote(value)
        }

        return Result.success(rendered)
    }

    fun renderSafeUri(template: String, args: Map<String, String>): Result<String> {
        val placeholders = extractPlaceholders(template)
        for (key in placeholders) {
            if (!args.containsKey(key)) {
                return Result.failure(IllegalArgumentException("Missing required argument '$key'"))
            }
        }
        val rendered = PLACEHOLDER_REGEX.replace(template) { match ->
            val key = match.groupValues[1]
            URLEncoder.encode(args[key].orEmpty(), StandardCharsets.UTF_8.name())
                .replace("+", "%20")
        }
        return Result.success(rendered)
    }

    private fun posixSingleQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }
}
