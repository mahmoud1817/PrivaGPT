package com.privagpt.mobile.features.chat

import com.privagpt.mobile.features.websearch.WebSearchEngine
import com.privagpt.mobile.features.websearch.WebSearchHit
import com.privagpt.mobile.features.websearch.WebSearchResponse
import java.net.URI

/** Fetch and generation are separate: no synthetic browser fallback is evidence. */
internal sealed interface ChatWebEvidence {
    data object OfflinePolicy : ChatWebEvidence
    data object Unavailable : ChatWebEvidence
    data class Grounded(val prompt: String, val hits: List<WebSearchHit>) : ChatWebEvidence

    companion object {
        suspend fun prepare(
            query: String,
            networkBlocked: () -> Boolean,
            search: suspend (String) -> WebSearchResponse
        ): ChatWebEvidence {
            if (networkBlocked()) return OfflinePolicy
            val result = search(query)
            if (networkBlocked()) return OfflinePolicy
            if (result.offlineFallbackUsed) return Unavailable
            val sources = result.hits.filter { hit ->
                val uri = runCatching { URI(hit.url) }.getOrNull()
                uri != null && uri.scheme in setOf("http", "https") &&
                    !uri.host.isNullOrBlank() && uri.rawUserInfo == null
            }.take(6)
            if (sources.isEmpty()) return Unavailable
            return Grounded(WebSearchEngine.buildAiSynthesisPrompt(query, sources), sources)
        }
    }
}
