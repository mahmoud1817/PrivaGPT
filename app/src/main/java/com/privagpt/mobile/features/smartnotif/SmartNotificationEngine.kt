package com.privagpt.mobile.features.smartnotif

import com.privagpt.mobile.core.perception.PrivacyRedactor
import java.util.Locale

enum class NotificationPriorityBucket(val label: String, val sortOrder: Int) {
    URGENT("🚨 Urgent & Delivery", 0),
    PEOPLE("💬 Direct Messages", 1),
    WORK("📌 Work & Schedule", 2),
    NOISE("🔕 Promos & Low Priority", 3)
}

data class CapturedNotificationItem(
    val id: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val timestampMs: Long
)

data class ClassifiedNotification(
    val item: CapturedNotificationItem,
    val bucket: NotificationPriorityBucket,
    val containsSensitiveOtp: Boolean,
    val maskedBody: String
)

data class NotificationDigestSummary(
    val totalCount: Int,
    val urgentCount: Int,
    val peopleCount: Int,
    val workCount: Int,
    val mutedNoiseCount: Int,
    val headlineDigest: String,
    val classified: List<ClassifiedNotification>
)

/**
 * Pure Kotlin Smart Notification Classifier & Executive Digest Engine:
 * <3ms offline priority sorting across Urgent/Delivery, People, Work, and Noise,
 * with built-in OTP/card sensitivity masking and Markdown export.
 */
object SmartNotificationEngine {

    private val OTP_PATTERN = Regex(
        """(?iu)(?:otp|code|verification|pin|passcode|رمز|تحقق|تأكيد|كود)\b[^\d\n]{0,24}(\d{4,8})\b"""
    )
    private val OTP_BEFORE_KEYWORD_PATTERN = Regex(
        """(?iu)\b(\d{4,8})\b[^\d\n]{0,24}\b(?:otp|code|verification|pin|passcode|رمز|تحقق|تأكيد|كود)\b"""
    )
    private val OTP_STANDALONE_PATTERN = Regex("""^\s*(?:[A-Za-z]-)?(\d{4,8})\s*$""")
    private val CARD_PATTERN = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val API_PATTERN = Regex("""\b(sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9]{20,})\b""")

    private val URGENT_CUES = listOf(
        "otp", "verification", "verified", "code", "bank", "instapay", "debited", "withdrawal",
        "courier", "driver", "arriving", "arrived", "urgent", "emergency", "security alert",
        "رمز", "تحقق", "كود", "تأكيد", "مندوب", "وصل", "تحت البيت", "عاجل", "بنك", "سحب", "انستاباي"
    )
    private val NOISE_CUES = listOf(
        "% off", "off today", "flash sale", "big sale", "discount", "promo", "coupon", "unsubscribe",
        "limited offer", "special offer", "free coins", "new episode", "trending",
        "خصم", "تخفيضات", "عرض حصري", "عرض محدود", "كوبون", "تسوق الآن"
    )
    private val PEOPLE_PACKAGES_OR_CUES = listOf(
        "whatsapp", "telegram", "messenger", "signal", "viber", "messages", "sms", "smsmms",
        "واتساب", "تليجرام", "رسالة"
    )
    private val WORK_PACKAGES_OR_CUES = listOf(
        "calendar", "slack", "teams", "gmail", "outlook", "jira", "meet", "zoom",
        "meeting", "deadline", "sprint", "review", "اجتماع", "موعد", "مراجعة", "بريد"
    )

    fun analyzeNotifications(
        items: List<CapturedNotificationItem>,
        maskSensitive: Boolean = true
    ): NotificationDigestSummary {
        if (items.isEmpty()) {
            return NotificationDigestSummary(
                totalCount = 0,
                urgentCount = 0,
                peopleCount = 0,
                workCount = 0,
                mutedNoiseCount = 0,
                headlineDigest = "No notifications captured yet. Load Demo Burst or enable Notification Access.",
                classified = emptyList()
            )
        }

        val classified = items.map { item ->
            val combined = "${item.packageName} ${item.appLabel} ${item.title} ${item.body}".lowercase(Locale.ROOT)
            val bodyCombined = "${item.title} ${item.body}"
            val hasOtp = containsOtp(item.title) || containsOtp(item.body) || containsOtp(bodyCombined)
            val hasCardOrApi = CARD_PATTERN.containsMatchIn(bodyCombined) || API_PATTERN.containsMatchIn(bodyCombined)
            val isSensitive = hasOtp || hasCardOrApi

            val bucket = classify(combined, item.packageName.lowercase(Locale.ROOT), hasOtp)
            val safeTitle = if (maskSensitive) {
                PrivacyRedactor.redactText(maskSensitiveDigits(item.title)).first.orEmpty()
            } else {
                item.title
            }
            val masked = if (maskSensitive) {
                PrivacyRedactor.redactText(maskSensitiveDigits(item.body)).first.orEmpty()
            } else {
                item.body
            }

            ClassifiedNotification(
                item = item.copy(title = safeTitle),
                bucket = bucket,
                containsSensitiveOtp = isSensitive,
                maskedBody = masked
            )
        }.sortedWith(
            compareBy<ClassifiedNotification> { it.bucket.sortOrder }
                .thenByDescending { it.item.timestampMs }
        )

        val urgentCount = classified.count { it.bucket == NotificationPriorityBucket.URGENT }
        val peopleCount = classified.count { it.bucket == NotificationPriorityBucket.PEOPLE }
        val workCount = classified.count { it.bucket == NotificationPriorityBucket.WORK }
        val noiseCount = classified.count { it.bucket == NotificationPriorityBucket.NOISE }

        val topHighlights = classified
            .filter { it.bucket == NotificationPriorityBucket.URGENT || it.bucket == NotificationPriorityBucket.PEOPLE }
            .take(3)
            .map { "${it.item.appLabel}: ${it.item.title}" }

        val headline = buildString {
            append("Focus: $urgentCount Urgent, $peopleCount People, $workCount Work")
            if (noiseCount > 0) append(" ($noiseCount promos muted)")
            if (topHighlights.isNotEmpty()) {
                append("\n• Top: ${topHighlights.joinToString(" | ")}")
            }
        }

        return NotificationDigestSummary(
            totalCount = classified.size,
            urgentCount = urgentCount,
            peopleCount = peopleCount,
            workCount = workCount,
            mutedNoiseCount = noiseCount,
            headlineDigest = headline,
            classified = classified
        )
    }

    private fun classify(combinedLower: String, pkgLower: String, hasOtp: Boolean): NotificationPriorityBucket {
        if (hasOtp || URGENT_CUES.any { combinedLower.contains(it) }) {
            return NotificationPriorityBucket.URGENT
        }
        if (NOISE_CUES.any { combinedLower.contains(it) }) {
            return NotificationPriorityBucket.NOISE
        }
        if (PEOPLE_PACKAGES_OR_CUES.any { pkgLower.contains(it) || combinedLower.contains(it) }) {
            return NotificationPriorityBucket.PEOPLE
        }
        if (WORK_PACKAGES_OR_CUES.any { pkgLower.contains(it) || combinedLower.contains(it) }) {
            return NotificationPriorityBucket.WORK
        }
        return NotificationPriorityBucket.WORK
    }

    internal fun containsOtp(text: String): Boolean =
        OTP_PATTERN.containsMatchIn(text) ||
            OTP_BEFORE_KEYWORD_PATTERN.containsMatchIn(text) ||
            OTP_STANDALONE_PATTERN.matches(text)

    internal fun maskSensitiveDigits(body: String): String {
        var out = OTP_PATTERN.replace(body) { match ->
            val digits = match.groupValues[1]
            match.value.replace(digits, "••••••")
        }
        out = OTP_BEFORE_KEYWORD_PATTERN.replace(out) { match ->
            val digits = match.groupValues[1]
            match.value.replace(digits, "••••••")
        }
        if (OTP_STANDALONE_PATTERN.matches(out)) {
            out = "••••••"
        }
        out = CARD_PATTERN.replace(out) { "•••• •••• ••••" }
        out = API_PATTERN.replace(out) { "[REDACTED_TOKEN]" }
        return out
    }

    fun formatMarkdownDigest(summary: NotificationDigestSummary, stamp: String): String = buildString {
        appendLine("# Smart Notifications Digest — $stamp")
        appendLine()
        appendLine(summary.headlineDigest)
        appendLine()
        summary.classified.forEachIndexed { idx, entry ->
            appendLine("${idx + 1}. [${entry.bucket.label}] **${entry.item.appLabel} — ${entry.item.title}**")
            appendLine("   ${entry.maskedBody}")
        }
    }.trim()

    fun sampleNotificationBurst(nowMs: Long = System.currentTimeMillis()): List<CapturedNotificationItem> = listOf(
        CapturedNotificationItem(
            id = "n1",
            packageName = "com.talabat.courier",
            appLabel = "Talabat",
            title = "مندوب التوصيل وصل",
            body = "الكابتن أمام العمارة ومعه طلبك الآن.",
            timestampMs = nowMs - 30_000L
        ),
        CapturedNotificationItem(
            id = "n2",
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            title = "Ahmed Tarek",
            body = "ممكن نراجع اجتماع بكرة الساعة 3؟",
            timestampMs = nowMs - 60_000L
        ),
        CapturedNotificationItem(
            id = "n3",
            packageName = "com.bank.egypt",
            appLabel = "Bank Alert",
            title = "Verification OTP",
            body = "Your verification code is 492817. Do not share with anyone.",
            timestampMs = nowMs - 120_000L
        ),
        CapturedNotificationItem(
            id = "n4",
            packageName = "com.google.android.calendar",
            appLabel = "Calendar",
            title = "Q4 Mobile Architecture Sync",
            body = "Starts in 20 minutes with Engineering team.",
            timestampMs = nowMs - 180_000L
        ),
        CapturedNotificationItem(
            id = "n5",
            packageName = "com.shop.promo",
            appLabel = "MegaShop",
            title = "Flash Sale 70% OFF Today!",
            body = "Limited offer ends tonight — shop exclusive deals now!",
            timestampMs = nowMs - 240_000L
        ),
        CapturedNotificationItem(
            id = "n6",
            packageName = "com.food.ads",
            appLabel = "DealsApp",
            title = "عرض حصري وخصم 50%",
            body = "استخدم كوبون التوفير الآن على كل المطاعم.",
            timestampMs = nowMs - 300_000L
        )
    )
}
