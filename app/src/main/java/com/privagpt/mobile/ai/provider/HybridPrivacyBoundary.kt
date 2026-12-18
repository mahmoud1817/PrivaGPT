package com.privagpt.mobile.ai.provider

import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.perception.PrivacyRedactor

/** Conservative auto-routing only. Explicit Cloud mode and approved image handoff remain separate. */
internal object HybridPrivacyBoundary {
    internal enum class Target { LOCAL, CLOUD, LOCAL_REQUIRED, IMAGE_REVIEW_REQUIRED, ROUTE_CHANGED, NOT_CONFIGURED }

    fun containsPrivateMaterial(
        screenAttached: Boolean,
        localExcerpts: String,
        prompt: String,
        recentTurns: List<String>
    ): Boolean {
        if (screenAttached || localExcerpts.isNotBlank()) return true
        return PrivacyRedactor.redactText(prompt).second ||
            recentTurns.any { PrivacyRedactor.redactText(it).second }
    }

    data class Decision(val target: Target, val explanation: HybridRouteExplanation)

    fun decide(
        privateMaterial: Boolean,
        imageAttached: Boolean,
        preferLocal: Boolean,
        localConfigured: Boolean,
        cloudConfigured: Boolean,
        requiredBackend: PreferredAiMode? = null,
        localOnly: Boolean = false
    ): Decision {
        val target = select(privateMaterial, imageAttached, preferLocal, localConfigured, cloudConfigured,
            requiredBackend, localOnly)
        val explanation = when (target) {
            Target.LOCAL -> when {
                localOnly -> HybridRouteExplanation.DEVICE_FOR_LOCAL_ONLY
                privateMaterial -> HybridRouteExplanation.DEVICE_FOR_PRIVACY
                preferLocal || requiredBackend == PreferredAiMode.LOCAL_GGUF ->
                    HybridRouteExplanation.DEVICE_BY_PREFERENCE
                else -> HybridRouteExplanation.DEVICE_NO_PROVIDER
            }
            Target.CLOUD -> if (localConfigured) HybridRouteExplanation.CLOUD_ABOVE_LOCAL_BUDGET
                else HybridRouteExplanation.CLOUD_NO_LOCAL_MODEL
            Target.LOCAL_REQUIRED -> if (localOnly) HybridRouteExplanation.BLOCKED_LOCAL_ONLY
                else HybridRouteExplanation.BLOCKED_PRIVATE
            Target.IMAGE_REVIEW_REQUIRED -> HybridRouteExplanation.BLOCKED_IMAGE
            Target.ROUTE_CHANGED -> HybridRouteExplanation.BLOCKED_RETRY
            Target.NOT_CONFIGURED -> HybridRouteExplanation.UNCONFIGURED
        }
        return Decision(target, explanation)
    }

    fun select(
        privateMaterial: Boolean,
        imageAttached: Boolean,
        preferLocal: Boolean,
        localConfigured: Boolean,
        cloudConfigured: Boolean,
        requiredBackend: PreferredAiMode? = null,
        localOnly: Boolean = false
    ): Target {
        if (localOnly) {
            if (imageAttached) return Target.IMAGE_REVIEW_REQUIRED
            if (requiredBackend == PreferredAiMode.CLOUD_OPENAI) return Target.ROUTE_CHANGED
            return if (localConfigured) Target.LOCAL else Target.LOCAL_REQUIRED
        }
        if (imageAttached) return Target.IMAGE_REVIEW_REQUIRED
        if (requiredBackend == PreferredAiMode.CLOUD_OPENAI && privateMaterial) return Target.ROUTE_CHANGED
        if (privateMaterial) return if (localConfigured) Target.LOCAL else Target.LOCAL_REQUIRED
        // Replaying a recorded local run is safe only if local is still explicitly configured.
        if (requiredBackend == PreferredAiMode.LOCAL_GGUF) {
            return if (localConfigured) Target.LOCAL else Target.ROUTE_CHANGED
        }
        val current = when {
            preferLocal && localConfigured -> Target.LOCAL
            cloudConfigured -> Target.CLOUD
            localConfigured -> Target.LOCAL
            else -> Target.NOT_CONFIGURED
        }
        if (requiredBackend == null) return current
        return if (requiredBackend == PreferredAiMode.CLOUD_OPENAI && current == Target.CLOUD) current
            else Target.ROUTE_CHANGED
    }
}
