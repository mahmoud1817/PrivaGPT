package com.privagpt.mobile.core.security

/** Selecting a provider restores the user's own ID, not a bundled model. */
internal object ManualCloudModel {
    fun forProviderSwitch(
        currentUrl: String,
        currentModel: String,
        targetUrl: String,
        savedTargetModel: String?
    ): String {
        val targetOrigin = EndpointOriginPolicy.normalizeOrigin(targetUrl)
        if (targetOrigin.isBlank()) return ""
        val model = if (targetOrigin == EndpointOriginPolicy.normalizeOrigin(currentUrl)) {
            currentModel
        } else {
            savedTargetModel.orEmpty()
        }
        return normalize(targetUrl, model)
    }

    fun normalize(baseUrl: String, model: String): String {
        val trimmed = model.trim()
        return if (GeminiStudioEndpoint.isGoogleOrigin(baseUrl)) {
            trimmed.removePrefix("google/").trim()
        } else trimmed
    }
}
