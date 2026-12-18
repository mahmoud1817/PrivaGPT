package com.privagpt.mobile.features.engine

import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import com.privagpt.mobile.ai.rag.HybridRagStore
import com.privagpt.mobile.data.db.PrivaDatabase

/** Exercises production retrieval over a fixed synthetic fixture; never touches personal files. */
internal suspend fun measureFixtureRetrieval(
    context: Context,
    perQueryTrials: Int,
    onTrial: (Int) -> Unit,
): List<BenchmarkSample> {
    val database = Room.inMemoryDatabaseBuilder(context.applicationContext, PrivaDatabase::class.java).build()
    return try {
        val store = HybridRagStore(database.ragDao())
        val queries = listOf("cedar harbor", "قاعة المعرفة", "pebble observatory")
        queries.forEachIndexed { index, phrase ->
            store.indexDocument(
                title = "Fixture ${index + 1}",
                sourceUri = "benchmark://fixture/hit/$index",
                content = "A synthetic benchmark paragraph includes $phrase. This is not personal data."
            )
        }
        repeat(45) {
            store.indexDocument(
                title = "Distractor $it",
                sourceUri = "benchmark://fixture/other/$it",
                content = "Synthetic distractor paragraph $it. Rainfall and frost change agricultural patterns."
            )
        }

        buildList {
            repeat(perQueryTrials) {
                queries.forEachIndexed { index, phrase ->
                    val searchStart = SystemClock.elapsedRealtimeNanos()
                    val results = store.searchDocumentPage(phrase, null)
                    val searchUs = (SystemClock.elapsedRealtimeNanos() - searchStart) / 1_000L
                    check(results.matches.any { it.content.contains(phrase) }) { "Fixture search lost the expected result." }
                    val retrievalStart = SystemClock.elapsedRealtimeNanos()
                    val candidates = store.query(phrase, topK = 3)
                    val retrievalUs = (SystemClock.elapsedRealtimeNanos() - retrievalStart) / 1_000L
                    check(candidates.any { it.content.contains(phrase) }) { "Fixture retrieval lost the expected result." }
                    add(BenchmarkSample(null, null, null, null, lexicalSearchUs = searchUs,
                        ragRetrievalUs = retrievalUs, fixtureQuery = index + 1))
                    onTrial(size)
                }
            }
        }
    } finally {
        database.close()
    }
}
