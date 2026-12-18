package com.privagpt.mobile.features.appinspector

enum class PrivacyCapTag(val labelAr: String, val permissionSuffixes: List<String>, val weight: Int) {
    MIC("🎙️ ميكروفون", listOf("RECORD_AUDIO"), 22),
    CAMERA("📷 كاميرا", listOf("CAMERA"), 18),
    LOCATION("📍 موقع جغرافي", listOf("ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "ACCESS_COARSE_LOCATION"), 20),
    SMS("💬 رسائل SMS", listOf("READ_SMS", "RECEIVE_SMS", "SEND_SMS"), 25),
    CONTACTS("👤 جهات اتصال", listOf("READ_CONTACTS", "WRITE_CONTACTS"), 18),
    CALL_LOG("📞 سجل مكالمات", listOf("READ_CALL_LOG", "PROCESS_OUTGOING_CALLS"), 22),
    OVERLAY("🪟 الظهور فوق التطبيقات", listOf("SYSTEM_ALERT_WINDOW"), 18),
    INSTALLER("📦 تثبيت تطبيقات", listOf("REQUEST_INSTALL_PACKAGES"), 20)
}

enum class RiskBand(val labelAr: String) {
    LOW("منخفض الخطورة"),
    MEDIUM("متوسط الصلاحيات"),
    HIGH("حساس / عالي الصلاحيات")
}

data class InspectedAppSummary(
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
    val tags: List<PrivacyCapTag>,
    val riskScore: Int,
    val riskBand: RiskBand,
    val totalRequestedPermissions: Int
)

/**
 * Pure Kotlin Android permission risk scorer & capability classifier for App Privacy Inspector.
 */
object AppInspectorEngine {

    fun scorePermissions(
        packageName: String,
        appLabel: String,
        isSystemApp: Boolean,
        requestedPermissions: List<String>
    ): InspectedAppSummary {
        val normalized = requestedPermissions.map { it.substringAfterLast('.').uppercase() }
        val matchedTags = PrivacyCapTag.entries.filter { tag ->
            tag.permissionSuffixes.any { suffix -> suffix in normalized }
        }
        val rawScore = matchedTags.sumOf { it.weight } + if (isSystemApp) 0 else 0
        val clamped = rawScore.coerceIn(0, 100)
        val band = when {
            clamped >= 48 -> RiskBand.HIGH
            clamped >= 18 -> RiskBand.MEDIUM
            else -> RiskBand.LOW
        }
        return InspectedAppSummary(
            packageName = packageName,
            appLabel = appLabel.ifBlank { packageName },
            isSystemApp = isSystemApp,
            tags = matchedTags,
            riskScore = clamped,
            riskBand = band,
            totalRequestedPermissions = requestedPermissions.size
        )
    }

    fun filterApps(
        apps: List<InspectedAppSummary>,
        query: String,
        requiredTag: PrivacyCapTag?,
        highRiskOnly: Boolean,
        includeSystem: Boolean
    ): List<InspectedAppSummary> {
        val q = query.trim().lowercase()
        return apps.filter { app ->
            (includeSystem || !app.isSystemApp) &&
                (!highRiskOnly || app.riskBand == RiskBand.HIGH) &&
                (requiredTag == null || requiredTag in app.tags) &&
                (q.isEmpty() || app.appLabel.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }.sortedWith(compareByDescending<InspectedAppSummary> { it.riskScore }.thenBy { it.appLabel.lowercase() })
    }
}
