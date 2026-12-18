package com.privagpt.mobile.features.apitester

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

data class ParsedCurlRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: String
)

/**
 * Pure Kotlin cURL parser/builder, header-block parser, and JSON body formatter.
 */
object ApiHttpTesterEngine {

    private val prettyJson = Json { prettyPrint = true }
    private val relaxedJson = Json { isLenient = true; ignoreUnknownKeys = true }

    fun parseHeadersBlock(rawHeaders: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        rawHeaders.lines().forEach { line ->
            val clean = line.trim()
            val colon = clean.indexOf(':')
            if (colon > 0) {
                val k = clean.substring(0, colon).trim()
                val v = clean.substring(colon + 1).trim()
                if (k.isNotEmpty()) map[k] = v
            }
        }
        return map
    }

    fun formatHeadersBlock(headers: Map<String, String>): String =
        headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }

    fun tokenizeShellArgs(command: String): List<String> {
        val normalized = command.replace("\\\r\n", " ").replace("\\\n", " ").trim()
        val tokens = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var escaped = false

        for (ch in normalized) {
            when {
                escaped -> {
                    cur.append(ch)
                    escaped = false
                }
                ch == '\\' && quote != '\'' -> escaped = true
                quote != null -> {
                    if (ch == quote) quote = null else cur.append(ch)
                }
                ch == '\'' || ch == '"' -> quote = ch
                ch.isWhitespace() -> {
                    if (cur.isNotEmpty()) {
                        tokens += cur.toString()
                        cur.clear()
                    }
                }
                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) tokens += cur.toString()
        return tokens
    }

    fun parseCurlCommand(rawCurl: String): ParsedCurlRequest {
        val tokens = tokenizeShellArgs(rawCurl)
        var method: String? = null
        var url = ""
        val headers = linkedMapOf<String, String>()
        val bodyParts = mutableListOf<String>()

        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            when {
                t.equals("curl", ignoreCase = true) -> Unit
                (t == "-X" || t == "--request") && i + 1 < tokens.size -> {
                    method = tokens[++i].uppercase()
                }
                (t == "-H" || t == "--header") && i + 1 < tokens.size -> {
                    val hdr = tokens[++i]
                    val idx = hdr.indexOf(':')
                    if (idx > 0) headers[hdr.substring(0, idx).trim()] = hdr.substring(idx + 1).trim()
                }
                (t == "-d" || t == "--data" || t == "--data-raw" || t == "--data-binary") && i + 1 < tokens.size -> {
                    bodyParts += tokens[++i]
                }
                t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true) -> {
                    url = t
                }
            }
            i++
        }

        val finalBody = bodyParts.joinToString("\n")
        val finalMethod = method ?: if (finalBody.isNotEmpty()) "POST" else "GET"
        return ParsedCurlRequest(finalMethod, url, headers, finalBody)
    }

    fun toCurlCommand(method: String, url: String, headers: Map<String, String>, body: String): String =
        buildString {
            append("curl -X ${method.uppercase()} \"${url.trim()}\"")
            headers.forEach { (k, v) ->
                append(" \\\n  -H \"$k: $v\"")
            }
            if (body.isNotBlank() && method.uppercase() != "GET") {
                append(" \\\n  -d '${body.replace("'", "'\"'\"'")}'")
            }
        }

    fun prettyBodyIfJson(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return rawBody
        return runCatching {
            val el = relaxedJson.parseToJsonElement(trimmed)
            prettyJson.encodeToString(JsonElement.serializer(), el)
        }.getOrDefault(rawBody)
    }
}
