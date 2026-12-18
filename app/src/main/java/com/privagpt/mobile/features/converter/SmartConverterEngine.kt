package com.privagpt.mobile.features.converter

import kotlin.math.round

enum class ConverterCategory(val labelAr: String) {
    CURRENCY("💱 عملات"),
    LENGTH("📏 طول"),
    WEIGHT("⚖️ وزن"),
    TEMP("🌡️ حرارة"),
    DATA("💾 بيانات"),
    SPEED("⚡ سرعة"),
    AREA("📐 مساحة")
}

data class UnitSpec(val code: String, val label: String, val toBaseFactor: Double)

data class ConversionResult(
    val inputValue: Double,
    val fromUnit: String,
    val outputValue: Double,
    val toUnit: String,
    val formattedText: String
)

data class DiscountVatResult(
    val originalPrice: Double,
    val discountAmount: Double,
    val discountedPrice: Double,
    val vatAmount: Double,
    val finalTotal: Double
)

/**
 * Pure Kotlin instant unit, currency, natural-query, and Discount+VAT calculator.
 */
object SmartConverterEngine {

    val DEFAULT_CURRENCY_PER_USD: Map<String, Double> = linkedMapOf(
        "USD" to 1.0,
        "EGP" to 49.50,
        "SAR" to 3.75,
        "AED" to 3.6725,
        "KWD" to 0.307,
        "EUR" to 0.92,
        "GBP" to 0.79
    )

    val UNITS_BY_CATEGORY: Map<ConverterCategory, List<UnitSpec>> = mapOf(
        ConverterCategory.CURRENCY to DEFAULT_CURRENCY_PER_USD.keys.map { UnitSpec(it, it, 1.0) },
        ConverterCategory.LENGTH to listOf(
            UnitSpec("M", "متر (m)", 1.0),
            UnitSpec("KM", "كيلومتر (km)", 1000.0),
            UnitSpec("CM", "سم (cm)", 0.01),
            UnitSpec("MI", "ميل (mi)", 1609.344),
            UnitSpec("FT", "قدم (ft)", 0.3048),
            UnitSpec("IN", "بوصة (in)", 0.0254)
        ),
        ConverterCategory.WEIGHT to listOf(
            UnitSpec("KG", "كيلوجرام (kg)", 1.0),
            UnitSpec("G", "جرام (g)", 0.001),
            UnitSpec("LB", "باوند (lb)", 0.45359237),
            UnitSpec("OZ", "أونصة (oz)", 0.0283495)
        ),
        ConverterCategory.TEMP to listOf(
            UnitSpec("C", "سيلزيوس (°C)", 1.0),
            UnitSpec("F", "فهرنهايت (°F)", 1.0),
            UnitSpec("K", "كلفن (K)", 1.0)
        ),
        ConverterCategory.DATA to listOf(
            UnitSpec("KB", "كيلوبايت (KB)", 1.0),
            UnitSpec("MB", "ميجابايت (MB)", 1024.0),
            UnitSpec("GB", "جيجابايت (GB)", 1024.0 * 1024.0),
            UnitSpec("TB", "تيرابايت (TB)", 1024.0 * 1024.0 * 1024.0)
        ),
        ConverterCategory.SPEED to listOf(
            UnitSpec("KMH", "كم/س (km/h)", 1.0),
            UnitSpec("MS", "م/ث (m/s)", 3.6),
            UnitSpec("MPH", "ميل/س (mph)", 1.609344)
        ),
        ConverterCategory.AREA to listOf(
            UnitSpec("SQM", "م² (m²)", 1.0),
            UnitSpec("SQFT", "قدم² (ft²)", 0.09290304),
            UnitSpec("FEDDAN", "فدان مصري", 4200.83),
            UnitSpec("ACRE", "أكر (Acre)", 4046.8564)
        )
    )

    private val ALIAS_TO_CODE = mapOf(
        "دولار" to "USD", "usd" to "USD", "$" to "USD",
        "جنيه" to "EGP", "egp" to "EGP", "le" to "EGP",
        "ريال" to "SAR", "sar" to "SAR",
        "درهم" to "AED", "aed" to "AED",
        "دينار" to "KWD", "kwd" to "KWD",
        "يورو" to "EUR", "eur" to "EUR",
        "استرليني" to "GBP", "gbp" to "GBP",
        "متر" to "M", "m" to "M", "meter" to "M", "meters" to "M",
        "كم" to "KM", "كيلومتر" to "KM", "km" to "KM",
        "سم" to "CM", "cm" to "CM",
        "ميل" to "MI", "mi" to "MI", "mile" to "MI", "miles" to "MI",
        "قدم" to "FT", "ft" to "FT", "feet" to "FT",
        "بوصة" to "IN", "in" to "IN", "inch" to "IN",
        "كيلو" to "KG", "كجم" to "KG", "kg" to "KG",
        "جرام" to "G", "g" to "G",
        "باوند" to "LB", "lb" to "LB", "lbs" to "LB",
        "أونصة" to "OZ", "oz" to "OZ",
        "c" to "C", "سيلزيوس" to "C", "مئوية" to "C",
        "f" to "F", "فهرنهايت" to "F",
        "k" to "K", "كلفن" to "K",
        "kb" to "KB", "mb" to "MB", "gb" to "GB", "tb" to "TB",
        "kmh" to "KMH", "km/h" to "KMH", "mph" to "MPH", "m/s" to "MS", "ms" to "MS",
        "sqm" to "SQM", "m2" to "SQM", "sqft" to "SQFT", "ft2" to "SQFT",
        "فدان" to "FEDDAN", "feddan" to "FEDDAN", "acre" to "ACRE"
    )

    private val QUERY_REGEX = Regex("""^\s*(-?\d+(?:[.,]\d+)?)\s*([^\s]+)\s+(?:to|in|->|=|إلى|الى|ل|ب)\s+([^\s]+)\s*$""", RegexOption.IGNORE_CASE)

    fun normalizeUnit(raw: String): String =
        ALIAS_TO_CODE[raw.trim().lowercase()] ?: raw.trim().uppercase()

    fun findCategoryForPair(fromCode: String, toCode: String): ConverterCategory? {
        if (fromCode in DEFAULT_CURRENCY_PER_USD && toCode in DEFAULT_CURRENCY_PER_USD) {
            return ConverterCategory.CURRENCY
        }
        return UNITS_BY_CATEGORY.entries.firstOrNull { (cat, specs) ->
            cat != ConverterCategory.CURRENCY &&
                specs.any { it.code == fromCode } &&
                specs.any { it.code == toCode }
        }?.key
    }

    fun convert(
        value: Double,
        fromRaw: String,
        toRaw: String,
        currencyPerUsd: Map<String, Double> = DEFAULT_CURRENCY_PER_USD
    ): Double? {
        val from = normalizeUnit(fromRaw)
        val to = normalizeUnit(toRaw)
        val cat = findCategoryForPair(from, to) ?: return null

        val rawOut = when (cat) {
            ConverterCategory.CURRENCY -> {
                val rFrom = currencyPerUsd[from]?.takeIf { it > 0.0 } ?: return null
                val rTo = currencyPerUsd[to]?.takeIf { it > 0.0 } ?: return null
                (value / rFrom) * rTo
            }
            ConverterCategory.TEMP -> {
                val celsius = when (from) {
                    "C" -> value
                    "F" -> (value - 32.0) * 5.0 / 9.0
                    "K" -> value - 273.15
                    else -> return null
                }
                when (to) {
                    "C" -> celsius
                    "F" -> celsius * 9.0 / 5.0 + 32.0
                    "K" -> celsius + 273.15
                    else -> return null
                }
            }
            else -> {
                val specs = UNITS_BY_CATEGORY[cat] ?: return null
                val fSpec = specs.firstOrNull { it.code == from } ?: return null
                val tSpec = specs.firstOrNull { it.code == to } ?: return null
                (value * fSpec.toBaseFactor) / tSpec.toBaseFactor
            }
        }
        return round4(rawOut)
    }

    fun evaluateQuery(
        query: String,
        currencyPerUsd: Map<String, Double> = DEFAULT_CURRENCY_PER_USD
    ): ConversionResult? {
        val match = QUERY_REGEX.matchEntire(query.trim()) ?: return null
        val num = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val from = normalizeUnit(match.groupValues[2])
        val to = normalizeUnit(match.groupValues[3])
        val res = convert(num, from, to, currencyPerUsd) ?: return null
        return ConversionResult(
            inputValue = num,
            fromUnit = from,
            outputValue = res,
            toUnit = to,
            formattedText = "${formatNum(num)} $from = ${formatNum(res)} $to"
        )
    }

    fun computeDiscountAndVat(originalPrice: Double, discountPct: Double, vatPct: Double): DiscountVatResult {
        val price = originalPrice.coerceAtLeast(0.0)
        val dPct = discountPct.coerceIn(0.0, 100.0)
        val vPct = vatPct.coerceIn(0.0, 100.0)
        val disc = round2(price * dPct / 100.0)
        val afterDisc = round2(price - disc)
        val vat = round2(afterDisc * vPct / 100.0)
        return DiscountVatResult(
            originalPrice = round2(price),
            discountAmount = disc,
            discountedPrice = afterDisc,
            vatAmount = vat,
            finalTotal = round2(afterDisc + vat)
        )
    }

    fun formatNum(v: Double): String {
        val r = round4(v)
        return if (r % 1.0 == 0.0) r.toLong().toString() else r.toString().trimEnd('0').trimEnd('.')
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
    private fun round4(v: Double): Double = round(v * 10_000.0) / 10_000.0
}
