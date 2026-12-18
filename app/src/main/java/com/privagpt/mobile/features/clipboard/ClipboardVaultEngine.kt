package com.privagpt.mobile.features.clipboard

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class ClipboardCategory(val labelAr: String, val emoji: String) {
    ALL("الكل", "📋"),
    LINK("روابط", "🔗"),
    OTP_CODE("أكواد/OTP", "🔑"),
    PHONE("أرقام", "📞"),
    EMAIL("إيميل", "✉️"),
    JSON_CODE("كود/JSON", "💻"),
    TEXT("نصوص", "📝")
}

@Keep
@Serializable
data class ClipboardVaultItem(
    val id: String,
    val text: String,
    val category: ClipboardCategory,
    val createdAtMs: Long,
    val pinned: Boolean = false
)

/**
 * Pure Kotlin semantic clipboard classifier, deduplicator, and JSON vault serializer.
 */
object ClipboardVaultEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val PHONE_REGEX = Regex("""^\+?[0-9\s\-()]{7,18}$""")
    private val OTP_REGEX = Regex("""^[A-Z0-9\-]{4,10}$""")

    fun classify(rawText: String): ClipboardCategory {
        val t = rawText.trim()
        return when {
            URL_REGEX.containsMatchIn(t) && t.lines().size == 1 -> ClipboardCategory.LINK
            EMAIL_REGEX.matches(t) -> ClipboardCategory.EMAIL
            t.length in 4..8 && t.all { it.isDigit() } -> ClipboardCategory.OTP_CODE
            OTP_REGEX.matches(t) && t.any { it.isDigit() } && !t.contains(" ") -> ClipboardCategory.OTP_CODE
            PHONE_REGEX.matches(t) && t.count { it.isDigit() } >= 7 -> ClipboardCategory.PHONE
            (t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]")) -> ClipboardCategory.JSON_CODE
            else -> ClipboardCategory.TEXT
        }
    }

    fun addOrPromote(
        existing: List<ClipboardVaultItem>,
        rawText: String,
        nowMs: Long,
        maxItems: Int = 60
    ): List<ClipboardVaultItem> {
        val clean = rawText.trim()
        if (clean.isEmpty()) return existing
        val previous = existing.firstOrNull { it.text == clean }
        val updatedItem = ClipboardVaultItem(
            id = previous?.id ?: "clip_${nowMs}_${clean.hashCode()}",
            text = clean,
            category = classify(clean),
            createdAtMs = nowMs,
            pinned = previous?.pinned ?: false
        )
        val merged = listOf(updatedItem) + existing.filterNot { it.text == clean }
        return sortAndTrim(merged, maxItems)
    }

    fun togglePin(items: List<ClipboardVaultItem>, id: String): List<ClipboardVaultItem> =
        sortAndTrim(items.map { if (it.id == id) it.copy(pinned = !it.pinned) else it })

    fun clearUnpinned(items: List<ClipboardVaultItem>): List<ClipboardVaultItem> =
        items.filter { it.pinned }

    fun filter(
        items: List<ClipboardVaultItem>,
        query: String,
        category: ClipboardCategory
    ): List<ClipboardVaultItem> {
        val q = query.trim().lowercase()
        return items.filter { item ->
            val catOk = category == ClipboardCategory.ALL || item.category == category
            val qOk = q.isEmpty() || item.text.lowercase().contains(q)
            catOk && qOk
        }
    }

    fun sortAndTrim(items: List<ClipboardVaultItem>, maxItems: Int = 60): List<ClipboardVaultItem> {
        val pinned = items.filter { it.pinned }.sortedByDescending { it.createdAtMs }
        val unpinned = items.filterNot { it.pinned }.sortedByDescending { it.createdAtMs }
        return (pinned + unpinned).take(maxItems.coerceAtLeast(10))
    }

    fun encodeList(items: List<ClipboardVaultItem>): String =
        json.encodeToString(items)

    fun decodeList(rawJson: String?): List<ClipboardVaultItem> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ClipboardVaultItem>>(rawJson) }
            .getOrDefault(emptyList())
    }
}
