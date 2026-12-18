package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.ai.rag.RagMath
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FilesQaNumericSearchTest {
    @Test fun numericScriptsKeepZeroesAndUseThreeLegacyPrefixes() {
        assertEquals(listOf("007", "7", "007"), RagMath.lexicalWords("٠٠٧ ۷ ٠0۷"))
        assertEquals(listOf("0", "٠", "۰"), RagMath.numericPrefixes("007"))
        assertTrue(RagMath.rankedFtsTokens(listOf("٧"), listOf("7")).isNotEmpty())
        assertEquals("*[^0-9٠-٩۰-۹][0٠۰][0٠۰][7٧۷][^0-9٠-٩۰-۹]*", RagMath.numericGlob("007"))
    }

    @Test fun scopedResultKeepsOriginalQuoteAndNeverSubstitutesAShorterCode() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val text = "التذكرة ٠0۷ مؤكدة."
        val other = "التذكرة ٧ ملغاة."
        val selected = store.indexDocument("Selected", "test:chosen", "$text\n\n$other", listOf(text, other))
        store.indexDocument("Outside", "test:outside", "التذكرة 007 ملغاة.")
        for (form in listOf("007", "٠٠٧", "۰۰۷", "0۰٧")) {
            val matches = store.query("التذكرة $form", topK = 4, allowedDocIds = setOf(selected))
            assertEquals(listOf(text), matches.map { it.content })
            assertEquals(0, matches.single().sourceParagraphIndex)
        }
        assertEquals(listOf(other), store.query("٧", allowedDocIds = setOf(selected)).map { it.content })
        assertTrue(store.query("التذكرة 0007", allowedDocIds = setOf(selected)).isEmpty())
        val direct = store.searchDocumentPage("007", setOf(selected))
        assertEquals(listOf(text), direct.matches.map { it.content })
    }
}
