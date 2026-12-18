package com.privagpt.mobile.features.passaudit

import java.security.SecureRandom
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

enum class PasswordStrengthLevel(val labelAr: String) {
    VERY_WEAK("ضعيفة جداً — معرضة للكسر فوراً"),
    WEAK("ضعيفة — يسهل تخمينها"),
    FAIR("متوسطة — تحتاج تقوية"),
    STRONG("قوية وموثوقة"),
    EXCELLENT("ممتازة جداً ومقاومة للكسر")
}

data class PasswordAuditReport(
    val score0To100: Int,
    val entropyBits: Double,
    val level: PasswordStrengthLevel,
    val estimatedCrackTimeAr: String,
    val warningsAr: List<String>
)

/**
 * Pure Kotlin offline password entropy auditor, pattern weakness detector,
 * and memorable high-entropy passphrase generator.
 */
object PasswordAuditorEngine {

    private val random = SecureRandom()

    private val COMMON_WEAK_STEMS = listOf(
        "password", "qwerty", "123456", "12345678", "admin", "welcome", "iloveyou", "pass123", "dragon", "letmein", "000000"
    )

    private val WORD_LIST = listOf(
        "atlas", "cedar", "prism", "falcon", "harbor", "summit", "orbit", "anchor",
        "crystal", "breeze", "lantern", "compass", "quartz", "horizon", "thunder", "velvet",
        "oasis", "falcon", "ember", "nectar", "beacon", "cobalt", "matrix", "canyon",
        "shield", "planet", "meadow", "glacier", "signal", "spark", "river", "forest",
        "nimbus", "marble", "zenith", "cactus", "desert", "bridge", "tunnel", "candle",
        "temple", "silver", "golden", "violet", "indigo", "copper", "bamboo", "rocket"
    )

    fun audit(password: String): PasswordAuditReport {
        if (password.isEmpty()) {
            return PasswordAuditReport(0, 0.0, PasswordStrengthLevel.VERY_WEAK, "0 ثانية", listOf("أدخل كلمة سر لفحصها."))
        }

        val hasLower = password.any { it in 'a'..'z' }
        val hasUpper = password.any { it in 'A'..'Z' }
        val hasDigit = password.any { it.isDigit() }
        val hasSymbol = password.any { !it.isLetterOrDigit() }
        val hasUnicode = password.any { it.code > 127 }

        var pool = 0
        if (hasLower) pool += 26
        if (hasUpper) pool += 26
        if (hasDigit) pool += 10
        if (hasSymbol) pool += 32
        if (hasUnicode) pool += 64
        pool = pool.coerceAtLeast(10)

        var entropy = password.length * log2(pool.toDouble())
        val warnings = mutableListOf<String>()

        if (password.length < 10) warnings += "الطول أقل من 10 خانات (الأفضل 12+)."
        if (!hasUpper || !hasLower) warnings += "امزج بين الحروف الكبيرة والصغيرة."
        if (!hasDigit) warnings += "أضف أرقاماً لتوسيع احتمال التخمين."
        if (!hasSymbol) warnings += "أضف رموزاً مثل ! @ # % لرفع التعقيد."

        val low = password.lowercase()
        if (COMMON_WEAK_STEMS.any { low.contains(it) }) {
            entropy *= 0.35
            warnings += "تحتوي على كلمة شائعة موجودة في قواميس الاختراق!"
        }
        if (hasSequentialRun(low)) {
            entropy *= 0.68
            warnings += "تحتوي على تسلسل واضح مثل 1234 أو abcd."
        }
        if (Regex("""(.)\1{2,}""").containsMatchIn(password)) {
            entropy *= 0.72
            warnings += "تحتوي على تكرار متتابع لنفس الحرف."
        }
        if (Regex("""(19\d\d|20\d\d)""").containsMatchIn(password)) {
            entropy *= 0.85
            warnings += "تحتوي على رقم سنة ميلاد يسهل تخمينه."
        }

        val cleanEntropy = ((entropy * 10.0).roundToInt() / 10.0).coerceAtLeast(1.0)
        val score = ((cleanEntropy / 85.0) * 100.0).roundToInt().coerceIn(2, 100)
        val level = when {
            score >= 82 -> PasswordStrengthLevel.EXCELLENT
            score >= 64 -> PasswordStrengthLevel.STRONG
            score >= 42 -> PasswordStrengthLevel.FAIR
            score >= 22 -> PasswordStrengthLevel.WEAK
            else -> PasswordStrengthLevel.VERY_WEAK
        }

        // Offline GPU brute force benchmark ~1e10 guesses/sec
        val sec = (2.0.pow(cleanEntropy.coerceAtMost(95.0))) / 10_000_000_000.0
        val timeAr = when {
            sec < 1.0 -> "أقل من ثانية ⚡"
            sec < 60.0 -> "${sec.roundToInt()} ثانية"
            sec < 3600.0 -> "${(sec / 60).roundToInt()} دقيقة"
            sec < 86_400.0 -> "${(sec / 3600).roundToInt()} ساعة"
            sec < 31_536_000.0 -> "${(sec / 86_400).roundToInt()} يوم"
            sec < 3.1536e9 -> "${(sec / 31_536_000).roundToInt()} سنة"
            else -> "قرون عديدة (آمنة جداً 🛡️)"
        }

        val finalWarnings = if (warnings.isEmpty()) listOf("ممتاز! لم تُكتشف أنماط ضعف واضحة.") else warnings.distinct()
        return PasswordAuditReport(score, cleanEntropy, level, timeAr, finalWarnings)
    }

    private fun hasSequentialRun(s: String): Boolean {
        if (s.length < 4) return false
        var asc = 1
        var desc = 1
        for (i in 1 until s.length) {
            val d = s[i].code - s[i - 1].code
            asc = if (d == 1) asc + 1 else 1
            desc = if (d == -1) desc + 1 else 1
            if (asc >= 4 || desc >= 4) return true
        }
        return false
    }

    fun generatePassphrase(
        wordCount: Int = 4,
        separator: String = "-",
        capitalize: Boolean = true,
        appendDigitsAndSymbol: Boolean = true
    ): String {
        val count = wordCount.coerceIn(3, 8)
        val picked = (1..count).map {
            val w = WORD_LIST[random.nextInt(WORD_LIST.size)]
            if (capitalize) w.replaceFirstChar { it.uppercaseChar() } else w
        }.toMutableList()
        if (appendDigitsAndSymbol) {
            val num = 10 + random.nextInt(90)
            val sym = "!@#%&*"[random.nextInt(6)]
            picked[picked.lastIndex] = "${picked.last()}$num$sym"
        }
        return picked.joinToString(separator)
    }
}
