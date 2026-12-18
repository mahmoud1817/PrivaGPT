package com.privagpt.mobile.features.assistanttrigger

import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal sealed interface FloatingScreenCapture {
    data class Found(val snapshot: ScreenSnapshot) : FloatingScreenCapture
    enum class Unavailable(val arabic: String, val english: String) : FloatingScreenCapture {
        ACCESSIBILITY("فعّل خدمة إمكانية الوصول لبريفا، ثم ارجع إلى التطبيق المطلوب وأعد الطلب.",
            "Enable PrivaGPT Accessibility, return to the intended app, and try again."),
        BLOCKED("قراءة محتوى هذا التطبيق محظورة في إعدادات الخصوصية.",
            "Privacy settings block screen reading in this app."),
        NO_TEXT("لا يوجد نص ظاهر يمكن قراءته من النافذة الحالية. إذا كان المحتوى صورة، جرّب دائرة البحث.",
            "No readable text is exposed by the current window. If it is an image, try Circle to Search.")
    }

    companion object {
        suspend fun read(
            ownPackage: String, blockedPackages: Set<String>, yieldedPopup: Boolean = false
        ): FloatingScreenCapture =
            withContext(Dispatchers.IO) {
                val service = PrivaAccessibilityService.instance.value
                    ?: return@withContext Unavailable.ACCESSIBILITY
                val raw = try {
                    service.captureSnapshot(
                        redactSensitive = true, customBlockedPackages = blockedPackages,
                        assistantForegroundOnly = true, yieldedAssistantPopup = yieldedPopup
                    )
                } catch (_: SecurityException) {
                    return@withContext Unavailable.ACCESSIBILITY
                } catch (_: IllegalStateException) {
                    return@withContext Unavailable.NO_TEXT
                }
                if (PrivaAccessibilityService.instance.value !== service) return@withContext Unavailable.ACCESSIBILITY
                if (raw?.blockedApp == true) return@withContext Unavailable.BLOCKED
                FloatingScreenText.sanitize(raw, ownPackage)?.let { Found(it) } ?: Unavailable.NO_TEXT
            }
    }
}
