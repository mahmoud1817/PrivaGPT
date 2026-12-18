package com.privagpt.mobile.features.autoreply

import com.privagpt.mobile.core.LanguageCatalog
import java.util.Locale

enum class CallScreenScenario(val emoji: String, val titleAr: String, val titleEn: String) {
    WHO_IS_CALLING("🕵️", "من المتصل؟", "Ask Who's Calling"),
    IN_MEETING("💼", "في اجتماع", "In a Meeting"),
    DELIVERY_COURIER("📦", "مندوب توصيل", "Delivery / Courier"),
    DRIVING("🚗", "أقود السيارة", "Driving Now"),
    CALL_LATER("⏳", "سأتصل لاحقاً", "Will Call Soon")
}

enum class MessageIntentKind(val label: String) {
    MEETING("💼 Meeting & Schedule"),
    DELIVERY("📦 Delivery & Courier"),
    PRICING_PAYMENT("💰 Pricing & Payment"),
    URGENT_HELP("🚨 Urgent & Support"),
    GREETING("👋 Greeting"),
    GENERAL("💬 General Reply")
}

data class SmartReplyOption(
    val badge: String,
    val replyText: String
)

data class CustomAutoReplyRule(
    val id: String,
    val triggerKeyword: String,
    val responseTemplate: String
)

/**
 * Pure Kotlin AI Call Screening & Smart Auto-Reply Engine:
 * <1ms offline intent detection, bilingual instant replies,
 * user custom keyword auto-rules, and multi-language voice Call Screening scripts.
 */
object AutoReplyEngine {

    private val COLLAPSE_WS_REGEX = Regex("""\s+""")

    private val DELIVERY_KEYS = listOf(
        "delivery", "courier", "order", "package", "arriving", "gate", "outside", "parcel",
        "مندوب", "توصيل", "اوردر", "أوردر", "طلب", "طرد", "شحنة", "بوابه", "بوابة", "وصلت", "تحت البيت"
    )
    private val MEETING_KEYS = listOf(
        "meeting", "zoom", "meet", "schedule", "reschedule", "tomorrow", "calendar", "call",
        "اجتماع", "مكالمه", "مكالمة", "زوم", "موعد", "ميتنج", "غدا", "الساعه", "الساعة"
    )
    private val PRICING_KEYS = listOf(
        "price", "cost", "how much", "invoice", "payment", "pay", "bank", "instapay", "budget",
        "سعر", "بكم", "بكام", "تكلفه", "تكلفة", "فاتوره", "فاتورة", "دفع", "تحويل", "انستاباي", "حساب"
    )
    private val URGENT_KEYS = listOf(
        "urgent", "asap", "emergency", "help", "problem", "issue", "down",
        "عاجل", "ضروري", "فورا", "مشكله", "مشكلة", "ساعدني", "طوارئ"
    )
    private val GREETING_KEYS = listOf(
        "hello", "hi", "good morning", "good evening", "hey", "salam",
        "مرحبا", "اهلا", "السلام عليكم", "صباح الخير", "مساء الخير", "ازيك", "عامل ايه"
    )

    private val CALL_SCRIPTS: Map<CallScreenScenario, Map<String, String>> = mapOf(
        CallScreenScenario.WHO_IS_CALLING to mapOf(
            "Arabic" to "مرحباً، أرد عبر المساعد الذكي. هل يمكنك توضيح اسمك وسبب الاتصال وسأنقل الرسالة فوراً؟",
            "English" to "Hello, this is a smart call assistant. Could you please share your name and why you're calling?",
            "French" to "Bonjour, je réponds via l'assistant. Pouvez-vous indiquer votre nom et l'objet de votre appel ?",
            "German" to "Hallo, hier spricht der Anruf-Assistent. Bitte nennen Sie Ihren Namen und Ihr Anliegen.",
            "Spanish" to "Hola, respondo mediante el asistente inteligente. ¿Podría indicar su nombre y el motivo de la llamada?",
            "Turkish" to "Merhaba, akıllı asistan üzerinden yanıtlıyorum. Adınızı ve arama nedeninizi paylaşabilir misiniz?"
        ),
        CallScreenScenario.IN_MEETING to mapOf(
            "Arabic" to "مرحباً، أنا في اجتماع حالياً ولا أستطيع التحدث. من فضلك أرسل رسالة على واتساب وسأرد فور الانتهاء.",
            "English" to "Hi, I'm in a meeting right now and can't talk. Please send a text or WhatsApp message and I'll reply soon.",
            "French" to "Bonjour, je suis en réunion actuellement. Merci d'envoyer un message sur WhatsApp.",
            "German" to "Hallo, ich bin gerade in einer Besprechung. Bitte senden Sie mir eine Nachricht.",
            "Spanish" to "Hola, estoy en una reunión ahora mismo. Por favor envíame un mensaje por WhatsApp.",
            "Turkish" to "Merhaba, şu anda toplantıdayım. Lütfen WhatsApp üzerinden mesaj gönderin."
        ),
        CallScreenScenario.DELIVERY_COURIER to mapOf(
            "Arabic" to "مرحباً، أنا مشغول حالياً، يرجى ترك الطلب عند الباب أو إرسال الموقع على واتساب، شكراً لك.",
            "English" to "Hello, I'm busy at the moment. Please leave the delivery with security or at the door and text me.",
            "French" to "Bonjour, merci de laisser le colis à l'accueil ou devant la porte et de m'envoyer un message.",
            "German" to "Hallo, bitte stellen Sie das Paket vor der Tür ab und schreiben Sie mir kurz.",
            "Spanish" to "Hola, por favor deje el paquete en la puerta o recepción y envíeme un mensaje.",
            "Turkish" to "Merhaba, lütfen kargoyu kapıya veya güvenliğe bırakıp bana mesaj atın."
        ),
        CallScreenScenario.DRIVING to mapOf(
            "Arabic" to "أنا أقود السيارة حالياً حفاظاً على السلامة. سأعاود الاتصال بك بمجرد وصولي.",
            "English" to "I'm driving right now for safety and can't take calls. I will call you back once I park.",
            "French" to "Je suis au volant en ce moment. Je vous rappellerai dès que je serai garé.",
            "German" to "Ich fahre gerade Auto und rufe Sie zurück, sobald ich angekommen bin.",
            "Spanish" to "Estoy conduciendo en este momento. Te devolveré la llamada en cuanto llegue.",
            "Turkish" to "Şu anda araç kullanıyorum. Durduğumda sizi hemen geri arayacağım."
        ),
        CallScreenScenario.CALL_LATER to mapOf(
            "Arabic" to "شكراً لاتصالك، أنا غير متاح في هذه اللحظة وسأتصل بك خلال دقائق إن شاء الله.",
            "English" to "Thanks for calling! I'm unavailable right now and will call you back shortly.",
            "French" to "Merci pour votre appel. Je ne suis pas disponible pour l'instant et je vous rappellerai bientôt.",
            "German" to "Danke für Ihren Anruf. Ich bin kurz verhindert und melde mich gleich zurück.",
            "Spanish" to "Gracias por llamar. No puedo atender ahora, te devuelvo la llamada pronto.",
            "Turkish" to "Aradığınız için teşekkürler, şu an müsait değilim ve birazdan geri döneceğim."
        )
    )

    fun callScreenScript(scenario: CallScreenScenario, language: String): String {
        val canonical = LanguageCatalog.byName(language).name
        val table = CALL_SCRIPTS[scenario].orEmpty()
        return table[canonical] ?: table["English"] ?: table.values.first()
    }

    fun generateInstantReplies(
        incomingMessage: String,
        customRules: List<CustomAutoReplyRule> = emptyList()
    ): Pair<MessageIntentKind, List<SmartReplyOption>> {
        val clean = incomingMessage.trim()
        if (clean.isEmpty()) {
            return MessageIntentKind.GENERAL to emptyList()
        }

        val norm = normalizeText(clean)
        val matchedCustom = customRules.mapNotNull { rule ->
            val key = normalizeText(rule.triggerKeyword)
            if (key.isNotEmpty() && rule.responseTemplate.isNotBlank() && norm.contains(key)) {
                SmartReplyOption("⚡ Auto-Rule (${rule.triggerKeyword.trim()})", rule.responseTemplate.trim())
            } else {
                null
            }
        }

        val intent = detectIntent(norm)
        val isArabic = clean.any { it in '\u0600'..'\u06FF' }
        val builtIn = repliesFor(intent, isArabic)
        return intent to (matchedCustom + builtIn)
    }

    private fun detectIntent(norm: String): MessageIntentKind = when {
        URGENT_KEYS.any { norm.contains(normalizeText(it)) } -> MessageIntentKind.URGENT_HELP
        DELIVERY_KEYS.any { norm.contains(normalizeText(it)) } -> MessageIntentKind.DELIVERY
        PRICING_KEYS.any { norm.contains(normalizeText(it)) } -> MessageIntentKind.PRICING_PAYMENT
        MEETING_KEYS.any { norm.contains(normalizeText(it)) } -> MessageIntentKind.MEETING
        GREETING_KEYS.any { norm.contains(normalizeText(it)) } -> MessageIntentKind.GREETING
        else -> MessageIntentKind.GENERAL
    }

    private fun repliesFor(intent: MessageIntentKind, isArabic: Boolean): List<SmartReplyOption> = when (intent) {
        MessageIntentKind.DELIVERY -> if (isArabic) {
            listOf(
                SmartReplyOption("✅ Confirm", "أنا متاح الآن، تفضل أنا في انتظارك عند العنوان."),
                SmartReplyOption("⏳ Later", "من فضلك اترك الطلب عند الأمن أو انتظرني 5 دقائق."),
                SmartReplyOption("❓ Clarify", "ممكن تتصل بي عند وصولك للبوابة أو ترسل موقعك؟"),
                SmartReplyOption("🙏 Decline", "غير متاح حالياً، يرجى إعادة جدولة التوصيل لغداً.")
            )
        } else {
            listOf(
                SmartReplyOption("✅ Confirm", "I'm ready now, please go ahead and bring it up."),
                SmartReplyOption("⏳ Later", "Please leave the package at the reception or wait 5 minutes."),
                SmartReplyOption("❓ Clarify", "Could you share your live location or call at the gate?"),
                SmartReplyOption("🙏 Decline", "I'm away right now, please reschedule delivery for tomorrow.")
            )
        }

        MessageIntentKind.MEETING -> if (isArabic) {
            listOf(
                SmartReplyOption("✅ Confirm", "الموعد مناسب لي، وأؤكّد حضوري إن شاء الله."),
                SmartReplyOption("⏳ Later", "هل يمكننا تأجيل الاجتماع نصف ساعة أو نقله إلى الغد؟"),
                SmartReplyOption("❓ Clarify", "هل يمكنك إرسال رابط الاجتماع وجدول أعماله؟"),
                SmartReplyOption("🙏 Decline", "أعتذر لعدم التفرغ في هذا الوقت، سنحدد موعداً بديلاً.")
            )
        } else {
            listOf(
                SmartReplyOption("✅ Confirm", "Sounds good, this meeting time is confirmed on my calendar."),
                SmartReplyOption("⏳ Later", "Could we push this back 30 minutes or move it to tomorrow?"),
                SmartReplyOption("❓ Clarify", "Please share the meeting link and agenda ahead of time."),
                SmartReplyOption("🙏 Decline", "Sorry, I can't make this slot — let's pick an alternative time.")
            )
        }

        MessageIntentKind.PRICING_PAYMENT -> if (isArabic) {
            listOf(
                SmartReplyOption("✅ Confirm", "السعر مناسب، يرجى إرسال بيانات التحويل أو الفاتورة لتأكيد الطلب."),
                SmartReplyOption("⏳ Later", "سأراجع المبلغ وأؤكد لك التحويل خلال ساعة."),
                SmartReplyOption("❓ Clarify", "هل يشمل هذا السعر التوصيل أم يوجد خصم متاح؟"),
                SmartReplyOption("🙏 Decline", "شكراً على العرض، لكن الميزانية لا تناسبني حالياً.")
            )
        } else {
            listOf(
                SmartReplyOption("✅ Confirm", "That pricing works — please send the invoice or payment details."),
                SmartReplyOption("⏳ Later", "Let me review the total and get back to you shortly."),
                SmartReplyOption("❓ Clarify", "Does this quote include delivery fees and taxes?"),
                SmartReplyOption("🙏 Decline", "Thank you for the quote, we'll pass for now.")
            )
        }

        MessageIntentKind.URGENT_HELP -> if (isArabic) {
            listOf(
                SmartReplyOption("✅ Confirm", "أنا متابع للموضوع فوراً وسأتعامل معه الآن."),
                SmartReplyOption("⏳ Later", "أنهي أمراً عاجلاً وسأراجع معك خلال 10 دقائق."),
                SmartReplyOption("❓ Clarify", "أرسل لي تفاصيل الخطأ أو صورة للشاشة لنحله سريعاً."),
                SmartReplyOption("🙏 Decline", "المعذرة، تواصل مع الدعم المختص بشكل مباشر لسرعة التنفيذ.")
            )
        } else {
            listOf(
                SmartReplyOption("✅ Confirm", "On it right now — checking this immediately."),
                SmartReplyOption("⏳ Later", "I'll wrap up what I'm doing and handle this in 10 minutes."),
                SmartReplyOption("❓ Clarify", "Please share the exact error or screenshot so I can resolve it fast."),
                SmartReplyOption("🙏 Decline", "Please escalate directly to the on-call owner for faster turnaround.")
            )
        }

        MessageIntentKind.GREETING -> if (isArabic) {
            listOf(
                SmartReplyOption("✅ Confirm", "وعليكم السلام ورحمة الله، أهلاً بك! كيف أساعدك؟"),
                SmartReplyOption("⏳ Later", "أهلًا بك. لا يمكنني الرد الآن، وسأتواصل معك بعد قليل."),
                SmartReplyOption("❓ Clarify", "أهلاً، تحت أمرك — بخصوص أي موضوع؟"),
                SmartReplyOption("🙏 Decline", "شكراً لتواصلك، يومك سعيد!")
            )
        } else {
            listOf(
                SmartReplyOption("✅ Confirm", "Hello! Doing great, how can I help you?"),
                SmartReplyOption("⏳ Later", "Hi there! In the middle of something, I'll message back soon."),
                SmartReplyOption("❓ Clarify", "Hey! Let me know the details whenever you have a moment."),
                SmartReplyOption("🙏 Decline", "Thanks for reaching out, have a great day!")
            )
        }

        MessageIntentKind.GENERAL -> if (isArabic) {
            listOf(
                SmartReplyOption("✅ Confirm", "وصلت رسالتك، وأنا متفق معك."),
                SmartReplyOption("⏳ Later", "شكراً لك، سأراجع وأرد عليك في أقرب وقت."),
                SmartReplyOption("❓ Clarify", "هل يمكنك توضيح هذه النقطة؟"),
                SmartReplyOption("🙏 Decline", "شكراً جزيلاً، غير مناسب لي حالياً.")
            )
        } else {
            listOf(
                SmartReplyOption("✅ Confirm", "Got it, thank you — sounds good!"),
                SmartReplyOption("⏳ Later", "Thanks for letting me know, I'll follow up shortly."),
                SmartReplyOption("❓ Clarify", "Could you share a bit more detail on that?"),
                SmartReplyOption("🙏 Decline", "Thanks anyway, I won't be able to do this right now.")
            )
        }
    }

    fun sampleIncomingMessage(kind: MessageIntentKind): String = when (kind) {
        MessageIntentKind.MEETING -> "Hi! Can we schedule a quick project sync meeting tomorrow at 2 PM?"
        MessageIntentKind.DELIVERY -> "السلام عليكم، معاك مندوب التوصيل، انا تحت العمارة ومعايا الاوردر"
        MessageIntentKind.PRICING_PAYMENT -> "السعر النهائي 450 جنيه شاملة التوصيل، ممكن تأكيد التحويل؟"
        MessageIntentKind.URGENT_HELP -> "Urgent issue: server deploy failed, please review!"
        MessageIntentKind.GREETING -> "صباح الخير! أخبارك إيه؟"
        MessageIntentKind.GENERAL -> "Please check the shared document when free."
    }

    private fun normalizeText(raw: String): String {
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
        return COLLAPSE_WS_REGEX.replace(sb.toString(), " ").trim()
    }
}
