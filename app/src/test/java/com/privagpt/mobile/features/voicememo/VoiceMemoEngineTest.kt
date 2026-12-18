package com.privagpt.mobile.features.voicememo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceMemoEngineTest {

    @Test
    fun `formats duration and extracts action items and markdown cleanly`() {
        assertEquals("00:00", VoiceMemoEngine.formatDuration(-5))
        assertEquals("02:05", VoiceMemoEngine.formatDuration(125))

        val transcript = "اتفقنا على خطة الإطلاق الجديده للتطبيق. لازم نخلص اختبار الأداء بكرة الصبح. موعد التسليم النهائي يوم الخميس."
        val summary = VoiceMemoEngine.extractSummaryOffline(transcript)
        assertTrue(summary.contains("ملخص سريع"))
        assertTrue(summary.contains("لازم نخلص اختبار الأداء بكرة الصبح"))

        val entry = VoiceMemoEntry("m1", "Sprint Sync", 100L, 65, transcript, summary)
        val decoded = VoiceMemoEngine.decodeList(VoiceMemoEngine.encodeList(listOf(entry)))
        assertEquals(1, decoded.size)
        assertEquals("Sprint Sync", decoded.first().title)
        assertTrue(VoiceMemoEngine.toMarkdown(entry).contains("01:05"))
    }

    @Test
    fun importedNamesAreSanitizedAndTitlesStayEditable() {
        val name = VoiceMemoEngine.cleanSourceName("folder/تسجيل الموبايل.m4a\n")
        assertEquals("تسجيل الموبايل.m4a", name)
        assertEquals("تسجيل الموبايل", VoiceMemoEngine.importedTitle("  ", name))
        assertEquals("محاضرة", VoiceMemoEngine.importedTitle(" محاضرة ", name))
        assertEquals("ملف صوتي", VoiceMemoEngine.cleanSourceName(null))
    }

    @Test
    fun previousMemosOpenAndNewImportMetadataRoundTrips() {
        val old = """[{"id":"m1","title":"عنوان","createdAtMs":1,"durationSec":12,"transcript":"مرحبا","summary":"ملخص"}]"""
        val memo = VoiceMemoEngine.decodeList(old).single()
        assertEquals("", memo.sourceFileName)
        assertEquals(0, memo.unrecognizedSegments)
        val imported = memo.copy(sourceFileName = "صوت.ogg", unrecognizedSegments = 2)
        assertEquals(imported, VoiceMemoEngine.decodeList(VoiceMemoEngine.encodeList(listOf(imported))).single())
        assertTrue(VoiceMemoEngine.toMarkdown(imported).contains("صوت.ogg"))
    }

    @Test
    fun aLongOfflineSummaryContainsMaterialFromTheEnd() {
        val transcript = (1..60).joinToString("\n") { "المقطع رقم $it يشرح خطوات التنفيذ ومراجعة التفاصيل." }
        val summary = VoiceMemoEngine.extractSummaryOffline(transcript)
        assertTrue(summary.contains("المقطع رقم 1 "))
        assertTrue(summary.contains("المقطع رقم 60 "))
        assertTrue(summary.length < transcript.length)
    }
}
