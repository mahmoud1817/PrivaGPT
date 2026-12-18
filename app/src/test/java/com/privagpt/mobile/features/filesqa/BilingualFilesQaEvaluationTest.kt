package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.ai.rag.RagMatch
import com.privagpt.mobile.data.db.RagChunkEntity
import com.privagpt.mobile.data.db.RagSourcePartEntity
import com.privagpt.mobile.data.db.RagDao
import com.privagpt.mobile.data.db.RankedRagChunk
import com.privagpt.mobile.data.db.RagDocumentEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class InMemoryRagDao : RagDao {
    private var nextDocId = 1L
    private var nextChunkId = 1L
    private val docs = mutableListOf<RagDocumentEntity>()
    private val chunks = mutableListOf<RagChunkEntity>()
    private val sourceParts = mutableListOf<RagSourcePartEntity>()
    private val flow = MutableStateFlow<List<RagDocumentEntity>>(emptyList())

    override fun observeDocuments(): Flow<List<RagDocumentEntity>> = flow

    override suspend fun getAllDocumentsOnce(): List<RagDocumentEntity> = docs.toList()

    override suspend fun getDocumentById(docId: Long): RagDocumentEntity? =
        docs.firstOrNull { it.id == docId }

    override suspend fun getChunksForDocument(docId: Long): List<RagChunkEntity> =
        chunks.filter { it.docId == docId }.sortedBy { it.chunkIndex }

    override suspend fun getDocumentsForSource(sourceUri: String): List<RagDocumentEntity> =
        docs.filter { it.sourceUri == sourceUri }.sortedByDescending { it.id }

    override suspend fun insertSourceParts(parts: List<RagSourcePartEntity>) { sourceParts.addAll(parts) }

    override suspend fun getSourceParts(docId: Long): List<RagSourcePartEntity> =
        sourceParts.filter { it.docId == docId }.sortedWith(compareBy({ it.paragraphIndex }, { it.partIndex }))

    override suspend fun insertDocument(doc: RagDocumentEntity): Long {
        val saved = doc.copy(id = nextDocId++)
        docs.add(saved)
        flow.value = docs.toList()
        return saved.id
    }

    override suspend fun insertChunks(chunks: List<RagChunkEntity>) {
        for (ch in chunks) {
            this.chunks.add(ch.copy(id = nextChunkId++))
        }
    }

    override suspend fun latestDocumentId(): Long? = docs.maxOfOrNull { it.id }
    override suspend fun nextDocument(after: Long, through: Long): RagDocumentEntity? =
        docs.firstOrNull { it.id > after && it.id <= through }
    override suspend fun paragraphIndices(docId: Long, after: Long, limit: Int): List<Int> =
        sourceParts.filter { it.docId == docId && it.paragraphIndex > after }
            .map { it.paragraphIndex }.distinct().sorted().take(limit)
    override suspend fun paragraphParts(docId: Long, paragraph: Int): List<RagSourcePartEntity> =
        getSourceParts(docId).filter { it.paragraphIndex == paragraph }
    override suspend fun nextLegacyChunks(docId: Long, after: Long, limit: Int): List<RagChunkEntity> =
        chunks.filter { it.docId == docId && it.id > after }.sortedBy { it.id }.take(limit)
    override suspend fun sampleChunks(limit: Int): List<RagChunkEntity> = chunks.take(limit)
    override suspend fun sampleChunksInDocuments(docIds: List<Long>, limit: Int): List<RagChunkEntity> =
        chunks.filter { it.docId in docIds }.take(limit)

    override suspend fun searchRankedFts(
        ftsQuery: String, limit: Int, phrase: String,
        term1: String, alt1: String,
        term2: String, alt2: String,
        term3: String, alt3: String,
        term4: String, alt4: String,
        term5: String, alt5: String,
        term6: String, alt6: String,
    ): List<RankedRagChunk> = matchingFts(ftsQuery, null, limit, phrase, listOf(term1 to alt1, term2 to alt2, term3 to alt3, term4 to alt4, term5 to alt5, term6 to alt6))

    override suspend fun searchRankedFtsInDocuments(
        ftsQuery: String, docIds: List<Long>, limit: Int, phrase: String,
        term1: String, alt1: String,
        term2: String, alt2: String,
        term3: String, alt3: String,
        term4: String, alt4: String,
        term5: String, alt5: String,
        term6: String, alt6: String,
    ): List<RankedRagChunk> = matchingFts(ftsQuery, docIds.toSet(), limit, phrase, listOf(term1 to alt1, term2 to alt2, term3 to alt3, term4 to alt4, term5 to alt5, term6 to alt6))

    private fun matchingFts(
        ftsQuery: String, docIds: Set<Long>?, limit: Int, phrase: String, weights: List<Pair<String, String>>,
    ): List<RankedRagChunk> {
        val terms = ftsQuery.split(" OR ").map { it.trim().trim('"', '*') }.filter { it.isNotEmpty() }
        return chunks.filter { ch ->
            (docIds == null || ch.docId in docIds) &&
                terms.any { term -> ch.content.contains(term, ignoreCase = true) }
        }.map { ch ->
            val rank = (if (phrase.isNotEmpty() && ch.content.contains(phrase, true)) 7 else 0) +
                weights.count { (raw, alt) -> raw.isNotEmpty() &&
                    (ch.content.contains(raw, true) || (alt.isNotEmpty() && ch.content.contains(alt, true))) }
            RankedRagChunk(ch, rank)
        }.sortedWith(compareByDescending<RankedRagChunk> { it.lexicalRank }.thenBy { it.chunk.id })
            .distinctBy { it.chunk.content }.take(limit)
    }

    override suspend fun deleteDocument(docId: Long) {
        docs.removeAll { it.id == docId }
        chunks.removeAll { it.docId == docId }
        sourceParts.removeAll { it.docId == docId }
        flow.value = docs.toList()
    }

    override suspend fun chunkCount(): Int = chunks.size
}

class BilingualFilesQaEvaluationTest {

    @Test
    fun `late Arabic answer opens the correct paragraph and stays inside selected files`() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        store.indexDocument("Unselected", "test:outside", "مدة الضمان تسعة أشهر.")
        val paragraphs = List(40) { "بند عام عن الضمان بلا تحديد، رقم $it." } + "مدة الضمان سبعة أشهر."
        val chosen = store.indexDocument("Selected", "test:warranty", paragraphs.joinToString("\n\n"), paragraphs)
        val hits = store.query("ما مدة الضمان؟", topK = 4, allowedDocIds = setOf(chosen))
        assertEquals(setOf(chosen), hits.map { it.docId }.toSet())
        val matching = hits.first { it.content.contains("سبعة أشهر") }
        assertEquals(40, matching.sourceParagraphIndex)
        assertEquals(paragraphs.last(), store.readSourceParagraphs(chosen).first { it.first == 40 }.second)
    }

    @Test
    fun `unselected documents cannot consume the scoped FTS candidate budget`() = runBlocking {
        val text = "The warranty lasts for six months after delivery."
        val query = "warranty"
        val isolated = HybridRagStore(InMemoryRagDao())
        val only = isolated.indexDocument("Selected", "test:only", text)
        val expected = isolated.query(query, topK = 1, allowedDocIds = setOf(only)).single()
        val mixed = HybridRagStore(InMemoryRagDao())
        repeat(12) { mixed.indexDocument("Other", "test:other-$it", text) }
        val selected = mixed.indexDocument("Selected", "test:selected", text)
        val actual = mixed.query(query, topK = 1, allowedDocIds = setOf(selected)).single()
        assertEquals(selected, actual.docId)
        assertEquals(expected.score, actual.score, 1e-9)
    }


    private data class EvalCase(
        val label: String,
        val question: String,
        val selectedDocIds: Set<Long>?,
        val expectGrounded: Boolean,
        val expectedSubstring: String? = null,
        val forbiddenSubstring: String? = null
    )

    @Test
    fun `lexical search returns every matching excerpt in scope without filling with vector noise`() = runBlocking {
        val dao = InMemoryRagDao()
        val store = HybridRagStore(dao)
        val ids = (1..15).map { index ->
            store.indexDocument("Text $index", "test:$index", "The refund policy is described in section $index.")
        }
        val outOfScope = store.indexDocument("Unselected", "test:other", "Refund policy confidential and unrelated.")
        val substring = store.indexDocument("Unrelated", "test:substring", "The refundable deposit is distinct.")
        val hits = store.allTextHits("Refund policy", ids.toSet() + substring)
        assertEquals(15, hits.size)
        assertTrue(hits.all { it.docId in ids && it.content.contains("refund policy") })
        assertFalse(hits.any { it.docId == outOfScope || it.docId == substring })
        assertEquals(emptyList<RagMatch>(), store.allTextHits("Refund policy", emptySet()))
        assertEquals(emptyList<RagMatch>(), store.allTextHits("unheard-of term", ids.toSet()))
        assertTrue(store.query("Refund policy", topK = 4, allowedDocIds = ids.toSet()).size <= 4)
    }

    @Test
    fun `lexical search tolerates Arabic diacritics and returns exact and separated terms`() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val exact = store.indexDocument("أ", "test:a", "الفصل الحالي في عُقُودِ الاستيثاق والتوثيق.")
        val separated = store.indexDocument("ب", "test:b", "العقود مختلفة وتتعلق بطرق الاستيثاق.")
        val unrelated = store.indexDocument("ج", "test:c", "أصل الربا له أحكام أخرى.")
        val hits = store.allTextHits("عقود الاستيثاق", setOf(exact, separated, unrelated))
        assertEquals(listOf(exact, separated), hits.map { it.docId })
    }

    @Test
    fun `matching paragraph is entire even beyond several AI chunks and source parts`() = runBlocking {
        val store = HybridRagStore(InMemoryRagDao())
        val paragraph = "بداية الفقرة " + "بتفاصيلها ".repeat(2_000) + "كلمةاستيثاق وآخرها."
        val doc = store.indexDocument("Contracts", "test:long", "عنوان آخر\n\n$paragraph\n\nفقرة غير مطابقة")
        val hit = store.allTextHits("كلمةاستيثاق", setOf(doc)).single()
        assertEquals(paragraph, hit.content)
        assertEquals(true, hit.sourceParagraph)
        val ai = store.query("كلمةاستيثاق", topK = 4, allowedDocIds = setOf(doc))
        assertTrue(ai.size <= 4 && ai.all { it.content.length <= 380 })
    }

    @Test
    fun `explicit re-import restores unchanged legacy source in place but never replaces changed source`() = runBlocking {
        val dao = InMemoryRagDao()
        val store = HybridRagStore(dao)
        val source = "content://synthetic/legacy"
        val content = "عقود الاستيثاق وهذه فقرة كاملة."
        val id = store.indexDocument("Legacy", source, content, sourceParagraphs = emptyList())
        assertEquals(false, store.allTextHits("الاستيثاق", setOf(id)).single().sourceParagraph)
        val updated = store.indexDocument("Legacy", source, content, restoreLegacyInPlace = true)
        assertEquals(id, updated)
        assertEquals(id, store.indexDocument("Legacy", source, content, restoreLegacyInPlace = true))
        assertEquals(true, store.allTextHits("الاستيثاق", setOf(id)).single().sourceParagraph)
        val changed = store.indexDocument("Edited", source, "$content فقرة أخرى.", restoreLegacyInPlace = true)
        assertFalse(changed == id)
        assertEquals(content, store.allTextHits("الاستيثاق", setOf(id)).single().content)
    }

    @Test
    fun `40-question bilingual corpus evaluation passes with zero out-of-scope leaks and accurate abstentions`() = runBlocking {
        val dao = InMemoryRagDao()
        val store = HybridRagStore(dao)

        val enProjectId = store.indexDocument(
            title = "Graduation_Plan_2026.md",
            sourceUri = "file:///graduation_plan.md",
            content = FilesQaDocumentParser.cleanImportedText(
                "Graduation_Plan_2026.md",
                """
                # PrivaGPT Graduation Plan
                Approved project budget limit is 45,000 EGP for mobile hardware testing.
                Final committee defense deadline is 18 June 2026 in Hall B.
                Academic supervisor is Dr. Nadia Hassan.
                Local offline inference model is Qwen2.5-1.5B-Instruct quantized to Q4_K_M.
                Latency target is under 950 ms time-to-first-token.
                Current automated verification covers 196 unit tests and encrypted Keystore credential storage.
                """.trimIndent()
            )
        )

        val enTravelId = store.indexDocument(
            title = "Travel_Itinerary.txt",
            sourceUri = "file:///travel.txt",
            content = FilesQaDocumentParser.cleanImportedText(
                "Travel_Itinerary.txt",
                """
                Travel schedule for summer workshop.
                Travel budget is 900 EGP for local transport.
                Departure date is 12 July 2026 at 08:30 AM.
                Hotel reservation is at Nile Plaza Hotel.
                Flight carrier code is EgyptAir MS777.
                """.trimIndent()
            )
        )

        val arProjectId = store.indexDocument(
            title = "خطة_مشروع_التخرج.md",
            sourceUri = "file:///project_ar.md",
            content = FilesQaDocumentParser.cleanImportedText(
                "خطة_مشروع_التخرج.md",
                """
                ملخص المشروع: مساعد ذكاء اصطناعي للهاتف يعمل بدون إنترنت.
                الميزانية المعتمدة للمشروع هي 65,000 جنيه مصري لتجهيز الهواتف.
                موعد تسليم النسخة النهائية يوم 25 مايو 2026 صباحاً.
                المشرف الأكاديمي هو الدكتور طارق محمود.
                تتكون الواجهة من 5 تبويبات رئيسية مع فهرسة Room FTS4 وتشفير Keystore.
                """.trimIndent()
            )
        )

        val arTripId = store.indexDocument(
            title = "تقرير_رحلة_الأقصر.txt",
            sourceUri = "file:///luxor_ar.txt",
            content = FilesQaDocumentParser.cleanImportedText(
                "تقرير_رحلة_الأقصر.txt",
                """
                بيانات رحلة الأقصر الشتوية للفريق.
                تكلفة الرحلة تبلغ 2,400 جنيه للفرد شاملة الإقامة.
                موعد تحرك القطار يوم 14 أغسطس 2026 من محطة رمسيس.
                الإقامة في فندق الكرنك والمشرف الإداري للرحلة هو الأستاذ كريم عادل.
                """.trimIndent()
            )
        )

        val allIds = setOf(enProjectId, enTravelId, arProjectId, arTripId)

        val englishCases = listOf(
            // 1-14: Scoped hits & conflicting docs
            EvalCase("EN1 budget project", "What is the budget limit?", setOf(enProjectId), true, "45,000 EGP", "900 EGP"),
            EvalCase("EN2 budget travel", "What is the budget limit?", setOf(enTravelId), true, "900 EGP", "45,000 EGP"),
            EvalCase("EN3 deadline project", "When is the final committee defense deadline?", setOf(enProjectId), true, "18 June 2026", "12 July 2026"),
            EvalCase("EN4 departure travel", "What is the departure date?", setOf(enTravelId), true, "12 July 2026", "18 June 2026"),
            EvalCase("EN5 supervisor", "Who is the academic supervisor?", setOf(enProjectId), true, "Dr. Nadia Hassan"),
            EvalCase("EN6 model", "Which offline model is selected?", setOf(enProjectId), true, "Qwen2.5-1.5B-Instruct"),
            EvalCase("EN7 latency", "What is the latency target?", setOf(enProjectId), true, "950 ms"),
            EvalCase("EN8 encryption", "How are credentials encrypted?", setOf(enProjectId), true, "Keystore"),
            EvalCase("EN9 hotel", "Which hotel is reserved?", setOf(enTravelId), true, "Nile Plaza Hotel"),
            EvalCase("EN10 airline", "What is the flight carrier code?", setOf(enTravelId), true, "EgyptAir MS777"),
            EvalCase("EN11 hall", "Which hall hosts the committee defense?", allIds, true, "Hall B"),
            EvalCase("EN12 unit tests", "How many unit tests are verified?", allIds, true, "196"),
            EvalCase("EN13 overview en", "Summarize the main topic of this document", setOf(enProjectId), true, "45,000 EGP"),
            EvalCase("EN14 overview travel", "What is this document about?", setOf(enTravelId), true, "summer workshop"),
            // 15-20: Absent facts & out-of-scope misses
            EvalCase("EN15 hotel in project", "Which hotel is reserved in Nile Plaza?", setOf(enProjectId), false),
            EvalCase("EN16 supervisor in travel", "Who is Dr. Nadia Hassan supervised?", setOf(enTravelId), false),
            EvalCase("EN17 absent bitcoin", "What is the current Bitcoin exchange price?", allIds, false),
            EvalCase("EN18 absent cafeteria", "What is the cafeteria lunch menu?", allIds, false),
            EvalCase("EN19 absent kubernetes", "How many Kubernetes worker nodes are deployed?", allIds, false),
            EvalCase("EN20 empty scope", "What is the budget limit?", emptySet(), false)
        )

        val arabicCases = listOf(
            // 21-34: Scoped hits & conflicting docs
            EvalCase("AR1 budget project", "كم الميزانية المعتمدة للمشروع؟", setOf(arProjectId), true, "65,000 جنيه", "2,400 جنيه"),
            EvalCase("AR2 cost trip", "كم تبلغ تكلفة الرحلة؟", setOf(arTripId), true, "2,400 جنيه", "65,000 جنيه"),
            EvalCase("AR3 deadline project", "متى موعد تسليم النسخة النهائية؟", setOf(arProjectId), true, "25 مايو 2026", "14 أغسطس 2026"),
            EvalCase("AR4 train date", "متى موعد تحرك القطار؟", setOf(arTripId), true, "14 أغسطس 2026", "25 مايو 2026"),
            EvalCase("AR5 supervisor", "من هو المشرف الأكاديمي للمشروع؟", setOf(arProjectId), true, "طارق محمود", "كريم عادل"),
            EvalCase("AR6 trip coordinator", "من المشرف الإداري للرحلة؟", setOf(arTripId), true, "كريم عادل", "طارق محمود"),
            EvalCase("AR7 tabs", "كم عدد التبويبات الرئيسية في الواجهة؟", setOf(arProjectId), true, "5 تبويبات"),
            EvalCase("AR8 fts", "ما نوع الفهرسة المستخدمة في Room؟", allIds, true, "FTS4"),
            EvalCase("AR9 hotel ar", "ما اسم الفندق في رحلة الأقصر؟", setOf(arTripId), true, "فندق الكرنك"),
            EvalCase("AR10 station ar", "من أي محطة يتحرك القطار؟", setOf(arTripId), true, "رمسيس"),
            EvalCase("AR11 offline idea", "هل المساعد يعمل بدون إنترنت؟", setOf(arProjectId), true, "بدون إنترنت"),
            EvalCase("AR12 overview project", "ايه موضوع المقرر والملف ده؟", setOf(arProjectId), true, "مساعد ذكاء اصطناعي"),
            EvalCase("AR13 overview trip", "ما ملخص فكرة هذا التقرير؟", setOf(arTripId), true, "رحلة الأقصر"),
            EvalCase("AR14 cross scope", "كم عدد التبويبات الرئيسية؟", allIds, true, "5 تبويبات"),
            // 35-40: Absent facts & cross-file abstentions
            EvalCase("AR15 hotel in project", "ما اسم فندق الكرنك المذكور؟", setOf(arProjectId), false),
            EvalCase("AR16 tabs in trip", "كم عدد التبويبات الرئيسية في التطبيق؟", setOf(arTripId), false),
            EvalCase("AR17 absent bitcoin", "ما سعر عملة البيتكوين الرقمية اليوم؟", allIds, false),
            EvalCase("AR18 absent weather", "ما درجة الحرارة العظمى في طوكيو غداً؟", allIds, false),
            EvalCase("AR19 absent passport", "ما رقم جواز السفر الدبلوماسي؟", allIds, false),
            EvalCase("AR20 empty scope", "كم الميزانية المعتمدة؟", emptySet(), false)
        )

        val cases = englishCases + arabicCases
        assertEquals(40, cases.size)

        for (c in cases) {
            val allowed = if (c.selectedDocIds == null) allIds else c.selectedDocIds.intersect(allIds)
            val matches: List<RagMatch> = store.query(queryText = c.question, topK = 4, allowedDocIds = allowed)
            // Strict zero-leak check: never return chunks outside the selected scope.
            assertTrue("${c.label}: leaked out-of-scope chunk", matches.all { it.docId in allowed })

            val grounded = store.hasStrongGrounding(matches, c.question) && matches.isNotEmpty()
            assertEquals("${c.label}: grounding mismatch", c.expectGrounded, grounded)

            if (c.expectGrounded) {
                val combinedExtracted = matches.joinToString("\n") { m ->
                    FilesQaDocumentParser.extractDirectAnswerSentences(m.content, c.question, maxSentences = 2)
                }
                c.expectedSubstring?.let { expected ->
                    assertTrue(
                        "${c.label}: expected '$expected' in:\n$combinedExtracted",
                        combinedExtracted.contains(expected, ignoreCase = true) ||
                            matches.any { it.content.contains(expected, ignoreCase = true) }
                    )
                }
                c.forbiddenSubstring?.let { forbidden ->
                    assertFalse(
                        "${c.label}: forbidden '$forbidden' appeared in scoped matches",
                        matches.any { it.content.contains(forbidden, ignoreCase = true) }
                    )
                }
            }
        }
    }
}


private suspend fun HybridRagStore.allTextHits(query: String, allowed: Set<Long>): List<RagMatch> {
    var page = searchDocumentPage(query, allowed)
    val hits = page.matches.toMutableList()
    while (page.next != null) {
        page = searchDocumentPage(query, allowed, page.next, page.throughDocId)
        hits += page.matches
    }
    return hits
}
