package com.privagpt.mobile.features.devkit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.UUID

data class JwtDecoded(
    val headerPretty: String,
    val payloadPretty: String,
    val expiresIso: String?
)

/**
 * Pure Kotlin Developer Swiss-Knife tools (JSON, JWT, Base64, URL, SHA/MD5, Epoch, UUID, Regex).
 */
object DevSwissKnifeEngine {

    private val prettyJsonSerializer = Json { prettyPrint = true }
    private val compactJsonSerializer = Json { prettyPrint = false }
    private val relaxedJson = Json { isLenient = true; ignoreUnknownKeys = true }

    fun prettyJson(raw: String): Result<String> = runCatching {
        val el = relaxedJson.parseToJsonElement(raw.trim())
        prettyJsonSerializer.encodeToString(JsonElement.serializer(), el)
    }

    fun minifyJson(raw: String): Result<String> = runCatching {
        val el = relaxedJson.parseToJsonElement(raw.trim())
        compactJsonSerializer.encodeToString(JsonElement.serializer(), el)
    }

    fun decodeJwt(jwt: String): Result<JwtDecoded> = runCatching {
        val parts = jwt.trim().split('.')
        require(parts.size >= 2) { "JWT must have header.payload(.signature)" }
        val decoder = Base64.getUrlDecoder()
        val headerStr = String(decoder.decode(padBase64(parts[0])), Charsets.UTF_8)
        val payloadStr = String(decoder.decode(padBase64(parts[1])), Charsets.UTF_8)

        val headerPretty = prettyJson(headerStr).getOrDefault(headerStr)
        val payloadPretty = prettyJson(payloadStr).getOrDefault(payloadStr)
        val expSec = runCatching {
            relaxedJson.parseToJsonElement(payloadStr).jsonObject["exp"]?.jsonPrimitive?.longOrNull
        }.getOrNull()
        val expIso = expSec?.let { epochToIso(it) }
        JwtDecoded(headerPretty, payloadPretty, expIso)
    }

    private fun padBase64(raw: String): String {
        val mod = raw.length % 4
        return if (mod == 0) raw else raw + "=".repeat(4 - mod)
    }

    fun encodeBase64(raw: String): String =
        Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))

    fun decodeBase64(encoded: String): Result<String> = runCatching {
        String(Base64.getDecoder().decode(encoded.trim()), Charsets.UTF_8)
    }

    fun urlEncode(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    fun urlDecode(raw: String): Result<String> = runCatching { URLDecoder.decode(raw, "UTF-8") }

    fun hashHex(algorithm: String, input: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun epochToIso(epochValue: Long): String {
        val instant = if (kotlin.math.abs(epochValue) < 100_000_000_000L) {
            Instant.ofEpochSecond(epochValue)
        } else {
            Instant.ofEpochMilli(epochValue)
        }
        return instant.toString()
    }

    fun generateUuid(): String = UUID.randomUUID().toString()

    fun testRegex(pattern: String, sampleText: String): Result<List<String>> = runCatching {
        Regex(pattern).findAll(sampleText).map { it.value }.toList()
    }
}
