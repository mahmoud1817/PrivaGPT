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
    private val DANGEROUS_ARG_CHARS = listOf(
        ";", "&&", "||", "|", "`", "$(", "$", "&", "<", ">", "\u0000", "\n", "\r"
    )
    private val PROTECTED_TARGET_KEYWORDS = listOf(
        "com.hihonor.",
        "com.huawei.",
        "pm uninstall",
        "pm disable",
        "pm clear",
        "cmd package uninstall",
        "cmd package disable",
        "rm -rf /",
        "rm -r",
        "reboot",
        "svc power shutdown"
    )
    private val ALLOWED_URI_SCHEMES = setOf("https", "http", "mailto", "geo", "tel")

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
        checkQuoteContext(trimmed)?.let { reason ->
            return Result.failure(IllegalArgumentException(reason))
        }
        return checkSafetyGuardrails(trimmed)
    }

    fun validateUriTemplate(template: String): Result<Unit> {
        val trimmed = template.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("URI template cannot be empty"))
        }
        if (trimmed.contains('\r') || trimmed.contains('\n') || trimmed.contains('\u0000')) {
            return Result.failure(IllegalArgumentException("URI template contains illegal control characters"))
        }
        if (!trimmed.contains(':')) {
            return Result.failure(IllegalArgumentException("URI template must include an explicit allowed scheme"))
        }
        val scheme = trimmed.substringBefore(':').lowercase(Locale.ROOT)
        if (scheme !in ALLOWED_URI_SCHEMES) {
            return Result.failure(
                IllegalArgumentException("Blocked URI scheme '$scheme'; allowed schemes: https, http, mailto, geo, tel")
            )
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

        checkSafetyGuardrails(rendered).onFailure { return Result.failure(it) }
        return Result.success(rendered)
    }

    fun renderSafeUri(template: String, args: Map<String, String>): Result<String> {
        validateUriTemplate(template).onFailure { return Result.failure(it) }
        val placeholders = extractPlaceholders(template)
        for (key in placeholders) {
            if (!args.containsKey(key)) {
                return Result.failure(IllegalArgumentException("Missing required argument '$key'"))
            }
        }
        val rendered = PLACEHOLDER_REGEX.replace(template.trim()) { match ->
            val key = match.groupValues[1]
            URLEncoder.encode(args[key].orEmpty(), StandardCharsets.UTF_8.name())
                .replace("+", "%20")
        }.trim()
        if (!rendered.contains(':') || rendered.contains('\r') || rendered.contains('\n') || rendered.contains('\u0000')) {
            return Result.failure(IllegalArgumentException("Rendered URI is invalid"))
        }
        val scheme = rendered.substringBefore(':').lowercase(Locale.ROOT)
        if (scheme !in ALLOWED_URI_SCHEMES) {
            return Result.failure(
                IllegalArgumentException("Blocked URI scheme '$scheme'; allowed schemes: https, http, mailto, geo, tel")
            )
        }
        return Result.success(rendered)
    }

    private fun checkQuoteContext(template: String): String? {
        val matchStarts = PLACEHOLDER_REGEX.findAll(template).associateBy { it.range.first }
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < template.length) {
            val match = matchStarts[i]
            if (match != null) {
                val prevChar = template.getOrNull(match.range.first - 1)
                val nextChar = template.getOrNull(match.range.last + 1)
                if (inSingle || inDouble || prevChar == '\'' || prevChar == '"' || nextChar == '\'' || nextChar == '"') {
                    return "Do not wrap {{placeholder}} in quotes; ShellSanitizer quotes arguments automatically"
                }
                i = match.range.last + 1
                continue
            }
            val c = template[i]
            when {
                c == '\\' && !inSingle && i + 1 < template.length -> i += 2
                c == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    i++
                }
                c == '"' && !inSingle -> {
                    inDouble = !inDouble
                    i++
                }
                else -> i++
            }
        }
        if (inSingle || inDouble) {
            return "Command template contains unclosed quotes"
        }
        return null
    }

    private fun checkSafetyGuardrails(command: String): Result<Unit> {
        val normalized = command.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
        val unquotedNormalized = command
            .replace("'", "")
            .replace("\"", "")
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()
        if (PROTECTED_TARGET_KEYWORDS.any { normalized.contains(it) || unquotedNormalized.contains(it) }) {
            return Result.failure(
                IllegalArgumentException("Template violates device safety guardrail (protected Honor/system package)")
            )
        }
        return Result.success(Unit)
    }

    private fun posixSingleQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }
}
