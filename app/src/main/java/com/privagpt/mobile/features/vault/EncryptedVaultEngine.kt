package com.privagpt.mobile.features.vault

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom

enum class VaultCategory(val labelAr: String, val labelEn: String, val emoji: String) {
    API_KEY("مفاتيح API", "API Keys", "🔑"),
    WIFI("كلمات سر Wi-Fi", "Wi-Fi Passwords", "📶"),
    RECOVERY("أكواد استرداد", "Recovery Codes", "🛡️"),
    SECRET_NOTE("ملاحظات خاصة", "Private Notes", "📝")
}

@Keep
@Serializable
data class VaultEntry(
    val id: String,
    val title: String,
    val secret: String,
    val category: VaultCategory,
    val updatedAtMs: Long
)

/**
 * Pure Kotlin vault model, masking utilities, JSON codec, and SecureRandom password generator.
 */
object EncryptedVaultEngine {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val random = SecureRandom()

    fun maskSecret(secret: String): String {
        val t = secret.trim()
        if (t.length <= 6) return "••••••"
        return "${t.take(3)}••••••${t.takeLast(3)}"
    }

    fun generateStrongPassword(length: Int = 18, includeSymbols: Boolean = true): String {
        val targetLen = length.coerceIn(8, 64)
        val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val lower = "abcdefghijkmnopqrstuvwxyz"
        val digits = "23456789"
        val symbols = "!@#%^&*-_+="
        val pool = upper + lower + digits + if (includeSymbols) symbols else ""

        val chars = mutableListOf(
            upper[random.nextInt(upper.length)],
            lower[random.nextInt(lower.length)],
            digits[random.nextInt(digits.length)]
        )
        if (includeSymbols) chars += symbols[random.nextInt(symbols.length)]
        while (chars.size < targetLen) {
            chars += pool[random.nextInt(pool.length)]
        }
        chars.shuffle(random)
        return chars.joinToString("")
    }

    fun filter(entries: List<VaultEntry>, query: String, category: VaultCategory?): List<VaultEntry> {
        val q = query.trim().lowercase()
        return entries.filter { entry ->
            val catOk = category == null || entry.category == category
            val qOk = q.isEmpty() || entry.title.lowercase().contains(q)
            catOk && qOk
        }.sortedByDescending { it.updatedAtMs }
    }

    fun encodeList(entries: List<VaultEntry>): String = json.encodeToString(entries)

    fun decodeList(raw: String?): List<VaultEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<VaultEntry>>(raw) }.getOrDefault(emptyList())
    }
}
