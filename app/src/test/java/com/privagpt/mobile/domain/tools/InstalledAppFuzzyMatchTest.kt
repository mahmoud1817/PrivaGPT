package com.privagpt.mobile.domain.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstalledAppFuzzyMatchTest {

    private val sampleInstalled = listOf(
        InstalledAppEntry("WhatsApp", "com.whatsapp"),
        InstalledAppEntry("Telegram", "org.telegram.messenger"),
        InstalledAppEntry("Facebook", "com.facebook.katana"),
        InstalledAppEntry("YouTube", "com.google.android.youtube"),
        InstalledAppEntry("Chrome", "com.android.chrome")
    )

    @Test
    fun `matches Arabic phonetic typos and missing vowels via consonant skeleton`() {
        assertEquals("com.whatsapp", InstalledAppRegistry.findBestFuzzyMatch("وتساب", sampleInstalled))
        assertEquals("com.whatsapp", InstalledAppRegistry.findBestFuzzyMatch("الوتساب", sampleInstalled))
        assertEquals("com.whatsapp", InstalledAppRegistry.findBestFuzzyMatch("واتس اب", sampleInstalled))
        assertEquals("com.whatsapp", InstalledAppRegistry.findBestFuzzyMatch("Whatsap", sampleInstalled))
        assertEquals("org.telegram.messenger", InstalledAppRegistry.findBestFuzzyMatch("تلجرام", sampleInstalled))
        assertEquals("com.facebook.katana", InstalledAppRegistry.findBestFuzzyMatch("فسبوك", sampleInstalled))
        assertEquals("com.google.android.youtube", InstalledAppRegistry.findBestFuzzyMatch("يتيوب", sampleInstalled))
    }

    @Test
    fun `falls back to WhatsApp Business when only w4b is installed`() {
        val w4bOnly = listOf(
            InstalledAppEntry("WhatsApp Business", "com.whatsapp.w4b"),
            InstalledAppEntry("Chrome", "com.android.chrome")
        )
        assertEquals("com.whatsapp.w4b", InstalledAppRegistry.findBestFuzzyMatch("الوتساب", w4bOnly))
        assertEquals("com.whatsapp.w4b", InstalledAppRegistry.findBestFuzzyMatch("واتساب", w4bOnly))
    }

    @Test
    fun `returns null for unrelated nonexistent app query`() {
        assertNull(
            InstalledAppRegistry.findBestFuzzyMatch("تطبيق غير موجود إطلاقا", sampleInstalled)
        )
    }

    @Test
    fun `Gemini resolves Arabic dialect and single English typos offline`() {
        val pkg = "com.google.android.apps.bard"
        val sample = sampleInstalled + InstalledAppEntry("Gemini", pkg)
        assertEquals(pkg, InstalledAppRegistry.findBestFuzzyMatch("الجمناي يا اسطى؟", sample))
        assertEquals(pkg, InstalledAppRegistry.findBestFuzzyMatch("الجيمناي", sample))
        assertEquals(pkg, InstalledAppRegistry.findBestFuzzyMatch("gmeini", sample))
        assertNull(InstalledAppRegistry.findBestFuzzyMatch("الجمناي", sampleInstalled))
    }

    @Test
    fun `tied labels suggest both apps and exact package still wins`() {
        val sample = listOf(InstalledAppEntry("Notes", "demo.alpha.notes"), InstalledAppEntry("Notes", "demo.beta.notes"))
        val match = InstalledAppRegistry.rankAppCandidates("notes", sample)
        assertNull(match.packageName)
        assertEquals(listOf("demo.alpha.notes", "demo.beta.notes"), match.suggestions.map { it.packageName })
        assertEquals("demo.beta.notes", InstalledAppRegistry.findBestFuzzyMatch("demo.beta.notes", sample))
    }

    @Test
    fun `prefix is suggestion only and an action suffix never becomes a launch`() {
        val sample = sampleInstalled + InstalledAppEntry("Gemini", "com.google.android.apps.bard")
        val prefix = InstalledAppRegistry.rankAppCandidates("Gem", sample)
        assertNull(prefix.packageName)
        assertEquals("Gemini", prefix.suggestions.firstOrNull()?.label)
        assertNull(InstalledAppRegistry.findBestFuzzyMatch("Gemini and generate a tree", sample))
        assertNull(InstalledAppRegistry.findBestFuzzyMatch("جيميني واسأل عن صورة", sample))
        assertNull(InstalledAppRegistry.findBestFuzzyMatch("Telegram send hi", sample))
    }
}
