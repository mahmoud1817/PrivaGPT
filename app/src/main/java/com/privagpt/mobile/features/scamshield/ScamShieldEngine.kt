package com.privagpt.mobile.features.scamshield

enum class ScamVerdict(val labelAr: String, val emoji: String) {
    SAFE("آمن مبدئياً", "✅"),
    CAUTION("مشتبه فيه — تحقّق جيداً", "⚠️"),
    DANGEROUS("خطر احتيال مرتفع — لا تضغط!", "🚨")
}

data class ScamAssessment(
    val verdict: ScamVerdict,
    val riskScore: Int,
    val reasonsAr: List<String>,
    val urls: List<String>,
    val hosts: List<String>
)

/**
 * Pure Kotlin offline SMS/Link phishing & scam detector supporting Arabic and English vectors.
 */
object ScamShieldEngine {

    private val URL_REGEX = Regex("""(?:https?://|www\.)[^\s<>"'()]+""", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN_REGEX = Regex("""\b([a-z0-9-]{2,}\.(?:xyz|top|click|zip|tk|ml|ga|cfd|icu|bit\.ly|com|net|org)/[^\s]*)""", RegexOption.IGNORE_CASE)
    private val IP_HOST_REGEX = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")

    private val URL_SHORTENERS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "cutt.ly", "rb.gy", "is.gd", "shorturl.at", "ow.ly", "rebrand.ly"
    )
    private val RISKY_TLDS = setOf(".xyz", ".top", ".click", ".zip", ".tk", ".ml", ".ga", ".cfd", ".icu", ".gq", ".cf")
    private val SENSITIVE_PATH_WORDS = listOf("login", "verify", "update", "bank", "secure", "kyc", "otp", "wallet", "password", "confirm")
    private val SPOOFED_BRANDS = listOf("paypa1", "instapay-", "nbe-", "cib-", "banquemisr-", "vodafone-", "etisalat-", "orange-", "aramex-", "dhl-", "apple-id", "micros0ft", "faceb00k")

    private val URGENT_PHISHING_PHRASES = listOf(
        "تم إيقاف حسابك" to 32,
        "تم ايقاف حسابك" to 32,
        "تم حظر حسابك" to 32,
        "تم تعليق بطاقتك" to 32,
        "تحديث البيانات البنكية" to 28,
        "كود التحقق" to 22,
        "ارسل الكود" to 30,
        "ربحت جائزة" to 30,
        "مبروك الفوز" to 26,
        "اضغط هنا فوراً" to 25,
        "رسوم جمركية" to 22,
        "account suspended" to 30,
        "verify your account" to 28,
        "urgent action required" to 28,
        "claim your prize" to 28,
        "share your otp" to 35,
        "send otp" to 32,
        "won a lottery" to 30,
        "unusual login" to 20,
        "confirm your pin" to 35,
        "cvv" to 22
    )

    fun extractUrls(text: String): List<String> {
        val explicit = URL_REGEX.findAll(text).map { it.value.trimEnd('.', ',', ';', ')') }
        val bare = BARE_DOMAIN_REGEX.findAll(text).map { "https://${it.groupValues[1]}" }
        return (explicit + bare)
            .map { if (it.startsWith("www.", ignoreCase = true)) "https://$it" else it }
            .distinctBy { it.lowercase() }
            .toList()
    }

    fun extractHost(url: String): String {
        val noScheme = url.substringAfter("://", url)
        val authority = noScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfter('@')
        return hostPort.substringBefore(':').lowercase()
    }

    fun analyze(rawText: String): ScamAssessment {
        val text = rawText.trim()
        if (text.isEmpty()) {
            return ScamAssessment(ScamVerdict.SAFE, 0, emptyList(), emptyList(), emptyList())
        }

        val urls = extractUrls(text)
        val hosts = urls.map { extractHost(it) }.filter { it.isNotBlank() }.distinct()
        val reasons = mutableListOf<String>()
        var score = 0

        for (url in urls) {
            val noScheme = url.substringAfter("://", url)
            val authority = noScheme.substringBefore('/')
            val host = extractHost(url)
            val lowerUrl = url.lowercase()

            if (authority.contains('@')) {
                score += 40
                reasons += "الرابط يحتوي على '@' لإخفاء الموقع الحقيقي ($url)"
            }
            if (host.startsWith("xn--") || host.contains(".xn--")) {
                score += 35
                reasons += "النطاق يستخدم Punycode (xn--) للتنكر بحروف مشابهة: $host"
            }
            if (IP_HOST_REGEX.matches(host)) {
                score += 35
                reasons += "الرابط يوجّه لعنوان IP خام بدلاً من نطاق رسمي: $host"
            }
            if (URL_SHORTENERS.any { host == it || host.endsWith(".$it") }) {
                score += 22
                reasons += "رابط مختصر يخفي الوجهة النهائية: $host"
            }
            if (RISKY_TLDS.any { host.endsWith(it) }) {
                score += 28
                reasons += "امتداد نطاق عالي الخطورة شائع في التصيد: $host"
            }
            if (SPOOFED_BRANDS.any { host.contains(it) }) {
                score += 40
                reasons += "اشتباه انتحال علامة تجارية أو بنكية في النطاق: $host"
            }
            if (lowerUrl.startsWith("http://") && SENSITIVE_PATH_WORDS.any { lowerUrl.contains(it) }) {
                score += 25
                reasons += "نموذج دخول أو تحقق بدون تشفير HTTPS"
            }
        }

        val lowText = text.lowercase()
        URGENT_PHISHING_PHRASES.forEach { (phrase, weight) ->
            if (lowText.contains(phrase.lowercase())) {
                score += weight
                reasons += "تطابق عبارة احتيال/ضغط استعجال شائعة: \"$phrase\""
            }
        }

        val clampedScore = score.coerceIn(0, 100)
        val verdict = when {
            clampedScore >= 55 -> ScamVerdict.DANGEROUS
            clampedScore >= 20 -> ScamVerdict.CAUTION
            else -> ScamVerdict.SAFE
        }

        val finalReasons = if (reasons.isEmpty() && verdict == ScamVerdict.SAFE) {
            listOf("لم يتم العثور على مؤشرات تصيد أو انتحال معروفة محلياً.")
        } else {
            reasons.distinct()
        }

        return ScamAssessment(
            verdict = verdict,
            riskScore = clampedScore,
            reasonsAr = finalReasons,
            urls = urls,
            hosts = hosts
        )
    }
}
