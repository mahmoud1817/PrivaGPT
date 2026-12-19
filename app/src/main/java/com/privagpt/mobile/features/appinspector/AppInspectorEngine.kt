package com.privagpt.mobile.features.appinspector

enum class PrivacyCapTag(
    val labelAr: String,
    val labelEn: String,
    val permissionSuffixes: List<String>
) {
    CAMERA("📷 الكاميرا", "📷 Camera", listOf("CAMERA")),
    MIC("🎙️ الميكروفون", "🎙️ Microphone", listOf("RECORD_AUDIO")),
    LOCATION("📍 الموقع", "📍 Location", listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION")),
    BG_LOCATION("🛰️ الموقع بالخلفية", "🛰️ Background Location", listOf("ACCESS_BACKGROUND_LOCATION")),
    FILES(
        "📁 الملفات والوسائط",
        "📁 Files & Media",
        listOf(
            "READ_EXTERNAL_STORAGE",
            "WRITE_EXTERNAL_STORAGE",
            "MANAGE_EXTERNAL_STORAGE",
            "READ_MEDIA_IMAGES",
            "READ_MEDIA_VIDEO",
            "READ_MEDIA_AUDIO"
        )
    ),
    CONTACTS("👤 جهات الاتصال", "👤 Contacts", listOf("READ_CONTACTS", "WRITE_CONTACTS")),
    SMS("💬 الرسائل (SMS)", "💬 SMS", listOf("READ_SMS", "RECEIVE_SMS", "SEND_SMS")),
    CALL_LOG("📞 سجل المكالمات", "📞 Call Log", listOf("READ_CALL_LOG", "PROCESS_OUTGOING_CALLS")),
    OVERLAY("🪟 الظهور فوق التطبيقات", "🪟 Display Over Apps", listOf("SYSTEM_ALERT_WINDOW")),
    INSTALLER("📦 تثبيت التطبيقات", "📦 Install Apps", listOf("REQUEST_INSTALL_PACKAGES"));

    fun localizedLabel(isAr: Boolean): String = if (isAr) labelAr else labelEn
}

data class InspectedAppSummary(
    val packageName: String,
    val appLabel: String,
    val isSystemApp: Boolean,
    val grantedTags: List<PrivacyCapTag>,
    val totalGrantedPermissions: Int,
    val totalRequestedPermissions: Int
)

/**
 * Pure Kotlin Android permission classifier for Permission Inspector.
 * Presents neutral, factual granted runtime permissions (`GRANTED`) only — no arbitrary numeric risk scores or alarmist labels.
 */
object AppInspectorEngine {

    fun inspectPermissions(
        packageName: String,
        appLabel: String,
        isSystemApp: Boolean,
        requestedPermissions: List<String>,
        grantedPermissions: Collection<String>
    ): InspectedAppSummary {
        val effectiveGranted = grantedPermissions
            .map { it.substringAfterLast('.').uppercase() }
            .toSet()

        val grantedTags = PrivacyCapTag.entries.filter { tag ->
            tag.permissionSuffixes.any { suffix -> suffix in effectiveGranted }
        }

        return InspectedAppSummary(
            packageName = packageName,
            appLabel = appLabel.ifBlank { packageName },
            isSystemApp = isSystemApp,
            grantedTags = grantedTags,
            totalGrantedPermissions = effectiveGranted.size,
            totalRequestedPermissions = requestedPermissions.size
        )
    }

    fun filterApps(
        apps: List<InspectedAppSummary>,
        query: String,
        requiredTag: PrivacyCapTag?,
        onlyWithGrantedCapabilities: Boolean = false,
        includeSystem: Boolean = false
    ): List<InspectedAppSummary> {
        val q = query.trim().lowercase()
        return apps.filter { app ->
            (includeSystem || !app.isSystemApp) &&
                (!onlyWithGrantedCapabilities || app.grantedTags.isNotEmpty()) &&
                (requiredTag == null || requiredTag in app.grantedTags) &&
                (q.isEmpty() || app.appLabel.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }.sortedWith(
            compareByDescending<InspectedAppSummary> { it.grantedTags.size }
                .thenBy { it.appLabel.lowercase() }
        )
    }

    fun formatGrantedCountLabel(count: Int, isAr: Boolean): String = if (isAr) {
        when (count) {
            0 -> "لا توجد صلاحيات ممنوحة"
            1 -> "صلاحية واحدة ممنوحة"
            2 -> "صلاحيتان ممنوحتان"
            in 3..10 -> "$count صلاحيات ممنوحة"
            else -> "$count صلاحية ممنوحة"
        }
    } else {
        when (count) {
            0 -> "No granted permissions"
            1 -> "1 granted permission"
            else -> "$count granted permissions"
        }
    }
}
