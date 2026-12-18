package com.privagpt.mobile.features.memory

object PersonalMemoryPolicy {
    const val MAX_FACTS = 100
    const val MAX_FACT_LENGTH = 280

    fun validText(raw: String): String? {
        val trimmed = raw.trim()
        return trimmed.takeIf { it.isNotBlank() && it.length <= MAX_FACT_LENGTH }
    }
}

enum class MemorySaveResult { SAVED, INVALID, MISSING, FULL }
