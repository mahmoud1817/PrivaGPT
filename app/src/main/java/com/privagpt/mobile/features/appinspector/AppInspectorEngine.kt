package com.privagpt.mobile.features.appinspector

enum class PrivacyCapTag(
    val labelAr: String,
    val permissionSuffixes: List<String>,
    val weight: Int,
    val isHighSensitivity: Boolean = false
) {
    MIC("🎙️ ميكروفون", listOf("RECORD_AUDIO"), 12, false),
    CAMERA("📷 كاميرا", listOf("CAMERA"), 10, false),
    LOCATION("📍 موقع جغرافي", listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"), 12, false),
    BG_LOCATION("🛰️ موقع دائم بالخلفية", listOf("ACCESS_BACKGROUND_LOCATION"), 24, true),
    CONTACTS("👤 جهات اتصال", listOf("READ_CONTACTS", "WRITE_CONTACTS"), 12, false),
    SMS("💬 رسائل SMS", listOf("READ_SMS", "RECEIVE_SMS", "SEND_SMS"), 28, true),
    CALL_LOG("📞 سجل مكالمات", listOf("READ_CALL_LOG", "PROCESS_OUTGOING_CALLS"), 25, true),
    OVERLAY("🪟 الظهور فوق التطبيقات", listOf("SYSTEM_ALERT_WINDOW"), 22, true),
    INSTALLER("📦 تثبيت تطبيقات", listOf("REQUEST_INSTALL_PACKAGES"), 25, true)
}

enum class RiskBand(val labelAr: String) {
    LOW("طبيعي / آمن"),
    MEDIUM("صلاحيات متوسطة"),
    HIGH("حساس / عالي الخطورة")
}

data class InspectedAppSummary(
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
    val tags: List<PrivacyCapTag>,
    val riskScore: Int,
    val riskBand: RiskBand,
    val totalRequestedPermissions: Int,
    val grantedTags: List<PrivacyCapTag> = tags,
    val deniedTags: List<PrivacyCapTag> = emptyList(),
    val totalGrantedPermissions: Int = totalRequestedPermissions
)

/**
 * Pure Kotlin Android permission risk scorer & capability classifier for Permission Inspector.
 * Calibrates risk score and Red HIGH badge strictly based on actually GRANTED runtime permissions.
 */
object AppInspectorEngine {

    fun scorePermissions(
        packageName: String,
        appLabel: String,
        isSystemApp: Boolean,
        requestedPermissions: List<String>,
        grantedPermissions: Collection<String>? = null
    ): InspectedAppSummary {
        val reqNormalized = requestedPermissions.map { it.substringAfterLast('.').uppercase() }.toSet()
        val effectiveGranted = (grantedPermissions ?: requestedPermissions)
            .map { it.substringAfterLast('.').uppercase() }
            .toSet()

        val allRequestedTags = PrivacyCapTag.entries.filter { tag ->
            tag.permissionSuffixes.any { suffix -> suffix in reqNormalized }
        }
        val grantedTags = PrivacyCapTag.entries.filter { tag ->
            tag.permissionSuffixes.any { suffix -> suffix in effectiveGranted }
        }
        val deniedTags = allRequestedTags.filter { it !in grantedTags }

        val rawScore = grantedTags.sumOf { it.weight }
        val clamped = rawScore.coerceIn(0, 100)
        val highSensitivityGrantedCount = grantedTags.count { it.isHighSensitivity }

        // Reserve Red (HIGH) strictly for genuinely risky GRANTED combinations (>= 70 and at least 2 sensitive grants,
        // or >= 70 with dangerous permissions granted). Everyday Camera/Mic/Foreground Location stay Green/Amber!
        val band = when {
            clamped >= 70 && highSensitivityGrantedCount >= 1 -> RiskBand.HIGH
            clamped >= 30 -> RiskBand.MEDIUM
            else -> RiskBand.LOW
        }
        return InspectedAppSummary(
            packageName = packageName,
            appLabel = appLabel.ifBlank { packageName },
            isSystemApp = isSystemApp,
            tags = grantedTags,
            riskScore = clamped,
            riskBand = band,
            totalRequestedPermissions = requestedPermissions.size,
            grantedTags = grantedTags,
            deniedTags = deniedTags,
            totalGrantedPermissions = effectiveGranted.size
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
                (requiredTag == null || requiredTag in app.grantedTags) &&
                (q.isEmpty() || app.appLabel.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }.sortedWith(compareByDescending<InspectedAppSummary> { it.riskScore }.thenBy { it.appLabel.lowercase() })
    }
}
