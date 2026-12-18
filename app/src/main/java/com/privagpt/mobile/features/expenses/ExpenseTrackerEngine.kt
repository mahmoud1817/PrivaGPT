package com.privagpt.mobile.features.expenses

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.round

enum class ExpenseCategory(val labelAr: String, val emoji: String) {
    FOOD("طعام ومشروبات", "🍔"),
    TRANSPORT("مواصلات", "🚕"),
    BILLS("فواتير واشتراكات", "💡"),
    SHOPPING("تسوق", "🛍️"),
    STUDY("دراسة وعمل", "📚"),
    OTHER("أخرى", "📌")
}

@Keep
@Serializable
data class ExpenseItem(
    val id: String,
    val title: String,
    val amount: Double,
    val currency: String = "EGP",
    val category: ExpenseCategory,
    val createdAtMs: Long
)

data class SplitBillResult(
    val subtotal: Double,
    val taxAmount: Double,
    val serviceAmount: Double,
    val total: Double,
    val perPerson: Double,
    val people: Int
)

/**
 * Pure Kotlin Arabic/English natural-language expense parser, category summarizer, and split-bill engine.
 */
object ExpenseTrackerEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val AMOUNT_REGEX = Regex("""\d+(?:[.,]\d+)?""")

    private val CURRENCY_MAP = mapOf(
        "usd" to "USD", "$" to "USD", "دولار" to "USD",
        "sar" to "SAR", "ريال" to "SAR",
        "aed" to "AED", "درهم" to "AED",
        "eur" to "EUR", "يورو" to "EUR",
        "egp" to "EGP", "جنيه" to "EGP", "ج" to "EGP"
    )

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            when (c) {
                in '٠'..'٩' -> sb.append(('0'.code + (c.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (c.code - '۰'.code)).toChar())
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun categorize(text: String): ExpenseCategory {
        val low = text.lowercase()
        return when {
            listOf("قهوة", "نسكافيه", "شاي", "فطار", "غداء", "عشاء", "مطعم", "سندوتش", "اكل", "أكل", "coffee", "food", "lunch", "dinner", "cafe", "pizza", "burger")
                .any { low.contains(it) } -> ExpenseCategory.FOOD
            listOf("اوبر", "أوبر", "كريم", "تاكسي", "مواصلات", "مترو", "قطر", "بنزين", "uber", "careem", "taxi", "bus", "fuel", "metro", "gas")
                .any { low.contains(it) } -> ExpenseCategory.TRANSPORT
            listOf("كهرباء", "مياه", "غاز", "نت", "انترنت", "باقة", "اشتراك", "إيجار", "ايجار", "فاتورة", "bill", "wifi", "internet", "rent", "mobile", "netflix")
                .any { low.contains(it) } -> ExpenseCategory.BILLS
            listOf("شراء", "ملابس", "هدية", "امازون", "أمازون", "سوق", "جزمة", "شنطة", "shop", "amazon", "clothes", "market", "mall")
                .any { low.contains(it) } -> ExpenseCategory.SHOPPING
            listOf("كتاب", "كورس", "جامعة", "مذكرة", "طباعة", "مكتبة", "أدوات", "book", "course", "study", "print", "notebook", "office")
                .any { low.contains(it) } -> ExpenseCategory.STUDY
            else -> ExpenseCategory.OTHER
        }
    }

    fun parseQuickExpense(
        rawInput: String,
        nowMs: Long,
        defaultCurrency: String = "EGP"
    ): ExpenseItem? {
        val normalized = normalizeDigits(rawInput).trim()
        if (normalized.isEmpty()) return null
        val match = AMOUNT_REGEX.find(normalized) ?: return null
        val amount = match.value.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null

        var currency = defaultCurrency
        val afterRemovingAmount = normalized.removeRange(match.range).trim()
        val words = afterRemovingAmount.split(Regex("\\s+")).filter { it.isNotBlank() }.toMutableList()
        val iter = words.iterator()
        while (iter.hasNext()) {
            val token = iter.next().lowercase().trim('.', ',', '،')
            CURRENCY_MAP[token]?.let { matchedCur ->
                currency = matchedCur
                iter.remove()
            }
        }
        val title = words.joinToString(" ").trim().ifBlank { "مصروف سريع" }
        return ExpenseItem(
            id = "exp_${nowMs}_${title.hashCode()}",
            title = title,
            amount = round2(amount),
            currency = currency,
            category = categorize(title),
            createdAtMs = nowMs
        )
    }

    fun totalAmount(items: List<ExpenseItem>): Double =
        round2(items.sumOf { it.amount })

    fun summarizeByCategory(items: List<ExpenseItem>): Map<ExpenseCategory, Double> =
        ExpenseCategory.entries.mapNotNull { cat ->
            val sum = round2(items.filter { it.category == cat }.sumOf { it.amount })
            if (sum > 0.0) cat to sum else null
        }.toMap()

    fun computeSplitBill(
        subtotal: Double,
        taxPercent: Double,
        servicePercent: Double,
        people: Int
    ): SplitBillResult {
        val safeSub = subtotal.coerceAtLeast(0.0)
        val tax = round2(safeSub * (taxPercent.coerceAtLeast(0.0) / 100.0))
        val service = round2(safeSub * (servicePercent.coerceAtLeast(0.0) / 100.0))
        val total = round2(safeSub + tax + service)
        val safePeople = people.coerceAtLeast(1)
        val perPerson = round2(total / safePeople)
        return SplitBillResult(
            subtotal = round2(safeSub),
            taxAmount = tax,
            serviceAmount = service,
            total = total,
            perPerson = perPerson,
            people = safePeople
        )
    }

    fun encodeList(items: List<ExpenseItem>): String = json.encodeToString(items)

    fun decodeList(raw: String?): List<ExpenseItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ExpenseItem>>(raw) }.getOrDefault(emptyList())
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
