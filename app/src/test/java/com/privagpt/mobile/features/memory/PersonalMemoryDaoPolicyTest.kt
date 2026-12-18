package com.privagpt.mobile.features.memory

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonalMemoryDaoPolicyTest {
    @Test fun capacityIsEnforcedButAnExistingFactCanStillBeEditedOrDeleted() = runBlocking {
        val dao = FakeMemoryDao()
        repeat(PersonalMemoryPolicy.MAX_FACTS) { index ->
            assertEquals(MemorySaveResult.SAVED, dao.saveFact(null, "Fact $index"))
        }
        assertEquals(MemorySaveResult.FULL, dao.saveFact(null, "Overflow"))
        assertEquals(MemorySaveResult.SAVED, dao.saveFact(1, "Edited"))
        assertEquals("Edited", dao.rows.getValue(1).text)
        assertEquals(1, dao.deleteFact(1))
        assertEquals(MemorySaveResult.MISSING, dao.saveFact(1, "Do not resurrect"))
        assertEquals(MemorySaveResult.INVALID, dao.saveFact(null, "  "))
        assertEquals(MemorySaveResult.SAVED, dao.saveFact(null, "New entry"))
    }

    private class FakeMemoryDao : PersonalMemoryDao() {
        val rows = mutableMapOf<Long, PersonalMemoryFact>()
        private var nextId = 1L
        override suspend fun latestChatFacts() = rows.values.sortedByDescending { it.id }.take(ChatMemoryPolicy.MAX_FACTS_PER_REQUEST)
        override fun observeFacts() = flowOf(rows.values.toList())
        override suspend fun countFacts() = rows.size
        override suspend fun insertFact(fact: PersonalMemoryFact): Long {
            val id = nextId++
            rows[id] = fact.copy(id = id)
            return id
        }
        override suspend fun updateFact(id: Long, text: String): Int {
            rows[id] = rows[id]?.copy(text = text) ?: return 0
            return 1
        }
        override suspend fun deleteFact(id: Long) = if (rows.remove(id) == null) 0 else 1
    }
}
