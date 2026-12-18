package com.privagpt.mobile.features.screentranslate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTranslatorEngineTest {

    @Test
    fun `detectUnitConversions converts USD EUR SAR Fahrenheit miles and lbs cleanly`() {
        val conv = ScreenTranslatorEngine.detectUnitConversions(
            "Price: $129.99 or 100 SAR, distance 15 miles, weather 77°F, weight 10 lbs"
        )
        assertTrue(conv.any { it.contains("6,500 EGP") })
        assertTrue(conv.any { it.contains("1,330 EGP") })
        assertTrue(conv.any { it.contains("24.2 km") })
        assertTrue(conv.any { it.contains("25.0°C") })
        assertTrue(conv.any { it.contains("4.5 kg") })
    }

    @Test
    fun `translateSingleTextInstant translates UI and commerce terms across multiple languages`() {
        assertEquals("أضف إلى السلة", ScreenTranslatorEngine.translateSingleTextInstant("Add to Cart", "Arabic"))
        assertEquals("إتمام الشراء", ScreenTranslatorEngine.translateSingleTextInstant("Checkout", "Arabic"))
        assertEquals("Ajouter au panier", ScreenTranslatorEngine.translateSingleTextInstant("Add to Cart", "French"))
        assertEquals("Add to Cart", ScreenTranslatorEngine.translateSingleTextInstant("أضف إلى السلة", "English"))
    }

    @Test
    fun `translateSnapshotInstant translates demo foreign snapshot with unit hints in milliseconds`() {
        val snap = ScreenTranslatorEngine.buildDemoForeignSnapshot()
        val result = ScreenTranslatorEngine.translateSnapshotInstant(snap, "Arabic")
        assertEquals("com.globalshop.demo", result.appPackage)
        assertEquals(6, result.blocks.size)
        assertTrue(result.blocks.any { it.translated.contains("سماعات لاسلكية") })
        assertTrue(result.blocks.any { it.translated == "أضف إلى السلة" })
        assertTrue(result.blocks.any { it.translated == "يرجى إعادة ذلك" })
        assertTrue(result.inlineConversions.any { it.contains("6,500 EGP") })
        assertTrue(result.inlineConversions.any { it.contains("24.2 km") })
        assertTrue(result.inlineConversions.any { it.contains("25.0°C") })
    }

    @Test
    fun `buildBatchAiPrompt numbers lines and parseBatchAiResponse maps translations back`() {
        val originals = listOf("First heading", "Price: $20", "Checkout")
        val prompt = ScreenTranslatorEngine.buildBatchAiPrompt(originals, "Arabic")
        assertTrue(prompt.contains("[1] First heading"))
        assertTrue(prompt.contains("[3] Checkout"))

        val parsed = ScreenTranslatorEngine.parseBatchAiResponse(
            "[1] العنوان الأول\n2. السعر: 20 دولار\n[3] الدفع",
            originals
        )
        assertEquals(3, parsed.size)
        assertEquals("العنوان الأول", parsed[0].translated)
        assertEquals("السعر: 20 دولار", parsed[1].translated)
        assertEquals("الدفع", parsed[2].translated)
        assertTrue(parsed[1].unitHint?.contains("1,000 EGP") == true)
    }

    @Test
    fun `parseBatchAiResponse falls back to original when any line index is missing`() {
        val parsed = ScreenTranslatorEngine.parseBatchAiResponse("[1] مرحباً", listOf("Hello", "Unparsed button"))
        assertEquals("مرحباً", parsed[0].translated)
        assertEquals("Unparsed button", parsed[1].translated)
    }

    @Test
    fun `formatMarkdownExport includes app metadata conversions and bilingual blocks`() {
        val res = ScreenTranslatorEngine.translateSnapshotInstant(
            ScreenTranslatorEngine.buildDemoForeignSnapshot(),
            "Arabic"
        )
        val md = ScreenTranslatorEngine.formatMarkdownExport(res)
        assertTrue(md.contains("# Screen Translation — com.globalshop.demo"))
        assertTrue(md.contains("Target Language: Arabic"))
        assertTrue(md.contains("6,500 EGP"))
        assertTrue(md.contains("**أضف إلى السلة**"))
    }

    @Test
    fun `buildVisionTranslatePrompt and parseVisionTranslationLines extract bilingual blocks and units`() {
        val prompt = ScreenTranslatorEngine.buildVisionTranslatePrompt("Arabic")
        assertTrue(prompt.contains("Arabic"))
        assertTrue(prompt.contains("Original text => Translated text"))

        val raw = """
            ```text
            1. Add to Cart => أضف إلى السلة
            - Total: $100 => الإجمالي: 100 دولار
            • Weather: 77°F -> الطقس: 25°م
            ```
        """.trimIndent()
        val res = ScreenTranslatorEngine.parseVisionTranslationLines(raw, "Arabic", "com.android.chrome")
        assertEquals("com.android.chrome", res.appPackage)
        assertEquals(3, res.blocks.size)
        assertEquals("Add to Cart", res.blocks[0].original)
        assertEquals("أضف إلى السلة", res.blocks[0].translated)
        assertTrue(res.inlineConversions.any { it.contains("5,000 EGP") })
        assertTrue(res.inlineConversions.any { it.contains("25.0°C") })
    }
}
