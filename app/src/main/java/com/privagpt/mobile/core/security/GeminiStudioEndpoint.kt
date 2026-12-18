package com.privagpt.mobile.core.security

import java.net.URI

/** Google runs this compatibility endpoint; it is not an OpenAI origin. */
internal object GeminiStudioEndpoint {
    const val ORIGIN = "https://generativelanguage.googleapis.com"
    const val BASE_URL = "$ORIGIN/v1beta/openai"
    const val OPENROUTER_ORIGIN = "https://openrouter.ai"

    fun isGoogleOrigin(url: String): Boolean = EndpointOriginPolicy.normalizeOrigin(url) == ORIGIN

    fun isGeminiKey(key: String): Boolean = key.startsWith("AIza") || key.startsWith("AQ.")

    /** Accept common Google base URLs, but never copy query credentials or arbitrary REST paths. */
    fun compatibilityBase(url: String): String? {
        if (!isGoogleOrigin(url)) return null
        val input = url.trim().let { if ("://" in it) it else "https://$it" }
        val uri = runCatching { URI(input) }.getOrNull() ?: return null
        if (uri.rawQuery != null || uri.rawFragment != null) return null
        return BASE_URL.takeIf {
            uri.rawPath.orEmpty().trimEnd('/') in setOf("", "/v1", "/v1beta", "/v1beta/openai", "/v1beta/openai/chat/completions")
        }
    }
}
