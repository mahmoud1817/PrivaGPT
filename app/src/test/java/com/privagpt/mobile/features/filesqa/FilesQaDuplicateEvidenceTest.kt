package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.ai.rag.RagMath
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FilesQaDuplicateEvidenceTest {
    @Test fun duplicateEvidenceDoesNotFillLocalExcerptsAndRetainsCitation() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val excluded = store.indexDocument("Excluded", "test:excluded", "مدة الضمان أربعة عشر شهراً.")
        val decoy = "مدة الضمان مذكورة في عقد منفصل."
        val quote = "مدة الضمان سبعة أشهر."
        val normal = "ملاحظات عامة عن الاستعمال. ".repeat(11).trim()
        val passage = "$normal تفاصيل الفحص الفني موضحة هنا في هذا الملحق. $quote"
        assertTrue(passage.indexOf(quote) >= 320)
        val paragraphs = List(40) { decoy } + passage
        val selected = store.indexDocument("Selected", "test:selected", paragraphs.joinToString("\n\n"), paragraphs)
        val question = "مدة الضمان؟"
        val hits = store.query(question, topK = 4, allowedDocIds = setOf(selected))
        assertEquals(2, hits.size)
        assertTrue(hits.none { it.docId == excluded })
        assertTrue(store.hasStrongGrounding(hits, question))
        val offered = hits.take(2)
        val terms = requireNotNull(RagMath.lexicalNeedle(question)).terms
        val excerpts = offered.map { hit ->
            FilesQaExcerptWindow.select(hit.content, 320, terms) {
                RagMath.stemToken(RagMath.normalizeMultilingual(it))
            }
        }
        assertTrue(excerpts.all { it.length <= 320 })
        val evidenceIndex = excerpts.indexOfFirst { quote in it }
        assertTrue(evidenceIndex >= 0)
        val fixture = "[S${evidenceIndex + 1}] $quote"
        val verified = requireNotNull(FilesQaEvidence.verify(fixture, excerpts))
        assertEquals(quote, verified.text)
        assertEquals(selected, offered[verified.sourceIndex].docId)
        assertEquals(40, offered[verified.sourceIndex].sourceParagraphIndex)
        assertNull(FilesQaEvidence.verify("[S1] أربعة عشر شهراً.", excerpts))
    }

    @Test fun duplicatesAreMergedAcrossScopeBatchesWithoutKeepingDeselectedCitation() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val duplicate = "مدة الضمان مذكورة في عقد منفصل."
        val first = store.indexDocument("First", "test:first", duplicate)
        val second = store.indexDocument("Second", "test:second", duplicate)
        val answer = store.indexDocument("Answer", "test:answer", "مدة الضمان سبعة أشهر.")
        // Pad with synthetic empty IDs to force the same split as large selections.
        val padding = (1000L until 1799L).map { -it }.toSet()
        val scope = padding + setOf(first, second, answer)
        val hits = store.query("مدة الضمان؟", topK = 4, allowedDocIds = scope)
        assertEquals(setOf(first, answer), hits.map { it.docId }.toSet())
        val narrowed = store.query("مدة الضمان؟", topK = 4, allowedDocIds = scope - first)
        assertEquals(setOf(second, answer), narrowed.map { it.docId }.toSet())
    }
}
