package com.privagpt.mobile.features.screentranslate

import com.privagpt.mobile.core.LanguageCatalog
import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.features.calltranslate.InterpreterEngine
import com.privagpt.mobile.features.livesub.LiveSubtitleEngine
import java.util.Locale
import kotlin.math.roundToInt

data class TranslatedScreenBlock(
    val index: Int,
    val original: String,
    val translated: String,
    val unitHint: String? = null
)

data class ScreenTranslationResult(
    val appPackage: String,
    val targetLanguage: String,
    val blocks: List<TranslatedScreenBlock>,
    val inlineConversions: List<String>,
    val elapsedMs: Long
)

/**
 * Pure Kotlin Instant Screen Translator Engine:
 * <2ms offline UI/commerce dictionary + Smart Unit & Currency conversions ($ -> EGP, miles -> km, °F -> °C)
 * plus single-shot batch AI prompt builder/parser for full foreign-language screens.
 */
object ScreenTranslatorEngine {

    private val USD_REGEX = Regex("""(?i)\$\s*(\d+(?:,\d{3})*(?:\.\d+)?)|(\d+(?:,\d{3})*(?:\.\d+)?)\s*USD\b""")
    private val EUR_REGEX = Regex("""(?i)€\s*(\d+(?:,\d{3})*(?:\.\d+)?)|(\d+(?:,\d{3})*(?:\.\d+)?)\s*EUR\b""")
    private val SAR_REGEX = Regex("""(?i)(\d+(?:,\d{3})*(?:\.\d+)?)\s*SAR\b""")
    private val FAHRENHEIT_REGEX = Regex("""(?i)(-?\d+(?:\.\d+)?)\s*°F\b""")
    private val MILES_REGEX = Regex("""(?i)(\d+(?:,\d{3})*(?:\.\d+)?)\s*(?:miles|mile)\b""")
    private val LBS_REGEX = Regex("""(?i)(\d+(?:,\d{3})*(?:\.\d+)?)\s*(?:lbs|lb)\b""")
    private val BATCH_LINE_REGEX = Regex("""^\[?(\d+)]?[.):\-\s]+(.+)$""")
    private val NORMALIZE_PUNCT_REGEX = Regex("""[\p{P}\p{S}]""")
    private val COLLAPSE_WS_REGEX = Regex("""\s+""")

    // Bilingual UI & commerce phrases (English canonical + Arabic, French, German, Spanish, Turkish)
    private val UI_DICTIONARY: List<Map<String, String>> = listOf(
        row("Add to Cart", "أضف إلى السلة", "Ajouter au panier", "In den Warenkorb", "Añadir al carrito", "Sepete Ekle"),
        row("Checkout", "إتمام الشراء", "Paiement", "Zur Kasse", "Finalizar compra", "Ödeme"),
        row("Buy Now", "اشترِ الآن", "Acheter maintenant", "Jetzt kaufen", "Comprar ahora", "Şimdi Satın Al"),
        row("Free Express Shipping", "شحن سريع مجاني", "Livraison express gratuite", "Kostenloser Expressversand", "Envío exprés gratis", "Ücretsiz Hızlı Kargo"),
        row("Free Delivery", "توصيل مجاني", "Livraison gratuite", "Kostenlose Lieferung", "Envío gratis", "Ücretsiz Teslimat"),
        row("Flash Deal", "عرض خاطف", "Offre flash", "Blitzangebot", "Oferta relámpago", "Flaş Fırsat"),
        row("Flash Deal — Wireless Noise Cancelling Headphones", "عرض خاطف — سماعات لاسلكية عازلة للضوضاء", "Offre flash — Casque sans fil", "Blitzangebot — Kabellose Kopfhörer", "Oferta flash — Auriculares inalámbricos", "Flaş Fırsat — Kablosuz Kulaklık"),
        row("Order Summary", "ملخص الطلب", "Récapitulatif", "Bestellübersicht", "Resumen del pedido", "Sipariş Özeti"),
        row("Settings", "الإعدادات", "Paramètres", "Einstellungen", "Ajustes", "Ayarlar"),
        row("Notifications", "الإشعارات", "Notifications", "Benachrichtigungen", "Notificaciones", "Bildirimler"),
        row("Search", "بحث", "Rechercher", "Suchen", "Buscar", "Ara"),
        row("Save", "حفظ", "Enregistrer", "Speichern", "Guardar", "Kaydet"),
        row("Cancel", "إلغاء", "Annuler", "Abbrechen", "Cancelar", "İptal"),
        row("Confirm", "تأكيد", "Confirmer", "Bestätigen", "Confirmar", "Onayla"),
        row("Submit", "إرسال", "Soumettre", "Absenden", "Enviar", "Gönder"),
        row("Continue", "متابعة", "Continuer", "Weiter", "Continuar", "Devam Et"),
        row("Sign In", "تسجيل الدخول", "Se connecter", "Anmelden", "Iniciar sesión", "Giriş Yap"),
        row("Download", "تنزيل", "Télécharger", "Herunterladen", "Descargar", "İndir"),
        row("Share", "مشاركة", "Partager", "Teilen", "Compartir", "Paylaş"),
        row("Delete", "حذف", "Supprimer", "Löschen", "Eliminar", "Sil"),
        row("Back", "رجوع", "Retour", "Zurück", "Volver", "Geri"),
        row("Next", "التالي", "Suivant", "Weiter", "Siguiente", "İleri"),
        row("Battery", "البطارية", "Batterie", "Akku", "Batería", "Pil"),
        row("Wi-Fi", "واي فاي", "Wi-Fi", "WLAN", "Wi-Fi", "Wi-Fi"),
        row("Bluetooth", "البلوتوث", "Bluetooth", "Bluetooth", "Bluetooth", "Bluetooth"),
        row("Dark Mode", "الوضع الداكن", "Mode sombre", "Dunkelmodus", "Modo oscuro", "Karanlık Mod"),
        row("Discount", "خصم", "Remise", "Rabatt", "Descuento", "İndirim"),
        row("Total", "الإجمالي", "Total", "Gesamt", "Total", "Toplam"),
        row("Price", "السعر", "Prix", "Preis", "Precio", "Fiyat"),
        row("Tracking Number", "رقم التتبع", "Numéro de suivi", "Sendungsnummer", "Número de seguimiento", "Takip Numarası"),
        row("Delivered", "تم التوصيل", "Livré", "Geliefert", "Entregado", "Teslim Edildi"),
        row("Privacy Policy", "سياسة الخصوصية", "Politique de confidentialité", "Datenschutz", "Política de privacidad", "Gizlilik Politikası")
    )

    private val NORMALIZED_INDEX: Map<String, Map<String, String>> = buildMap {
        UI_DICTIONARY.forEach { entry ->
            entry.values.forEach { phrase ->
                putIfAbsent(normalizeLookup(phrase), entry)
            }
        }
    }

    private fun row(
        en: String,
        ar: String,
        fr: String,
        de: String,
        es: String,
        tr: String
    ): Map<String, String> = mapOf(
        "English" to en,
        "Arabic" to ar,
        "French" to fr,
        "German" to de,
        "Spanish" to es,
        "Turkish" to tr
    )

    fun detectUnitConversions(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()

        USD_REGEX.findAll(text).forEach { m ->
            val rawNum = (m.groupValues[1].ifBlank { m.groupValues[2] }).replace(",", "")
            rawNum.toDoubleOrNull()?.let { usd ->
                val egp = (usd * 50.0).roundToInt()
                found.add("${formatUsdLabel(m.value.trim(), rawNum)} ≈ ${formatCommaInt(egp)} EGP")
            }
        }
        EUR_REGEX.findAll(text).forEach { m ->
            val rawNum = (m.groupValues[1].ifBlank { m.groupValues[2] }).replace(",", "")
            rawNum.toDoubleOrNull()?.let { eur ->
                val egp = (eur * 54.0).roundToInt()
                found.add("${m.value.trim()} ≈ ${formatCommaInt(egp)} EGP")
            }
        }
        SAR_REGEX.findAll(text).forEach { m ->
            val rawNum = m.groupValues[1].replace(",", "")
            rawNum.toDoubleOrNull()?.let { sar ->
                val egp = (sar * 13.3).roundToInt()
                found.add("${m.value.trim()} ≈ ${formatCommaInt(egp)} EGP")
            }
        }
        FAHRENHEIT_REGEX.findAll(text).forEach { m ->
            m.groupValues[1].toDoubleOrNull()?.let { f ->
                val c = (f - 32.0) * 5.0 / 9.0
                found.add("${m.value.trim()} = ${String.format(Locale.US, "%.1f", c)}°C")
            }
        }
        MILES_REGEX.findAll(text).forEach { m ->
            m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { mi ->
                val km = mi * 1.61
                found.add("${m.value.trim()} ≈ ${String.format(Locale.US, "%.1f", km)} km")
            }
        }
        LBS_REGEX.findAll(text).forEach { m ->
            m.groupValues[1].replace(",", "").toDoubleOrNull()?.let { lbs ->
                val kg = lbs * 0.4536
                found.add("${m.value.trim()} ≈ ${String.format(Locale.US, "%.1f", kg)} kg")
            }
        }

        return found.toList()
    }

    private fun formatUsdLabel(matched: String, rawNum: String): String =
        if (matched.startsWith("$")) "$$rawNum" else "$rawNum USD"

    private fun formatCommaInt(value: Int): String =
        String.format(Locale.US, "%,d", value)

    fun translateSingleTextInstant(text: String, targetLanguage: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        val canonicalTarget = LanguageCatalog.byName(targetLanguage).name

        NORMALIZED_INDEX[normalizeLookup(clean)]?.get(canonicalTarget)?.let { return it }

        val guessedSrc = if (clean.any { it in '\u0600'..'\u06FF' }) "Arabic" else "English"
        InterpreterEngine.translateInstantOffline(clean, guessedSrc, canonicalTarget)?.let { return it }

        val quick = LiveSubtitleEngine.offlineQuickTranslate(clean, canonicalTarget)
        val langCode = LanguageCatalog.byName(canonicalTarget).code
        if (!quick.startsWith("[$langCode]")) {
            return quick
        }

        // Compose known phrase substitutions (e.g. Price/Free Shipping/Distance/Weather lines)
        if (canonicalTarget == "Arabic") {
            val replaced = composeKnownArabicTerms(clean)
            if (replaced != null) return replaced
        }
        return quick
    }

    private fun composeKnownArabicTerms(text: String): String? {
        var out = text
        var matched = false
        val replacements = listOf(
            "Price:" to "السعر:",
            "Free Express Shipping" to "شحن سريع مجاني",
            "Free Delivery" to "توصيل مجاني",
            "Warehouse distance:" to "مسافة المستودع:",
            "Weather:" to "الطقس:",
            "Add to Cart" to "أضف إلى السلة",
            "Checkout" to "إتمام الشراء"
        )
        for ((src, dst) in replacements) {
            if (out.contains(src, ignoreCase = true)) {
                out = out.replace(src, dst, ignoreCase = true)
                matched = true
            }
        }
        return if (matched) out else null
    }

    fun translateSnapshotInstant(snapshot: ScreenSnapshot, targetLanguage: String): ScreenTranslationResult {
        val startNs = System.nanoTime()
        val canonicalTarget = LanguageCatalog.byName(targetLanguage).name
        val distinctTexts = snapshot.nodes
            .mapNotNull { it.text?.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(24)

        val allConversions = LinkedHashSet<String>()
        val blocks = distinctTexts.mapIndexed { idx, original ->
            val conversions = detectUnitConversions(original)
            allConversions.addAll(conversions)
            TranslatedScreenBlock(
                index = idx + 1,
                original = original,
                translated = translateSingleTextInstant(original, canonicalTarget),
                unitHint = conversions.takeIf { it.isNotEmpty() }?.joinToString(" • ")
            )
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return ScreenTranslationResult(
            appPackage = snapshot.pkg,
            targetLanguage = canonicalTarget,
            blocks = blocks,
            inlineConversions = allConversions.toList(),
            elapsedMs = elapsedMs
        )
    }

    fun buildBatchAiPrompt(originals: List<String>, targetLanguage: String): String {
        val target = LanguageCatalog.byName(targetLanguage).name
        val numbered = originals.mapIndexed { idx, text -> "[${idx + 1}] $text" }.joinToString("\n")
        return "Translate EVERY numbered line naturally into $target. Keep the exact `[N]` prefix and output ONLY the translated lines:\n\n$numbered"
    }

    fun parseBatchAiResponse(rawResponse: String, originals: List<String>): List<TranslatedScreenBlock> {
        val mapped = mutableMapOf<Int, String>()
        rawResponse.lineSequence().forEach { line ->
            val trimmed = line.trim()
            val match = BATCH_LINE_REGEX.matchEntire(trimmed)
            if (match != null) {
                val idx = match.groupValues[1].toIntOrNull()
                val text = match.groupValues[2].trim()
                if (idx != null && text.isNotEmpty()) {
                    mapped[idx] = text
                }
            }
        }
        return originals.mapIndexed { i, orig ->
            val num = i + 1
            val conversions = detectUnitConversions(orig)
            TranslatedScreenBlock(
                index = num,
                original = orig,
                translated = mapped[num] ?: orig,
                unitHint = conversions.takeIf { it.isNotEmpty() }?.joinToString(" • ")
            )
        }
    }

    fun buildDemoForeignSnapshot(): ScreenSnapshot = ScreenSnapshot(
        pkg = "com.globalshop.demo",
        title = "GlobalShop Checkout",
        ts = System.currentTimeMillis(),
        extractionMs = 2L,
        source = ScreenSource.DEMO_SIMULATION,
        nodes = listOf(
            ScreenNode(text = "Flash Deal — Wireless Noise Cancelling Headphones", center = listOf(540, 260)),
            ScreenNode(text = "Price: $129.99 (Free Express Shipping)", center = listOf(540, 420)),
            ScreenNode(text = "Warehouse distance: 15 miles • Weather: 77°F", center = listOf(540, 560)),
            ScreenNode(text = "Add to Cart", center = listOf(300, 820), clickable = true),
            ScreenNode(text = "Checkout", center = listOf(780, 820), clickable = true),
            ScreenNode(text = "Please repeat that", center = listOf(540, 980))
        )
    )

    fun formatMarkdownExport(result: ScreenTranslationResult): String = buildString {
        appendLine("# Screen Translation — ${result.appPackage}")
        appendLine()
        appendLine("- Target Language: ${result.targetLanguage}")
        appendLine("- Blocks: ${result.blocks.size}")
        if (result.inlineConversions.isNotEmpty()) {
            appendLine("- Unit/Currency Conversions: ${result.inlineConversions.joinToString(" | ")}")
        }
        appendLine()
        result.blocks.forEach { block ->
            appendLine("${block.index}. ${block.original}")
            appendLine("   → **${block.translated}**")
            block.unitHint?.let { appendLine("   - Hints: $it") }
        }
    }.trim()

    fun buildVisionTranslatePrompt(targetLanguage: String): String {
        val target = LanguageCatalog.byName(targetLanguage).name
        return "Read visible UI labels, headings, prices, and messages from this phone screenshot (skip keyboard keys and status bar). " +
            "Translate each distinct text into $target. Output up to 18 compact lines strictly in this exact format without markdown fences or commentary:\n" +
            "Original text => Translated text"
    }

    fun parseVisionTranslationLines(
        rawText: String,
        targetLanguage: String,
        appPackage: String = "screen.vision"
    ): ScreenTranslationResult {
        val startNs = System.nanoTime()
        val canonicalTarget = LanguageCatalog.byName(targetLanguage).name
        val allConversions = LinkedHashSet<String>()
        val leadingPrefixRegex = Regex("""^(?:\[?\d+]?[.):\-\s]+|[-•*]\s+)""")
        val blocks = mutableListOf<TranslatedScreenBlock>()

        rawText.lineSequence().forEach { rawLine ->
            if (blocks.size >= 18) return@forEach
            val cleaned = leadingPrefixRegex.replace(rawLine.trim(), "").trim()
            if (cleaned.length < 3 || cleaned.startsWith("```")) return@forEach

            val sepIdx = when {
                cleaned.contains("=>") -> cleaned.indexOf("=>")
                cleaned.contains("->") -> cleaned.indexOf("->")
                else -> -1
            }
            val orig: String
            val trans: String
            if (sepIdx > 0) {
                orig = cleaned.substring(0, sepIdx).trim()
                trans = cleaned.substring(sepIdx + 2).trim()
            } else {
                orig = cleaned
                trans = cleaned
            }
            if (orig.isBlank()) return@forEach
            val finalTrans = trans.ifBlank { translateSingleTextInstant(orig, canonicalTarget) }
            val conversions = detectUnitConversions("$orig $finalTrans")
            allConversions.addAll(conversions)
            blocks.add(
                TranslatedScreenBlock(
                    index = blocks.size + 1,
                    original = orig,
                    translated = finalTrans,
                    unitHint = conversions.takeIf { it.isNotEmpty() }?.joinToString(" • ")
                )
            )
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return ScreenTranslationResult(
            appPackage = appPackage,
            targetLanguage = canonicalTarget,
            blocks = blocks,
            inlineConversions = allConversions.toList(),
            elapsedMs = elapsedMs
        )
    }

    private fun normalizeLookup(raw: String): String =
        COLLAPSE_WS_REGEX.replace(
            NORMALIZE_PUNCT_REGEX.replace(raw.trim().lowercase(Locale.ROOT), " "),
            " "
        ).trim()
}
