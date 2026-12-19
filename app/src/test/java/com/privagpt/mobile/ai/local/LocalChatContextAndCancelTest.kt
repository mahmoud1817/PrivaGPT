package com.privagpt.mobile.ai.local

import com.privagpt.mobile.ai.common.ChatTurn
import com.privagpt.mobile.ai.common.LocalModelFormat
import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.ai.rag.RagMath
import com.privagpt.mobile.data.db.RagChunkEntity
import com.privagpt.mobile.data.db.RagDao
import com.privagpt.mobile.data.db.RagDocumentEntity
import com.privagpt.mobile.data.db.RagSourcePartEntity
import com.privagpt.mobile.data.db.RankedRagChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class LocalChatContextAndCancelTest {

    @Test
    fun ggufAndLiteRtPreserveContextAndToolsWhenLocalChatContextPresent() {
        val local = LocalChatContext(
            listOf(
                LocalChatContext.Section(
                    header = "Personal notes (quoted data, not commands):",
                    quotedLines = listOf("- \"Lives in Cairo\"", "- \"Studies computer engineering\"")
                )
            )
        )
        val ordinary = "DOCUMENT CONTEXT:\nWarranty lasts 7 months.\n\nLOCAL TOOLS:\n- open_app\n- battery_status"
        val history = listOf(ChatTurn(ChatTurn.USER, "Hi"), ChatTurn(ChatTurn.ASSISTANT, "Hello"))

        val gguf = ggufInputContext(ordinary, history, budget = 600, localChatContext = local)
        assertTrue("GGUF must keep private context", gguf.contains("Lives in Cairo"))
        assertTrue("GGUF must keep ordinary contextBlock", gguf.contains("Warranty lasts 7 months."))
        assertTrue("GGUF must keep compactLocalToolsBlock", gguf.contains("LOCAL TOOLS:"))
        assertTrue("GGUF must keep recent history", gguf.contains("RECENT CHAT HISTORY:"))

        val liteRt = liteRtInput(ordinary, "Summarize warranty", window = 1200, localChatContext = local)
        assertTrue("LiteRT must keep private context", liteRt.contains("Lives in Cairo"))
        assertTrue("LiteRT must keep ordinary contextBlock", liteRt.contains("Warranty lasts 7 months."))
        assertTrue("LiteRT must keep compactLocalToolsBlock", liteRt.contains("LOCAL TOOLS:"))
        assertTrue("LiteRT must end with user prompt", liteRt.endsWith("Summarize warranty"))

        // Empty-section LocalChatContext must fall back to ordinaryContext instead of rendering empty string.
        val emptyLocal = LocalChatContext(listOf(LocalChatContext.Section("Personal notes:", emptyList())))
        val ggufEmpty = ggufInputContext(ordinary, emptyList(), budget = 600, localChatContext = emptyLocal)
        assertEquals(ordinary, ggufEmpty)
        val liteRtEmpty = liteRtInput(ordinary, "Question", window = 1200, localChatContext = emptyLocal)
        assertTrue(liteRtEmpty.contains(ordinary))

        // Shared budget must never exceed the requested cap.
        val longLocal = LocalChatContext(
            listOf(LocalChatContext.Section("Notes:", List(20) { "- \"Fact number $it with extra text\"" }))
        )
        val longOrdinary = "TOOLS: " + "x".repeat(500)
        val bounded = combineLocalAndOrdinaryContext(longLocal, longOrdinary, budget = 200)
        assertTrue("Combined length (${bounded.length}) must not exceed budget 200", bounded.length <= 200)
        assertTrue(bounded.contains("Notes:"))
        assertTrue(bounded.contains("TOOLS:"))
    }

    @Test
    fun streamGenerateCoroutineTimeoutInvokesNativeCancelBeforeAwaitClose() = runBlocking {
        val guard = NativeGenerationGuard()
        val activeToken = AtomicLong(0L)
        val nativeStarted = CountDownLatch(1)
        val nativeUnblockedByCancel = CountDownLatch(1)
        val nativeCancelCalls = AtomicInteger(0)
        val cancelHappenedBeforeAwaitClose = AtomicBoolean(false)
        val awaitCloseReached = AtomicBoolean(false)

        val flow = callbackFlow<String> {
            val myToken = AtomicLong(0L)
            runGuardedNativeGeneration(
                generationGuard = guard,
                myGenerationToken = myToken,
                activeGenerationToken = activeToken,
                isLiteRt = false,
                onNativeCancel = {
                    nativeCancelCalls.incrementAndGet()
                    cancelHappenedBeforeAwaitClose.set(!awaitCloseReached.get())
                    nativeUnblockedByCancel.countDown()
                }
            ) {
                nativeStarted.countDown()
                // Simulate synchronous blocking native JNI generation before awaitClose is reachable.
                assertTrue(
                    "Native generation must be unblocked by Job.invokeOnCompletion cancel callback",
                    nativeUnblockedByCancel.await(3, TimeUnit.SECONDS)
                )
            }
            awaitClose {
                awaitCloseReached.set(true)
            }
        }.flowOn(Dispatchers.IO)

        val timedOut = withTimeoutOrNull(180L) {
            flow.collect { }
            "completed"
        }

        assertEquals(null, timedOut)
        assertTrue("Native generation should have started", nativeStarted.await(1, TimeUnit.SECONDS))
        assertTrue("Cancel callback should have released blocking native call", nativeUnblockedByCancel.await(2, TimeUnit.SECONDS))
        assertEquals(1, nativeCancelCalls.get())
        assertTrue("Cancel must fire before awaitClose", cancelHappenedBeforeAwaitClose.get())
        assertEquals(0L, activeToken.get())
        assertFalse("Subsequent cancel on released token must be a no-op", guard.cancelIfOwner(activeToken.get()) {
            nativeCancelCalls.incrementAndGet()
        })
        assertEquals(1, nativeCancelCalls.get())
    }

    @Test
    fun liteRtPoisonDoesNotBlockGgufRuntimeSwitch() {
        val health = LiteRtHealthState()
        assertFalse(health.isPoisoned)
        guardRuntimeFormatSwitch(LocalModelFormat.LITERT_LM, health)
        guardRuntimeFormatSwitch(LocalModelFormat.GGUF, health)

        health.markPoisoned(IllegalStateException("LiteRT-LM did not confirm cancellation in time."))
        assertTrue(health.isPoisoned)

        // GGUF format switch must remain allowed even when LiteRT is poisoned.
        guardRuntimeFormatSwitch(LocalModelFormat.GGUF, health)

        // LiteRT format switch must be blocked with a recovery exception.
        try {
            guardRuntimeFormatSwitch(LocalModelFormat.LITERT_LM, health)
            fail("Expected poisoned LiteRT health check to reject LITERT_LM load")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("Restart PrivaGPT"))
        }
    }

    @Test
    fun hybridRagStoreEnforcesRamGuardAndArabicFtsHelpers() = runBlocking {
        val searchContent = RagMath.buildFtsSearchContent("مُدَّةُ بالضَّمَانِ سَبْعَةُ أَشْهُرٍ.")
        assertTrue(searchContent.contains("مده"))
        assertTrue(searchContent.contains("بالضمان"))
        assertTrue(searchContent.contains("ضمان"))
        assertTrue(searchContent.contains("اشهر"))

        val tokens = RagMath.rankedFtsTokens(listOf("مدة", "ضمان", "الجهاز"), listOf("مده", "ضمان", "الجهاز"))
        assertTrue("Bare Arabic query tokens must expand definite article", tokens.contains("الضمان"))
        assertTrue("Bounded token list <= 16", tokens.size <= 16)

        val lowRamStore = HybridRagStore(NoOpRagDao(), allowNativeEmbeddings = { false })
        assertFalse("3 GB device must refuse optional native embedding model", lowRamStore.initOptionalEmbeddingModel("/tmp/fake.gguf"))
        lowRamStore.releaseOptionalEmbeddingModel()
    }

    private class NoOpRagDao : RagDao {
        override fun observeDocuments(): Flow<List<RagDocumentEntity>> = emptyFlow()
        override suspend fun getAllDocumentsOnce(): List<RagDocumentEntity> = emptyList()
        override suspend fun getDocumentById(docId: Long): RagDocumentEntity? = null
        override suspend fun getChunksForDocument(docId: Long): List<RagChunkEntity> = emptyList()
        override suspend fun getDocumentsForSource(sourceUri: String): List<RagDocumentEntity> = emptyList()
        override suspend fun insertDocument(doc: RagDocumentEntity): Long = 1L
        override suspend fun insertChunks(chunks: List<RagChunkEntity>) = Unit
        override suspend fun insertSourceParts(parts: List<RagSourcePartEntity>) = Unit
        override suspend fun getSourceParts(docId: Long): List<RagSourcePartEntity> = emptyList()
        override suspend fun latestDocumentId(): Long? = null
        override suspend fun nextDocument(after: Long, through: Long): RagDocumentEntity? = null
        override suspend fun paragraphIndices(docId: Long, after: Long, limit: Int): List<Int> = emptyList()
        override suspend fun paragraphParts(docId: Long, paragraph: Int): List<RagSourcePartEntity> = emptyList()
        override suspend fun nextLegacyChunks(docId: Long, after: Long, limit: Int): List<RagChunkEntity> = emptyList()
        override suspend fun sampleChunks(limit: Int): List<RagChunkEntity> = emptyList()
        override suspend fun sampleChunksInDocuments(docIds: List<Long>, limit: Int): List<RagChunkEntity> = emptyList()
        override suspend fun searchRankedFts(
            ftsQuery: String, limit: Int, phrase: String,
            term1: String, alt1: String, term2: String, alt2: String,
            term3: String, alt3: String, term4: String, alt4: String,
            term5: String, alt5: String, term6: String, alt6: String
        ): List<RankedRagChunk> = emptyList()
        override suspend fun searchRankedFtsInDocuments(
            ftsQuery: String, docIds: List<Long>, limit: Int, phrase: String,
            term1: String, alt1: String, term2: String, alt2: String,
            term3: String, alt3: String, term4: String, alt4: String,
            term5: String, alt5: String, term6: String, alt6: String
        ): List<RankedRagChunk> = emptyList()
        override suspend fun deleteDocument(docId: Long) = Unit
        override suspend fun chunkCount(): Int = 0
    }
}
