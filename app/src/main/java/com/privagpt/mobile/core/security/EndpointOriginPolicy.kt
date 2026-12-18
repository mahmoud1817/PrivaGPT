package com.privagpt.mobile.core.security

import java.net.URI
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure JVM policy helpers for binding credentials strictly to normalized endpoint origins
 * (`scheme://host[:port]`) and blocking requests over unencrypted remote HTTP.
 */
object EndpointOriginPolicy {

    fun normalizeOrigin(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return ""
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return ""
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return ""
        if (scheme !in setOf("http", "https") || uri.rawUserInfo != null) return ""
        val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return ""
        val port = uri.port
        if (port == 0 || port > 65535) return ""
        val isDefaultPort = port == -1 ||
            (scheme == "https" && port == 443) ||
            (scheme == "http" && port == 80)
        return if (isDefaultPort) "$scheme://$host" else "$scheme://$host:$port"
    }

    fun sanitizeApiKey(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("Bearer ", ignoreCase = true)) {
            trimmed.substring(7).trim()
        } else {
            trimmed
        }
    }

    fun storageKeyForOrigin(origin: String, prefix: String = "api_key_origin_"): String {
        if (origin.isBlank()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(origin.toByteArray(Charsets.UTF_8))
        val hex = buildString(24) {
            for (i in 0 until 12) {
                val b = digest[i].toInt() and 0xFF
                append("0123456789abcdef"[b ushr 4])
                append("0123456789abcdef"[b and 0x0F])
            }
        }
        return "$prefix$hex"
    }

    // Exact loopback hosts only, mirrored in Android's priva_network_security.xml.
    internal val cleartextHosts = setOf("localhost", "127.0.0.1", "::1")

    fun isCleartextRemote(rawUrl: String): Boolean {
        val origin = normalizeOrigin(rawUrl)
        if (!origin.startsWith("http://")) return false
        val host = URI(origin).host.removeSurrounding("[", "]")
        return host !in cleartextHosts
    }

    fun validateRequestTransport(rawUrl: String): String? = when {
        normalizeOrigin(rawUrl).isBlank() -> "Invalid API endpoint. Use an HTTP(S) address without embedded credentials."
        isCleartextRemote(rawUrl) -> "Use HTTPS for LAN or remote endpoints. HTTP is allowed only for localhost on this device."
        else -> null
    }
}

/**
 * Pure JVM credential store binding API keys to individual normalized endpoint origins.
 * Performs a one-time migration of the legacy single `api_key` entry into the active origin slot.
 */
class OriginCredentialStore(
    private val read: (String) -> String?,
    private val write: (String, String?) -> Unit
) {
    private val lock = Any()

    fun migrateLegacyKeyIfNeeded(activeBaseUrl: String) {
        synchronized(lock) {
            if (read(MIGRATION_SENTINEL_KEY) != null) return
            val legacy = EndpointOriginPolicy.sanitizeApiKey(read(LEGACY_KEY).orEmpty())
            val origin = EndpointOriginPolicy.normalizeOrigin(activeBaseUrl)
            if (legacy.isNotBlank() && origin.isNotBlank()) {
                val targetKey = EndpointOriginPolicy.storageKeyForOrigin(origin)
                if (targetKey.isNotBlank() && read(targetKey).isNullOrBlank()) {
                    write(targetKey, legacy)
                }
            }
            write(LEGACY_KEY, null)
            write(MIGRATION_SENTINEL_KEY, "1")
        }
    }

    fun getKey(url: String): String {
        synchronized(lock) {
            val origin = EndpointOriginPolicy.normalizeOrigin(url)
            val storageKey = EndpointOriginPolicy.storageKeyForOrigin(origin)
            if (storageKey.isBlank()) return ""
            return EndpointOriginPolicy.sanitizeApiKey(read(storageKey).orEmpty())
        }
    }

    fun setKey(url: String, rawKey: String) {
        synchronized(lock) {
            val origin = EndpointOriginPolicy.normalizeOrigin(url)
            val storageKey = EndpointOriginPolicy.storageKeyForOrigin(origin)
            if (storageKey.isBlank()) return
            val clean = EndpointOriginPolicy.sanitizeApiKey(rawKey)
            write(storageKey, clean.takeIf { it.isNotBlank() })
        }
    }

    fun hasKey(url: String): Boolean = getKey(url).isNotBlank()

    fun clearKey(url: String) = setKey(url, "")

    companion object {
        const val LEGACY_KEY = "api_key"
        const val MIGRATION_SENTINEL_KEY = "api_key_origin_migrated_v1"
    }
}
