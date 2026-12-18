package com.privagpt.mobile.ai.provider

/** Structural decisions only. No prompt, endpoint, data, or model values in this presentation model. */
enum class HybridRouteExplanation {
    DEVICE_FOR_PRIVACY,
    DEVICE_FOR_TOOL_PLANNING,
    DEVICE_FOR_LOCAL_ONLY,
    DEVICE_BY_PREFERENCE,
    DEVICE_NO_PROVIDER,
    CLOUD_NO_LOCAL_MODEL,
    CLOUD_ABOVE_LOCAL_BUDGET,
    BLOCKED_PRIVATE,
    BLOCKED_TOOL_PLANNING,
    BLOCKED_LOCAL_ONLY,
    BLOCKED_IMAGE,
    BLOCKED_RETRY,
    UNCONFIGURED
}
