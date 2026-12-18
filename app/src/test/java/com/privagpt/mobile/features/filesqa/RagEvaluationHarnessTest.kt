package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.HybridRagStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RagEvaluationHarnessTest {
    @Test fun aLongArabicMatchEndsAtItsOwnParagraphBoundary() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val expected = "بداية مؤكدة. " + "نص عربي متصل للاختبار. ".repeat(830) + "الموعد في قاعة الياسمين. هذه نهاية الفقرة."
        val following = "فقرة تالية لا يجوز إلحاقها بالنتيجة."
        assertTrue(expected.length > 16_384)
        val source = store.indexDocument("الأصل", "test:complete-paragraph", "$expected\n\n$following")
        val excluded = store.indexDocument("خارج النطاق", "test:excluded-paragraph",
            "هناك اجتماع آخر في قاعة الياسمين.")
        val result = store.searchDocumentPage("قاعة الياسمين", setOf(source))
        val match = result.matches.single()
        assertEquals(source, match.docId)
        assertNotEquals(excluded, match.docId)
        assertEquals(true, match.sourceParagraph)
        assertEquals(0, match.sourceParagraphIndex ?: -1)
        assertEquals(expected, match.content)
        assertFalse(match.content.contains(following))
        assertNull(result.next)
    }

    @Test fun modelFreeKeysetDoesNotRepeatOrPickUpNewDocuments() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val paragraphTexts = (1..30).map { "قاعة النخيل رقم $it مفتوحة." }
        val first = store.indexDocument("جدول", "test:halls", paragraphTexts.joinToString("\n\n"), paragraphTexts)
        val second = store.indexDocument("ملحق", "test:appendix", "قاعة النخيل تفتح مبكرًا.")
        val p1 = store.searchDocumentPage("قاعة النخيل", null, pageSize = 12)
        store.indexDocument("حديث", "test:new", "قاعة النخيل لهذا اليوم.")
        val p2 = store.searchDocumentPage("قاعة النخيل", null, p1.next, p1.throughDocId, 12)
        val p3 = store.searchDocumentPage("قاعة النخيل", null, p2.next, p1.throughDocId, 12)
        assertEquals(listOf(12, 12, 7), listOf(p1.matches.size, p2.matches.size, p3.matches.size))
        assertNull(p3.next)
        val all = p1.matches + p2.matches + p3.matches
        assertEquals(paragraphTexts, all.filter { it.docId == first }.map { it.content })
        assertEquals(setOf(first, second), all.map { it.docId }.toSet())
        assertEquals(p1.matches, store.searchDocumentPage("قاعة النخيل", null, null, p1.throughDocId, 12).matches)
    }

    @Test fun separateRetrievalAnswerCitationAndAbstentionMetricsAgainstSyntheticFixture() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val gold = store.indexDocument("Confirmed", "test:gold",
            "يفتح معرض النخيل الساعة التاسعة صباحًا.\n\nThe service warranty lasts seven months.\n\nتذكرة المعرض ثمنها خمسة جنيهات.")
        val wrong = store.indexDocument("Confirmed", "test:wrong",
            "يفتح معرض النخيل الساعة الخامسة صباحًا.\n\nThe service warranty lasts nine years.\n\nتذكرة المعرض ثمنها خمسة عشر جنيهًا.")
        data class Case(val question: String, val goldQuote: String?, val generatedFixture: String?)
        val cases = listOf(
            Case("متى يفتح معرض النخيل؟", "التاسعة صباحًا", "التاسعة صباحًا"),
            Case("How long is the service warranty?", "seven months", "seven months"),
            Case("تذكرة المعرض بكام؟", "خمسة جنيهات", "خمسة جنيهات"),
            Case("كام تكلفة خدمة المظلة؟", null, "مئتا جنيه")
        )
        var found = 0
        var correct = 0
        var faithful = 0
        var abstained = 0
        for (case in cases) {
            val hits = store.query(case.question, topK = 4, allowedDocIds = setOf(gold))
            assertTrue(hits.none { it.docId == wrong })
            val idx = hits.indexOfFirst { case.goldQuote != null && it.content.contains(case.goldQuote) }
            if (idx >= 0) found++
            // Fixed synthetic generator response is only a verifier fixture, not a model run.
            val fixture = "[S${if (idx < 0) 1 else idx + 1}] ${case.generatedFixture}"
            val verified = FilesQaEvidence.verify(fixture, hits.map { it.content })
            if (case.goldQuote == null) {
                if (verified == null) abstained++
            } else if (verified != null) {
                if (verified.text == case.goldQuote) correct++
                if (hits[verified.sourceIndex].docId == gold && hits[verified.sourceIndex].content.contains(verified.text)) faithful++
            }
        }
        println("Synthetic DAO + fixture: Recall@4=$found/3; AnswerCorrectness=$correct/3; CitationFidelity=$faithful/3; AbstentionAccuracy=$abstained/1")
        assertEquals(3, found)
        assertEquals(3, correct)
        assertEquals(3, faithful)
        assertEquals(1, abstained)
    }
}
