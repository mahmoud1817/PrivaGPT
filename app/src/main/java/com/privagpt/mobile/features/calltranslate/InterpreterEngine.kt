package com.privagpt.mobile.features.calltranslate

import com.privagpt.mobile.core.LanguageCatalog
import java.util.Locale

data class InterpreterTurn(
    val id: Long,
    val speaker: String,
    val sourceLang: String,
    val targetLang: String,
    val original: String,
    val translated: String,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class PhraseCategory(val label: String) {
    CALLS("📞 Calls"),
    TRAVEL("✈️ Travel"),
    MEETINGS("💼 Meetings"),
    URGENT("🚨 Urgent")
}

data class QuickPhrase(
    val id: String,
    val category: PhraseCategory,
    val translations: Map<String, String>
) {
    fun textFor(language: String): String {
        val canonical = LanguageCatalog.byName(language).name
        return translations[canonical] ?: translations["English"] ?: translations.values.first()
    }
}

/**
 * Pure Kotlin dual-mode Interpreter & Call Translator engine:
 * <1ms offline phrasebook across 6 languages, normalized conversational lookup,
 * and structured Markdown session export for «ملفاتي» (HybridRagStore).
 */
object InterpreterEngine {

    val quickPhrases: List<QuickPhrase> = listOf(
        // CALLS
        QuickPhrase(
            id = "calls_moment",
            category = PhraseCategory.CALLS,
            translations = mapOf(
                "English" to "One moment please",
                "Arabic" to "لحظة واحدة من فضلك",
                "French" to "Un moment s'il vous plaît",
                "German" to "Einen Moment bitte",
                "Spanish" to "Un momento por favor",
                "Turkish" to "Bir dakika lütfen"
            )
        ),
        QuickPhrase(
            id = "calls_slower",
            category = PhraseCategory.CALLS,
            translations = mapOf(
                "English" to "Please speak slower",
                "Arabic" to "من فضلك تحدث ببطء",
                "French" to "Parlez plus lentement s'il vous plaît",
                "German" to "Bitte sprechen Sie langsamer",
                "Spanish" to "Por favor hable más despacio",
                "Turkish" to "Lütfen daha yavaş konuşun"
            )
        ),
        QuickPhrase(
            id = "calls_whatsapp",
            category = PhraseCategory.CALLS,
            translations = mapOf(
                "English" to "Can you send the details on WhatsApp?",
                "Arabic" to "هل يمكنك إرسال التفاصيل على واتساب؟",
                "French" to "Pouvez-vous envoyer les détails sur WhatsApp ?",
                "German" to "Können Sie die Details per WhatsApp senden?",
                "Spanish" to "¿Puede enviar los detalles por WhatsApp?",
                "Turkish" to "Detayları WhatsApp'tan gönderebilir misiniz?"
            )
        ),
        QuickPhrase(
            id = "calls_goodbye",
            category = PhraseCategory.CALLS,
            translations = mapOf(
                "English" to "Thank you, goodbye",
                "Arabic" to "شكراً لك، مع السلامة",
                "French" to "Merci, au revoir",
                "German" to "Danke, auf Wiedersehen",
                "Spanish" to "Gracias, adiós",
                "Turkish" to "Teşekkür ederim, hoşça kalın"
            )
        ),

        // TRAVEL
        QuickPhrase(
            id = "travel_metro",
            category = PhraseCategory.TRAVEL,
            translations = mapOf(
                "English" to "Where is the nearest metro station?",
                "Arabic" to "أين أقرب محطة مترو؟",
                "French" to "Où est la station de métro la plus proche ?",
                "German" to "Wo ist die nächste U-Bahn-Station?",
                "Spanish" to "¿Dónde está la estación de metro más cercana?",
                "Turkish" to "En yakın metro istasyonu nerede?"
            )
        ),
        QuickPhrase(
            id = "travel_cost",
            category = PhraseCategory.TRAVEL,
            translations = mapOf(
                "English" to "How much does this cost?",
                "Arabic" to "كم سعر هذا؟",
                "French" to "Combien ça coûte ?",
                "German" to "Wie viel kostet das?",
                "Spanish" to "¿Cuánto cuesta esto?",
                "Turkish" to "Bunun fiyatı ne kadar?"
            )
        ),
        QuickPhrase(
            id = "travel_reservation",
            category = PhraseCategory.TRAVEL,
            translations = mapOf(
                "English" to "I have a reservation",
                "Arabic" to "لدي حجز مسبق",
                "French" to "J'ai une réservation",
                "German" to "Ich habe eine Reservierung",
                "Spanish" to "Tengo una reserva",
                "Turkish" to "Rezervasyonum var"
            )
        ),
        QuickPhrase(
            id = "travel_airport",
            category = PhraseCategory.TRAVEL,
            translations = mapOf(
                "English" to "Take me to the airport please",
                "Arabic" to "خذني إلى المطار من فضلك",
                "French" to "Emmenez-moi à l'aéroport s'il vous plaît",
                "German" to "Bringen Sie mich bitte zum Flughafen",
                "Spanish" to "Lléveme al aeropuerto por favor",
                "Turkish" to "Lütfen beni havalimanına götürün"
            )
        ),

        // MEETINGS
        QuickPhrase(
            id = "meet_schedule",
            category = PhraseCategory.MEETINGS,
            translations = mapOf(
                "English" to "Can we schedule a meeting tomorrow?",
                "Arabic" to "هل يمكننا تحديد اجتماع غداً؟",
                "French" to "Pouvons-nous planifier une réunion demain ?",
                "German" to "Können wir morgen ein Treffen planen?",
                "Spanish" to "¿Podemos programar una reunión mañana?",
                "Turkish" to "Yarın bir toplantı planlayabilir miyiz?"
            )
        ),
        QuickPhrase(
            id = "meet_slides",
            category = PhraseCategory.MEETINGS,
            translations = mapOf(
                "English" to "Please share the presentation",
                "Arabic" to "يرجى مشاركة العرض التقديمي",
                "French" to "Veuillez partager la présentation",
                "German" to "Bitte teilen Sie die Präsentation",
                "Spanish" to "Por favor comparta la presentación",
                "Turkish" to "Lütfen sunumu paylaşın"
            )
        ),
        QuickPhrase(
            id = "meet_agree",
            category = PhraseCategory.MEETINGS,
            translations = mapOf(
                "English" to "I agree with this plan",
                "Arabic" to "أوافق على هذه الخطة",
                "French" to "Je suis d'accord avec ce plan",
                "German" to "Ich stimme diesem Plan zu",
                "Spanish" to "Estoy de acuerdo con este plan",
                "Turkish" to "Bu plana katılıyorum"
            )
        ),
        QuickPhrase(
            id = "meet_summary",
            category = PhraseCategory.MEETINGS,
            translations = mapOf(
                "English" to "I will send the summary after the meeting",
                "Arabic" to "سأرسل الملخص بعد الاجتماع",
                "French" to "J'enverrai le résumé après la réunion",
                "German" to "Ich sende die Zusammenfassung nach dem Treffen",
                "Spanish" to "Enviaré el resumen después de la reunión",
                "Turkish" to "Toplantıdan sonra özeti göndereceğim"
            )
        ),

        // URGENT
        QuickPhrase(
            id = "urgent_medical",
            category = PhraseCategory.URGENT,
            translations = mapOf(
                "English" to "I need medical assistance",
                "Arabic" to "أحتاج إلى مساعدة طبية",
                "French" to "J'ai besoin d'une assistance médicale",
                "German" to "Ich brauche medizinische Hilfe",
                "Spanish" to "Necesito asistencia médica",
                "Turkish" to "Tıbbi yardıma ihtiyacım var"
            )
        ),
        QuickPhrase(
            id = "urgent_lost_phone",
            category = PhraseCategory.URGENT,
            translations = mapOf(
                "English" to "Please help me, I lost my phone",
                "Arabic" to "ساعدني من فضلك، فقدت هاتفي",
                "French" to "Aidez-moi s'il vous plaît, j'ai perdu mon téléphone",
                "German" to "Bitte helfen Sie mir, ich habe mein Handy verloren",
                "Spanish" to "Por favor ayúdeme, perdí mi teléfono",
                "Turkish" to "Lütfen yardım edin, telefonumu kaybettim"
            )
        ),
        QuickPhrase(
            id = "urgent_repeat",
            category = PhraseCategory.URGENT,
            translations = mapOf(
                "English" to "Please repeat that",
                "Arabic" to "يرجى إعادة ذلك",
                "French" to "Veuillez répéter s'il vous plaît",
                "German" to "Bitte wiederholen Sie das",
                "Spanish" to "Por favor repita eso",
                "Turkish" to "Lütfen bunu tekrarlayın"
            )
        ),
        QuickPhrase(
            id = "urgent_understand",
            category = PhraseCategory.URGENT,
            translations = mapOf(
                "English" to "Yes, I understand",
                "Arabic" to "نعم، أفهم ذلك",
                "French" to "Oui, je comprends",
                "German" to "Ja, ich verstehe",
                "Spanish" to "Sí, entiendo",
                "Turkish" to "Evet, anlıyorum"
            )
        )
    )

    private val conversationalGreetings: List<Map<String, String>> = listOf(
        mapOf(
            "English" to "Hello",
            "Arabic" to "مرحباً",
            "French" to "Bonjour",
            "German" to "Hallo",
            "Spanish" to "Hola",
            "Turkish" to "Merhaba"
        ),
        mapOf(
            "English" to "Peace be upon you",
            "Arabic" to "السلام عليكم",
            "French" to "Que la paix soit sur vous",
            "German" to "Friede sei mit euch",
            "Spanish" to "La paz sea contigo",
            "Turkish" to "Selamün aleyküm"
        ),
        mapOf(
            "English" to "Good morning",
            "Arabic" to "صباح الخير",
            "French" to "Bonjour",
            "German" to "Guten Morgen",
            "Spanish" to "Buenos días",
            "Turkish" to "Günaydın"
        ),
        mapOf(
            "English" to "Good evening",
            "Arabic" to "مساء الخير",
            "French" to "Bonsoir",
            "German" to "Guten Abend",
            "Spanish" to "Buenas tardes",
            "Turkish" to "İyi akşamlar"
        ),
        mapOf(
            "English" to "Yes",
            "Arabic" to "نعم",
            "French" to "Oui",
            "German" to "Ja",
            "Spanish" to "Sí",
            "Turkish" to "Evet"
        ),
        mapOf(
            "English" to "No",
            "Arabic" to "لا",
            "French" to "Non",
            "German" to "Nein",
            "Spanish" to "No",
            "Turkish" to "Hayır"
        ),
        mapOf(
            "English" to "Thank you",
            "Arabic" to "شكراً",
            "French" to "Merci",
            "German" to "Danke",
            "Spanish" to "Gracias",
            "Turkish" to "Teşekkür ederim"
        )
    )

    private val lookupRows: List<Map<String, String>> =
        quickPhrases.map { it.translations } + conversationalGreetings

    fun phrasesForCategory(category: PhraseCategory): List<QuickPhrase> =
        quickPhrases.filter { it.category == category }

    fun translateInstantOffline(text: String, sourceLang: String, targetLang: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        val canonicalSource = LanguageCatalog.byName(sourceLang).name
        val canonicalTarget = LanguageCatalog.byName(targetLang).name
        if (canonicalSource.equals(canonicalTarget, ignoreCase = true)) {
            return trimmed
        }

        val normalizedInput = normalizeKey(trimmed)
        if (normalizedInput.isEmpty()) return null

        // Prefer exact match in sourceLang column first, then any language column
        val matchedRow = lookupRows.firstOrNull { row ->
            row[canonicalSource]?.let { normalizeKey(it) == normalizedInput } == true
        } ?: lookupRows.firstOrNull { row ->
            row.values.any { normalizeKey(it) == normalizedInput }
        }

        return matchedRow?.get(canonicalTarget)
    }

    fun formatTranscriptMarkdown(
        turns: List<InterpreterTurn>,
        myLang: String,
        partnerLang: String,
        sessionStamp: String
    ): String {
        if (turns.isEmpty()) {
            return "# Live Interpreter Session — $sessionStamp\n\n- Languages: $myLang <-> $partnerLang\n\nNo turns recorded."
        }
        val lines = turns.mapIndexed { idx, turn ->
            "${idx + 1}. **${turn.speaker}** (${turn.sourceLang} -> ${turn.targetLang}): ${turn.original} -> **${turn.translated}**"
        }
        return buildString {
            appendLine("# Live Interpreter Session — $sessionStamp")
            appendLine()
            appendLine("- Languages: $myLang <-> $partnerLang")
            appendLine("- Turns: ${turns.size}")
            appendLine()
            append(lines.joinToString("\n"))
        }.trim()
    }

    private fun normalizeKey(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.lowercase(Locale.ROOT).trim()) {
            when (ch) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                'أ', 'إ', 'آ' -> sb.append('ا')
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
            .replace(Regex("[\\p{P}\\p{S}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

