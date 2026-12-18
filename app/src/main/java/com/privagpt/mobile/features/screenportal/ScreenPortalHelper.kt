package com.privagpt.mobile.features.screenportal

import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource

data class ExtractedEntities(
    val urls: List<String>,
    val emails: List<String>,
    val phones: List<String>,
    val interactiveNodesCount: Int,
    val prices: List<String> = emptyList()
)

object ScreenPortalHelper {

    private val URL_REGEX = Regex("""https?://[^\s<>"')]+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val PHONE_REGEX = Regex("""(?:\+?\d[\d\s\-()]{7,16}\d)""")
    private val PRICE_REGEX = Regex(
        """(?:\$\s?(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?|(?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?\s?(?:EGP|USD|SAR|EUR|ج\.م|ريال|دولار|%))""",
        RegexOption.IGNORE_CASE
    )

    fun extractStructuredOffline(snapshot: ScreenSnapshot): ExtractedEntities {
        val textBlob = snapshot.toPlainReadableText()
        val urls = URL_REGEX.findAll(textBlob).map { it.value }.distinct().toList()
        val emails = EMAIL_REGEX.findAll(textBlob).map { it.value }.distinct().toList()
        val phones = PHONE_REGEX.findAll(textBlob)
            .map { it.value.trim() }
            .filter { it.count { c -> c.isDigit() } in 8..15 }
            .distinct()
            .toList()
        val prices = PRICE_REGEX.findAll(textBlob)
            .map { it.value.trim() }
            .distinct()
            .toList()
        val interactive = snapshot.nodes.count { it.clickable || it.editable || it.scrollable }
        return ExtractedEntities(urls, emails, phones, interactive, prices)
    }

    fun formatOfflineDigest(snapshot: ScreenSnapshot): String {
        val entities = extractStructuredOffline(snapshot)
        val lines = snapshot.nodes
            .mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .distinct()
            .take(5)
        return buildString {
            appendLine("⚡ Instant Offline Screen Digest (<5ms)")
            appendLine("App: ${snapshot.pkg} • Nodes: ${snapshot.nodes.size} (${entities.interactiveNodesCount} interactive)")
            if (lines.isNotEmpty()) {
                appendLine("\nVisible Text:")
                lines.forEach { appendLine("• $it") }
            }
            if (entities.urls.isNotEmpty()) appendLine("\nLinks: ${entities.urls.joinToString()}")
            if (entities.emails.isNotEmpty()) appendLine("Emails: ${entities.emails.joinToString()}")
            if (entities.phones.isNotEmpty()) appendLine("Phones: ${entities.phones.joinToString()}")
            if (entities.prices.isNotEmpty()) append("Prices/Rates: ${entities.prices.joinToString()}")
        }.trim()
    }

    fun buildDemoSnapshot(): ScreenSnapshot = ScreenSnapshot(
        pkg = "com.whatsapp.demo",
        title = "Project Sync & Invoice",
        ts = System.currentTimeMillis(),
        extractionMs = 2L,
        source = ScreenSource.DEMO_SIMULATION,
        nodes = listOf(
            ScreenNode(text = "Project Final Review Meeting", center = listOf(540, 260)),
            ScreenNode(text = "Join video call: https://meet.google.com/prv-gpt-demo", center = listOf(540, 420), clickable = true),
            ScreenNode(text = "Contact billing at support@privagpt.dev or +201009876543", center = listOf(540, 580)),
            ScreenNode(text = "Invoice total: 1,250 EGP (15% discount applied)", center = listOf(540, 720)),
            ScreenNode(text = "Confirm", center = listOf(820, 900), clickable = true)
        )
    )
}
