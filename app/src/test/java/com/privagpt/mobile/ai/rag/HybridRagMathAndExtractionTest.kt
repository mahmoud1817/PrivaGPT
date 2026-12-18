package com.privagpt.mobile.ai.rag

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.features.screenportal.ScreenPortalHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridRagMathAndExtractionTest {

    @Test
    fun `multilingual ngram vectors rank semantically matching chunks higher`() {
        val docArabic = "مشروع التخرج PrivaGPT يعمل بدون روت على أندرويد باستخدام Shizuku وذكاء اصطناعي محلي"
        val docUnrelated = "وصفة تحضير القهوة التركية بالسكر الخفيف على نار هادئة"
        val query = "كيف يعمل مشروع التخرج PrivaGPT على أندرويد بدون روت"

        val qVec = RagMath.computeNgramEmbedding(query)
        val simRelevant = RagMath.cosineSimilarity(qVec, RagMath.computeNgramEmbedding(docArabic))
        val simUnrelated = RagMath.cosineSimilarity(qVec, RagMath.computeNgramEmbedding(docUnrelated))

        assertTrue("Relevant similarity ($simRelevant) must exceed unrelated ($simUnrelated)", simRelevant > simUnrelated)
    }

    @Test
    fun `float serialization roundtrips accurately`() {
        val orig = floatArrayOf(0.25f, -0.75f, 0.5f, 1.0f)
        val roundtrip = RagMath.bytesToFloats(RagMath.floatsToBytes(orig))
        assertEquals(orig.size, roundtrip.size)
        for (i in orig.indices) {
            assertEquals(orig[i], roundtrip[i], 1e-6f)
        }
    }

    @Test
    fun `screen portal extracts URLs, emails, and phones offline`() {
        val snap = ScreenSnapshot(
            pkg = "com.whatsapp",
            ts = 1L,
            extractionMs = 2L,
            source = ScreenSource.DEMO_SIMULATION,
            nodes = listOf(
                ScreenNode(text = "Email dean@cs.edu.eg or join https://meet.google.com/abc-defg-hij", center = listOf(10, 10)),
                ScreenNode(text = "Call +201001234567", center = listOf(10, 30), clickable = true)
            )
        )
        val entities = ScreenPortalHelper.extractStructuredOffline(snap)
        assertEquals(listOf("https://meet.google.com/abc-defg-hij"), entities.urls)
        assertEquals(listOf("dean@cs.edu.eg"), entities.emails)
        assertEquals(listOf("+201001234567"), entities.phones)
        assertEquals(1, entities.interactiveNodesCount)
    }

    @Test
    fun `hasStrongGrounding rejects unrelated query and preserves docTitle`() {
        val sampleMatch = RagMatch(
            chunkId = 1L,
            docId = 10L,
            content = "Project deadline is December 15 and budget is 45000 EGP",
            score = 0.35,
            docTitle = "Notes.txt"
        )
        assertEquals("Notes.txt", sampleMatch.docTitle)
        assertTrue(RagMath.hasStrongGrounding(listOf(sampleMatch), "What is the project deadline?"))
        val weakMatch = RagMatch(
            chunkId = 2L,
            docId = 10L,
            content = "Recipe for pasta with tomato sauce",
            score = 0.04,
            docTitle = "Cooking.txt"
        )
        assertTrue(!RagMath.hasStrongGrounding(listOf(weakMatch), "What is the server password?"))
    }

    @Test
    fun `screen portal demo snapshot, prices, and offline digest extract cleanly`() {
        val demo = ScreenPortalHelper.buildDemoSnapshot()
        val entities = ScreenPortalHelper.extractStructuredOffline(demo)
        assertEquals(listOf("https://meet.google.com/prv-gpt-demo"), entities.urls)
        assertEquals(listOf("support@privagpt.dev"), entities.emails)
        assertEquals(listOf("+201009876543"), entities.phones)
        assertTrue(entities.prices.any { it.contains("1,250 EGP") || it.contains("250 EGP") })
        assertTrue(entities.prices.any { it.contains("15%") })

        val digest = ScreenPortalHelper.formatOfflineDigest(demo)
        assertTrue(digest.contains("Instant Offline Screen Digest"))
        assertTrue(digest.contains("com.whatsapp.demo"))
        assertTrue(digest.contains("1,250 EGP"))
    }

    @org.junit.Test fun arabicStemEntersShortlistAndRawRankDoesNotOverruleReranker() {
        val tokens = RagMath.rankedFtsTokens(listOf("الضمان", "الإضافي"), listOf("الضمان", "الاضافي"))
        org.junit.Assert.assertTrue(tokens.containsAll(listOf("الضمان", "ضمان", "الإضافي", "اضافي")))
        val exactMinor = RagMatch(chunkId = 1, docId = 1, content = "الإضافي", score = 0.35,
            docTitle = "مواد", sourcePage = null, sourceParagraphIndex = null)
        val strong = exactMinor.copy(chunkId = 2, content = "ضمان الجهاز", score = 0.68)
        org.junit.Assert.assertEquals(listOf(strong, exactMinor),
            RagMath.orderMatches(listOf(exactMinor, strong), mapOf(1L to 13, 2L to 0), false))
    }
}
