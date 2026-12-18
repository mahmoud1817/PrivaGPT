package com.privagpt.mobile.domain.tools

import android.content.Context
import com.privagpt.mobile.core.security.SecureKeyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
enum class TriggerTargetType {
    APP,
    TASK
}

@Serializable
data class CommandTriggerRule(
    val id: String,
    val labelAr: String,
    val labelEn: String,
    val triggers: List<String>,
    val targetType: TriggerTargetType,
    val targetValue: String,
    val enabled: Boolean = true,
    val isDefault: Boolean = false
)

data class BuiltinTaskOption(
    val targetValue: String,
    val titleAr: String,
    val titleEn: String,
    val defaultTriggers: List<String>
)

/**
 * Editable user registry mapping bilingual trigger phrases (Arabic/English/colloquial aliases)
 * to either installed Android apps ([TriggerTargetType.APP]) or built-in PrivaGPT assistant tasks
 * ([TriggerTargetType.TASK]). Changes propagate immediately to Chat, Voice, Assistant Popup,
 * and [InstalledAppRegistry].
 */
object CommandTriggerRegistry {

    const val KEY_COMMAND_TRIGGER_RULES = "command_trigger_rules_v1"
    const val MAX_TRIGGERS_PER_RULE = 500
    const val MAX_TRIGGER_LENGTH = 120

    const val TASK_CIRCLE_BUBBLE = "assistant:circle_bubble"
    const val TASK_CIRCLE_LASSO = "assistant:circle_lasso"
    const val TASK_LIVE_SUBTITLES = "assistant:live_subtitles"
    const val TASK_SCREEN_TRANSLATE = "assistant:screen_translate"
    const val TASK_FLOATING_BUBBLE = "assistant:floating_bubble"
    const val TASK_ASSISTANT_POPUP = "assistant:popup"
    const val TASK_WIFI_SETTINGS = "settings:wifi"
    const val TASK_BLUETOOTH_SETTINGS = "settings:bluetooth"
    const val TASK_SOUND_SETTINGS = "settings:sound"
    const val TASK_BATTERY_SETTINGS = "settings:battery"
    const val TASK_DISPLAY_SETTINGS = "settings:display"

    val BUILTIN_TASK_OPTIONS: List<BuiltinTaskOption> = listOf(
        BuiltinTaskOption(
            targetValue = TASK_CIRCLE_BUBBLE,
            titleAr = "الزر العائم لدائرة البحث",
            titleEn = "Circle to Search Floating Bubble",
            defaultTriggers = listOf("دائرة البحث", "سيركل سيرش", "زر البحث العائم", "circle search", "circle to search")
        ),
        BuiltinTaskOption(
            targetValue = TASK_CIRCLE_LASSO,
            titleAr = "تحديد الشاشة الآن (دائرة البحث)",
            titleEn = "Circle Screen Now",
            defaultTriggers = listOf("حدد الشاشة", "ارسم دائرة", "lasso screen", "circle now")
        ),
        BuiltinTaskOption(
            targetValue = TASK_LIVE_SUBTITLES,
            titleAr = "الترجمة الحية للفيديو والصوت",
            titleEn = "Live Subtitles / Transcription",
            defaultTriggers = listOf("الترجمة الحية", "لايف ترانسكريبشن", "ترجمة الفيديو", "ترجمة الصوت", "live subtitles", "live transcription")
        ),
        BuiltinTaskOption(
            targetValue = TASK_SCREEN_TRANSLATE,
            titleAr = "ترجمة الشاشة العائمة",
            titleEn = "Floating Screen Translate",
            defaultTriggers = listOf("ترجم الشاشة", "ترجمة الشاشة", "screen translate")
        ),
        BuiltinTaskOption(
            targetValue = TASK_FLOATING_BUBBLE,
            titleAr = "النافذة العائمة السريعة",
            titleEn = "Floating Assistant Bubble",
            defaultTriggers = listOf("النافذة العائمة", "الزر العائم", "الفقاعة العائمة", "floating bubble", "floating window")
        ),
        BuiltinTaskOption(
            targetValue = TASK_ASSISTANT_POPUP,
            titleAr = "المساعد الصوتي المنبثق",
            titleEn = "Assistant Voice Popup",
            defaultTriggers = listOf("المساعد المنبثق", "اسال المساعد", "assistant popup", "voice popup")
        ),
        BuiltinTaskOption(
            targetValue = TASK_WIFI_SETTINGS,
            titleAr = "إعدادات الواي فاي",
            titleEn = "Wi-Fi Settings",
            defaultTriggers = listOf("الواي فاي", "وايفاي", "wifi")
        ),
        BuiltinTaskOption(
            targetValue = TASK_BLUETOOTH_SETTINGS,
            titleAr = "إعدادات البلوتوث",
            titleEn = "Bluetooth Settings",
            defaultTriggers = listOf("البلوتوث", "بلوتوث", "bluetooth")
        ),
        BuiltinTaskOption(
            targetValue = TASK_BATTERY_SETTINGS,
            titleAr = "إعدادات البطارية",
            titleEn = "Battery Settings",
            defaultTriggers = listOf("البطارية", "battery")
        ),
        BuiltinTaskOption(
            targetValue = TASK_SOUND_SETTINGS,
            titleAr = "إعدادات الصوت",
            titleEn = "Sound Settings",
            defaultTriggers = listOf("إعدادات الصوت", "sound settings")
        ),
        BuiltinTaskOption(
            targetValue = TASK_DISPLAY_SETTINGS,
            titleAr = "إعدادات الشاشة",
            titleEn = "Display Settings",
            defaultTriggers = listOf("إعدادات الشاشة", "display settings")
        ),
        BuiltinTaskOption(
            targetValue = "tool:prayer_hijri",
            titleAr = "مواقيت الصلاة والقبلة",
            titleEn = "Prayer Times & Qibla",
            defaultTriggers = listOf("مواقيت الصلاة", "القبلة", "prayer times")
        )
    )

    val DEFAULT_RULES: List<CommandTriggerRule> = listOf(
        CommandTriggerRule(
            id = "def_app_whatsapp",
            labelAr = "واتساب",
            labelEn = "WhatsApp",
            triggers = listOf("واتس", "واتساب", "وتساب", "الواتس", "الواتساب", "whatsapp"),
            targetType = TriggerTargetType.APP,
            targetValue = "com.whatsapp",
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_app_youtube",
            labelAr = "يوتيوب",
            labelEn = "YouTube",
            triggers = listOf("يوتيوب", "اليوتيوب", "الفيديوهات", "youtube"),
            targetType = TriggerTargetType.APP,
            targetValue = "com.google.android.youtube",
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_app_chrome",
            labelAr = "متصفح كروم",
            labelEn = "Chrome Browser",
            triggers = listOf("كروم", "المتصفح", "جوجل كروم", "chrome", "browser"),
            targetType = TriggerTargetType.APP,
            targetValue = "com.android.chrome",
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_app_telegram",
            labelAr = "تيليجرام",
            labelEn = "Telegram",
            triggers = listOf("تليجرام", "تيليجرام", "التليجرام", "telegram"),
            targetType = TriggerTargetType.APP,
            targetValue = "org.telegram.messenger",
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_app_settings",
            labelAr = "إعدادات الهاتف",
            labelEn = "Android Settings",
            triggers = listOf("الاعدادات", "الإعدادات", "الضبط", "settings"),
            targetType = TriggerTargetType.APP,
            targetValue = "com.android.settings",
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_app_maps",
            labelAr = "خرائط جوجل",
            labelEn = "Google Maps",
            triggers = listOf("الخرائط", "خرائط جوجل", "اللوكيشن", "maps"),
            targetType = TriggerTargetType.APP,
            targetValue = "com.google.android.apps.maps",
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_circle_bubble",
            labelAr = "الزر العائم لدائرة البحث",
            labelEn = "Circle Search Bubble",
            triggers = listOf("دائرة البحث", "سيركل سيرش", "زر البحث العائم", "circle search", "circle to search"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_CIRCLE_BUBBLE,
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_circle_lasso",
            labelAr = "تحديد الشاشة الآن (دائرة البحث)",
            labelEn = "Circle Screen Now",
            triggers = listOf("حدد الشاشة", "ارسم دائرة", "lasso screen", "circle now"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_CIRCLE_LASSO,
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_live_subs",
            labelAr = "الترجمة الحية للفيديو والصوت",
            labelEn = "Live Subtitles / Transcription",
            triggers = listOf("الترجمة الحية", "لايف ترانسكريبشن", "ترجمة الفيديو", "ترجمة الصوت", "live subtitles", "live transcription"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_LIVE_SUBTITLES,
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_screen_translate",
            labelAr = "ترجمة الشاشة العائمة",
            labelEn = "Floating Screen Translate",
            triggers = listOf("ترجم الشاشة", "ترجمة الشاشة", "screen translate"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_SCREEN_TRANSLATE,
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_floating_bubble",
            labelAr = "النافذة العائمة السريعة",
            labelEn = "Floating Assistant Bubble",
            triggers = listOf("النافذة العائمة", "الزر العائم", "الفقاعة العائمة", "floating bubble", "floating window"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_FLOATING_BUBBLE,
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_wifi",
            labelAr = "إعدادات الواي فاي",
            labelEn = "Wi-Fi Settings",
            triggers = listOf("الواي فاي", "وايفاي", "wifi"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_WIFI_SETTINGS,
            isDefault = true
        ),
        CommandTriggerRule(
            id = "def_task_bluetooth",
            labelAr = "إعدادات البلوتوث",
            labelEn = "Bluetooth Settings",
            triggers = listOf("البلوتوث", "بلوتوث", "bluetooth"),
            targetType = TriggerTargetType.TASK,
            targetValue = TASK_BLUETOOTH_SETTINGS,
            isDefault = true
        )
    )

    private val JSON = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var cachedRules: List<CommandTriggerRule>? = null
    private val _rulesFlow = MutableStateFlow(DEFAULT_RULES)
    val rulesFlow: StateFlow<List<CommandTriggerRule>> = _rulesFlow.asStateFlow()

    fun currentRules(context: Context? = null): List<CommandTriggerRule> {
        val cached = cachedRules
        if (cached != null) return cached
        return if (context != null) loadRules(context) else DEFAULT_RULES
    }

    fun loadRules(context: Context): List<CommandTriggerRule> {
        val prefs = context.applicationContext.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_COMMAND_TRIGGER_RULES, null)
        val parsed = if (!raw.isNullOrBlank()) {
            runCatching { JSON.decodeFromString<List<CommandTriggerRule>>(raw) }.getOrNull()
        } else {
            null
        }
        val effective = parsed ?: DEFAULT_RULES
        if (parsed == null) {
            runCatching { prefs.edit().putString(KEY_COMMAND_TRIGGER_RULES, JSON.encodeToString(effective)).apply() }
        }
        cachedRules = effective
        _rulesFlow.value = effective
        return effective
    }

    fun saveRules(context: Context, rules: List<CommandTriggerRule>) {
        val cleaned = rules.map { rule ->
            rule.copy(
                labelAr = rule.labelAr.trim().ifBlank { rule.labelEn.ifBlank { rule.targetValue } },
                labelEn = rule.labelEn.trim().ifBlank { rule.labelAr.ifBlank { rule.targetValue } },
                triggers = parseTriggersInput(rule.triggers.joinToString(","))
            )
        }
        val prefs = context.applicationContext.getSharedPreferences(SecureKeyStore.PUBLIC_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_COMMAND_TRIGGER_RULES, JSON.encodeToString(cleaned)).apply()
        cachedRules = cleaned
        _rulesFlow.value = cleaned
    }

    fun addOrUpdateRule(context: Context, rule: CommandTriggerRule) {
        val existing = loadRules(context).toMutableList()
        val idx = existing.indexOfFirst { it.id == rule.id }
        if (idx >= 0) existing[idx] = rule else existing.add(0, rule)
        saveRules(context, existing)
    }

    fun toggleRuleEnabled(context: Context, ruleId: String, enabled: Boolean) {
        val next = loadRules(context).map { if (it.id == ruleId) it.copy(enabled = enabled) else it }
        saveRules(context, next)
    }

    fun deleteRule(context: Context, ruleId: String) {
        val next = loadRules(context).filterNot { it.id == ruleId }
        saveRules(context, next)
    }

    fun resetToDefaults(context: Context) {
        saveRules(context, DEFAULT_RULES)
    }

    fun parseTriggersInput(raw: String): List<String> =
        raw.split(',', '،', '\n', '\r', ';', '؛')
            .asSequence()
            .map(String::trim)
            .filter { it.length in 2..MAX_TRIGGER_LENGTH && normalizeTrigger(it).isNotBlank() }
            .distinctBy(::normalizeTrigger)
            .take(MAX_TRIGGERS_PER_RULE)
            .toList()

    /** Report overriding another enabled custom rule to the editor instead of silently taking it. */
    fun conflictingTriggers(rule: CommandTriggerRule, rules: List<CommandTriggerRule>): List<String> {
        if (!rule.enabled) return emptyList()
        val others = rules.filter { it.enabled && !it.isDefault && it.id != rule.id &&
            (it.targetType != rule.targetType || it.targetValue != rule.targetValue) }
        val overlaps = others.flatMap { it.triggers }.map(::normalizeTrigger).toHashSet()
        val appOverlaps = if (rule.targetType == TriggerTargetType.APP) {
            others.filter { it.targetType == TriggerTargetType.APP }
                .flatMap { it.triggers }.map { InstalledAppRegistry.normalizeAppQuery(it) }.toHashSet()
        } else emptySet()
        return rule.triggers.filter {
            normalizeTrigger(it) in overlaps || InstalledAppRegistry.normalizeAppQuery(it) in appOverlaps
        }
    }

    fun configuredAppAliasKeys(rules: List<CommandTriggerRule>): Set<String> = rules.asSequence()
        .filter { it.targetType == TriggerTargetType.APP }
        .flatMap { it.triggers.asSequence() }
        .map({ InstalledAppRegistry.normalizeAppQuery(it) })
        .toHashSet()

    /** Winning aliases are kept once per normalized key; ambiguous historic entries are not launched. */
    fun appAliasesMap(rules: List<CommandTriggerRule>): Map<String, String> {
        val candidates = rules.asSequence()
            .filter { it.enabled && it.targetType == TriggerTargetType.APP && it.targetValue.isNotBlank() }
            .flatMap { rule -> rule.triggers.asSequence().map { it to rule } }
            .groupBy { InstalledAppRegistry.normalizeAppQuery(it.first) }
        return buildMap {
            candidates.forEach { (key, matching) ->
                if (key.isNotBlank()) {
                    val preferred = matching.filterNot { it.second.isDefault }.ifEmpty { matching }
                    if (preferred.map { it.second.targetValue }.distinct().size == 1) {
                        put(preferred.first().first.trim().lowercase(Locale.ROOT), preferred.first().second.targetValue)
                    }
                }
            }
        }
    }

    private data class TriggerIndex(
        val rules: List<CommandTriggerRule>,
        val custom: Map<String, List<CommandTriggerRule>>,
        val defaults: Map<String, List<CommandTriggerRule>>
    )
    @Volatile private var matchIndex: TriggerIndex? = null

    private fun indexFor(rules: List<CommandTriggerRule>): TriggerIndex {
        matchIndex?.takeIf { it.rules === rules }?.let { return it }
        val valid = rules.filter { it.enabled && it.triggers.isNotEmpty() && it.targetValue.isNotBlank() }
        fun indexed(group: List<CommandTriggerRule>) = group.asSequence()
            .flatMap { rule -> rule.triggers.asSequence().map { normalizeTrigger(it) to rule } }
            .filter { it.first.length >= 2 }
            .groupBy({ it.first }, { it.second })
        return TriggerIndex(rules, indexed(valid.filterNot { it.isDefault }), indexed(valid.filter { it.isDefault }))
            .also { matchIndex = it }
    }

    private val TOKEN_SEPARATOR = Regex("""\s+""")

    private fun normalizeTrigger(raw: String): String = raw.trim().split(TOKEN_SEPARATOR)
        .map({ InstalledAppRegistry.normalizeAppQuery(it) })
        .filter(String::isNotBlank)
        .joinToString(" ")

    private val QUESTION_BLOCKERS = listOf(
        "ازاي", "إزاي", "كيف", "ما هو", "ما هي", "ايه هو", "ايه هي", "ليه ", "لماذا",
        "طريقة", "اشرح", "تقولي", "قولي", "تشرح", "خطوات",
        "how to", "how do i", "what is", "why ", "explain", "tutorial", "guide"
    )

    private val COMMAND_LEAD_REGEX = Regex(
        """^(?:ممكن|لو\s+سمحت|لو\s+تكرمت|من\s+فضلك|يا\s*ريت|ياريت|عايز|عاوز|ابي|محتاج|افتحلي|افتح\s+لي|تفتحلي|تفتح\s+لي|تفتح|نفتح|افتح|شغلي|شغل\s+لي|تشغلي|تشغل\s+لي|تشغل|نشغل|شغل|فعل|فعّل|ابدأ|ابدا|اظهر|طلع|هات|اعرض|خش\s+على|ادخل\s+على|روح\s+(?:على|لـ?)|please|can\s+you|could\s+you|open|launch|start|run|turn\s+on|enable|activate|show|trigger)(?=\s|$)(?:\s+(?:تطبيق|برنامج|ابلكيشن|ميزة|نافذة|خدمة|app|the|feature)(?=\s|$))?\s*""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_POLITE_REGEX = Regex(
        """(?:\s+(?:لو\s+سمحت|من\s+فضلك|يا\s*(?:اسط[اى]|معلم|باشا)|الان|الآن|please|now)|[؟?!.]+)\s*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Exact enabled user rule wins over defaults. Optional politeness and action prefixes can be
     * stripped after the complete phrase is checked. This never does fuzzy matching on task rules.
     */
    fun matchCommand(
        rawPrompt: String,
        rules: List<CommandTriggerRule> = DEFAULT_RULES
    ): CommandTriggerRule? {
        val raw = rawPrompt.trim()
        if (raw.length !in 2..MAX_TRIGGER_LENGTH) return null
        val lowerRaw = raw.lowercase(Locale.ROOT)
        if (QUESTION_BLOCKERS.any { lowerRaw.contains(it) }) return null
        val choices = linkedSetOf(normalizeTrigger(raw))
        var candidate = raw
        for (i in 0..3) {
            val next = COMMAND_LEAD_REGEX.replaceFirst(TRAILING_POLITE_REGEX.replaceFirst(candidate, ""), "").trim()
            if (next == candidate) break
            candidate = next
            choices += normalizeTrigger(candidate)
        }
        val index = indexFor(rules)
        // A user's deliberate alias has priority even if a default's complete phrase also matches.
        for (group in listOf(index.custom, index.defaults)) {
            for (choice in choices) {
                val matching = group[choice] ?: continue
                if (matching.distinctBy { it.targetType to it.targetValue }.size > 1) return null
                return matching.first()
            }
        }
        return null
    }
}
