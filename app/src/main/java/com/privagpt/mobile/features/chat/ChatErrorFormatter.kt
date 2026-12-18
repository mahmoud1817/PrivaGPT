package com.privagpt.mobile.features.chat

import com.privagpt.mobile.core.hardware.PreferredAiMode
import com.privagpt.mobile.core.privacy.PrivacyTransportBlockedException
import java.util.Locale

/**
 * Pure Kotlin error classifier & bilingual formatter for Chat provider failures.
 * Turns raw HTTP JSON errors (401/429/404/timeouts) into concise, actionable Arabic/English guidance.
 */
object ChatErrorFormatter {

    fun formatProviderError(
        rawError: String,
        mode: PreferredAiMode,
        baseUrl: String,
        model: String,
        isArabic: Boolean = true
    ): String {
        val configured = baseUrl.trim().trimEnd('/')
        val cleaned = rawError.trim().removePrefix("Error:").trim().let {
            if (configured.isNotEmpty()) it.replace(configured, "[endpoint]", ignoreCase = true) else it
        }
        val lower = cleaned.lowercase(Locale.ROOT)
        val modelLabel = model.ifBlank { if (isArabic) "النموذج النشط" else "active model" }

        return when {
            cleaned == PrivacyTransportBlockedException.MESSAGE -> if (isArabic) {
                "⚠️ الوضع المحلي فقط منع محاولة الاتصال."
            } else {
                "⚠️ " + PrivacyTransportBlockedException.MESSAGE
            }
            lower.contains("401") ||
                lower.contains("unauthorized") ||
                lower.contains("missing authentication") ||
                lower.contains("invalid api key") ||
                lower.contains("api key is empty") ||
                lower.contains("no api key") -> {
                if (isArabic) {
                    "⚠️ مفتاح السحابة (API Key) غير مضبوط أو غير صالح لـ $modelLabel.\n" +
                        "• افتح تبويب النظام ← المحرك (Engine) لإدخال المفتاح، أو حوّل إلى الوضع المحلي (دون اتصال)."
                } else {
                    "⚠️ Cloud API key is missing or invalid for $modelLabel.\n" +
                        "• Open System → AI Engine to set your key, or switch to Local (Offline)."
                }
            }
            lower.contains("402") ||
                lower.contains("insufficient") ||
                lower.contains("quota") ||
                lower.contains("billing") ||
                lower.contains("credits") -> {
                if (isArabic) {
                    "⚠️ رصيد الحساب السحابي غير كافٍ أو انتهت الحصة لـ $modelLabel.\n" +
                        "• اختر نموذجاً مجانياً أو مفتاحاً آخر من النظام ← المحرك، أو استخدم الوضع المحلي."
                } else {
                    "⚠️ Cloud quota or credits exhausted for $modelLabel.\n" +
                        "• Pick a free model or another key in System → AI Engine, or switch to Local mode."
                }
            }
            lower.contains("429") ||
                lower.contains("rate limit") ||
                lower.contains("too many requests") -> {
                if (isArabic) {
                    "⚠️ تم تجاوز حد الطلبات المؤقت (Rate Limit 429) لـ $modelLabel.\n" +
                        "• انتظر بضع ثوانٍ ثم اضغط إعادة، أو جرّب نموذجاً آخر."
                } else {
                    "⚠️ Temporary rate limit reached (429) for $modelLabel.\n" +
                        "• Wait a few seconds and tap Retry, or pick another model."
                }
            }
            lower.contains("404") ||
                lower.contains("model not found") ||
                lower.contains("no endpoints found") -> {
                if (isArabic) {
                    "⚠️ النموذج '$modelLabel' غير متاح على الرابط الحالي.\n" +
                        "• راجع اسم النموذج أو اختر Preset جاهز من النظام ← المحرك."
                } else {
                    "⚠️ Model '$modelLabel' is not available on the configured endpoint.\n" +
                        "• Check the Model ID or pick a preset in System → AI Engine."
                }
            }
            lower.contains("no local") ||
                lower.contains("gguf") && (lower.contains("not found") || lower.contains("select") || lower.contains("missing")) -> {
                if (isArabic) {
                    "⚠️ لا يوجد نموذج محلي جاهز حالياً.\n" +
                        "• افتح النظام ← المحرك لتحميل نموذج محلي أو اختياره."
                } else {
                    "⚠️ No local model is loaded or selected.\n" +
                        "• Open System → AI Engine to add or choose a compatible local model."
                }
            }
            lower.contains("timeout") ||
                lower.contains("timed out") ||
                lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("network") -> {
                if (isArabic) {
                    val hint = if (mode == PreferredAiMode.LOCAL_GGUF) {
                        "تأكد من تحميل النموذج المحلي بشكل سليم في النظام ← المحرك."
                    } else {
                        "تأكد من اتصال الإنترنت أو حوّل إلى الوضع المحلي Offline من النظام ← المحرك."
                    }
                    "⚠️ تعذّر الاتصال بالخادم (انقطاع شبكة أو انتهاء المهلة).\n• $hint"
                } else {
                    val hint = if (mode == PreferredAiMode.LOCAL_GGUF) {
                        "Verify that your local model is loaded properly in System → AI Engine."
                    } else {
                        "Check your internet connection or switch to Local (Offline) in System → AI Engine."
                    }
                    "⚠️ Connection failed or timed out.\n• $hint"
                }
            }
            else -> "⚠️ $cleaned"
        }
    }

    /**
     * Detects assistant messages that represent configuration / auth / missing-model failures
     * so ChatScreen can render a 1-tap "Open Engine Settings" recovery action inside the bubble.
     */
    fun isConfigurationError(messageContent: String): Boolean {
        if (messageContent.isBlank()) return false
        val lower = messageContent.lowercase(Locale.ROOT)
        return lower.contains("http 401") ||
            lower.contains("missing authentication") ||
            lower.contains("invalid api key") ||
            lower.contains("api key") && (lower.contains("error") || lower.contains("empty") || lower.contains("missing") || lower.contains("غير مضبوط")) ||
            lower.contains("مفتاح السحابة") ||
            lower.contains("لا يوجد نموذج محلي") ||
            lower.contains("رصيد الحساب السحابي") ||
            lower.contains("quota or credits") ||
            lower.contains("غير متاح على الرابط الحالي") ||
            lower.contains("is not available on") ||
            lower.contains("no local gguf") ||
            lower.contains("no local model") ||
            lower.contains("http 404")
    }
}
