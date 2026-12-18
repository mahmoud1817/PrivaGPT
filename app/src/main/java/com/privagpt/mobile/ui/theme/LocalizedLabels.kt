package com.privagpt.mobile.ui.theme

import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.ai.common.LocalModelInfo
import com.privagpt.mobile.ai.local.ModelFit
import com.privagpt.mobile.core.hardware.DeviceTier
import com.privagpt.mobile.core.hardware.FreezePreset
import com.privagpt.mobile.core.hardware.PreferredAiMode

fun PreferredAiMode.localizedTitle(isArabic: Boolean): String = when (this) {
    PreferredAiMode.LOCAL_GGUF -> if (isArabic) "محلي (دون اتصال)" else "Local (Offline)"
    PreferredAiMode.CLOUD_OPENAI -> if (isArabic) "سحابي (Cloud API)" else "Cloud API (SSE)"
    PreferredAiMode.HYBRID_LOCAL_CLOUD -> if (isArabic) "هجين (محلي + سحابي)" else "Hybrid (Local + Cloud)"
}

fun DeviceTier.localizedName(isArabic: Boolean): String = when (this) {
    DeviceTier.ENTRY -> if (isArabic) "فئة اقتصادية (<= 4GB RAM)" else displayName
    DeviceTier.MID -> if (isArabic) "فئة متوسطة (6-8GB RAM)" else displayName
    DeviceTier.FLAGSHIP -> if (isArabic) "فئة رائدة (12GB+ RAM)" else displayName
}

fun ModelFit.localizedLabel(isArabic: Boolean): String = when (this) {
    ModelFit.FITS -> if (isArabic) "مناسب" else label
    ModelFit.TIGHT -> if (isArabic) "ضيق بالذاكرة" else label
    ModelFit.WONT_FIT -> if (isArabic) "لا يناسب الذاكرة" else label
}

fun FreezePreset.localizedLabel(isArabic: Boolean): String = when (this) {
    FreezePreset.SAFE_BLOAT -> if (isArabic) "تجميد آمن للخلفية" else label
    FreezePreset.EXTREME_AI -> if (isArabic) "وضع الذكاء الأقصى" else label
}

fun FreezePreset.localizedDescription(isArabic: Boolean): String = when (this) {
    FreezePreset.SAFE_BLOAT -> if (isArabic) {
        "يوقف ويقيّد التطبيقات غير الأساسية في الخلفية بدون تعتيم الأيقونات مع إبقاء واتساب وتيليجرام والمنبهات."
    } else description
    FreezePreset.EXTREME_AI -> if (isArabic) {
        "يوقف تطبيقات الطرف الثالث أو يقيّدها لتحرير أكبر قدر من الذاكرة، مع إبقاء لوحة المفاتيح ومشغّل الشاشة الرئيسية والمكالمات وShizuku."
    } else description
}


/** Container badges are technical format names and stay the same in every app language. */
internal fun LocalModelInfo.formatBadge(): String = when (format) {
    LocalModelFormat.GGUF -> "GGUF"
    LocalModelFormat.LITERT_LM -> "LiteRT-LM"
}

internal fun LocalModelInfo.pickerDetails(): String {
    val badge = if (format == LocalModelFormat.GGUF && ggufVersion > 0) "GGUF v$ggufVersion" else formatBadge()
    val architectureTag = architecture.trim().takeIf {
        format == LocalModelFormat.GGUF && it.isNotBlank() && !it.equals("unknown", ignoreCase = true)
    }?.let { " • arch=$it" }.orEmpty()
    return "$badge • $sizeMb MB$architectureTag"
}
