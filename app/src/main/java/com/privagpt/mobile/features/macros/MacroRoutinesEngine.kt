package com.privagpt.mobile.features.macros

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class MacroStepKind(val labelAr: String) {
    OPEN_SUPER_TOOL("فتح أداة داخل التطبيق"),
    DISPATCH_SHORTCUT("تشغيل وضع ذكي / شاشة"),
    OPEN_SETTINGS_PANEL("فتح صفحة إعدادات الهاتف"),
    RAM_BOOST_SAFE("تحرير ذاكرة الوصول العشوائي عبر Shizuku"),
    CLEAR_CLIPBOARD("مسح الحافظة للخصوصية"),
    SPEAK_TTS("تنبيه صوتي"),
    SEND_WHATSAPP_MESSAGE("تجهيز رسالة واتساب بضغطة واحدة")
}

@Keep
@Serializable
data class MacroStep(
    val kind: MacroStepKind,
    val param: String = "",
    val descriptionAr: String
)

@Keep
@Serializable
data class MacroRoutine(
    val id: String,
    val emoji: String,
    val titleAr: String,
    val subtitleAr: String,
    val steps: List<MacroStep>,
    val isBuiltIn: Boolean = false
)

/**
 * Pure Kotlin automation macro preset catalog and JSON serializer.
 */
object MacroRoutinesEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val BUILT_IN_PRESETS: List<MacroRoutine> = listOf(
        MacroRoutine(
            id = "preset_study",
            emoji = "📚",
            titleAr = "وضع المهام المنظّم",
            subtitleAr = "فتح جدول المهام المجدولة + تنبيه صوتي",
            isBuiltIn = true,
            steps = listOf(
                MacroStep(MacroStepKind.SPEAK_TTS, "تم تفعيل وضع المهام والتنظيم", "نطق تأكيد البدء"),
                MacroStep(MacroStepKind.OPEN_SUPER_TOOL, "tasks_planner", "فتح مدير المهام والجدولة")
            )
        ),
        MacroRoutine(
            id = "preset_drive",
            emoji = "🚗",
            titleAr = "وضع القيادة السريع",
            subtitleAr = "تجهيز المساعد الصوتي العائم + ترحيب صوتي",
            isBuiltIn = true,
            steps = listOf(
                MacroStep(MacroStepKind.SPEAK_TTS, "المساعد الصوتي جاهز للاستماع", "تأكيد صوتي للقيادة"),
                MacroStep(MacroStepKind.DISPATCH_SHORTCUT, "ASSISTANT_POPUP", "إطلاق نافذة المساعد العائمة")
            )
        ),
        MacroRoutine(
            id = "preset_ram",
            emoji = "⚡",
            titleAr = "تسريع الهاتف قبل الـ AI",
            subtitleAr = "تجميد تطبيقات الخلفية الآمن + مسح الحافظة",
            isBuiltIn = true,
            steps = listOf(
                MacroStep(MacroStepKind.CLEAR_CLIPBOARD, "", "مسح الحافظة لتحرير الذاكرة وحماية الخصوصية"),
                MacroStep(MacroStepKind.RAM_BOOST_SAFE, "SAFE_BLOAT", "تنفيذ RAM Boost الآمن"),
                MacroStep(MacroStepKind.SPEAK_TTS, "تم تسريع الذاكرة", "إشعار صوتي بالانتهاء")
            )
        ),
        MacroRoutine(
            id = "preset_reading",
            emoji = "🌍",
            titleAr = "وضع القراءة والترجمة الفورية",
            subtitleAr = "تشغيل ترجمة الشاشة العائمة أو البوابة الذكية",
            isBuiltIn = true,
            steps = listOf(
                MacroStep(MacroStepKind.DISPATCH_SHORTCUT, "SCREEN_TRANSLATE", "تفعيل طبقة ترجمة الشاشة"),
                MacroStep(MacroStepKind.SPEAK_TTS, "تم تشغيل ترجمة الشاشة", "تنبيه التشغيل")
            )
        ),
        MacroRoutine(
            id = "preset_privacy",
            emoji = "🛡️",
            titleAr = "تدقيق الخصوصية اليومي",
            subtitleAr = "تنظيف الحافظة + فحص صلاحيات التطبيقات",
            isBuiltIn = true,
            steps = listOf(
                MacroStep(MacroStepKind.CLEAR_CLIPBOARD, "", "تفريغ الحافظة"),
                MacroStep(MacroStepKind.OPEN_SUPER_TOOL, "app_inspector", "فتح فاحص صلاحيات التطبيقات")
            )
        )
    )

    fun buildCustomRoutine(
        id: String,
        title: String,
        includeRamBoost: Boolean,
        includeClearClip: Boolean,
        targetToolId: String,
        ttsNote: String
    ): MacroRoutine {
        val steps = mutableListOf<MacroStep>()
        if (includeClearClip) steps += MacroStep(MacroStepKind.CLEAR_CLIPBOARD, "", "مسح الحافظة")
        if (includeRamBoost) steps += MacroStep(MacroStepKind.RAM_BOOST_SAFE, "SAFE_BLOAT", "تحرير الذاكرة")
        if (targetToolId.isNotBlank()) steps += MacroStep(MacroStepKind.OPEN_SUPER_TOOL, targetToolId, "فتح $targetToolId")
        if (ttsNote.isNotBlank()) steps += MacroStep(MacroStepKind.SPEAK_TTS, ttsNote, "نطق رسالة التنبيه")
        return MacroRoutine(
            id = id,
            emoji = "⚙️",
            titleAr = title.trim().ifBlank { "روتين مخصّص" },
            subtitleAr = "${steps.size} خطوات مخصّصة",
            steps = steps,
            isBuiltIn = false
        )
    }

    fun encodeList(list: List<MacroRoutine>): String = json.encodeToString(list)

    fun decodeList(raw: String?): List<MacroRoutine> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<MacroRoutine>>(raw) }.getOrDefault(emptyList())
    }
}
