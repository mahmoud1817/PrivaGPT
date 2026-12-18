package com.privagpt.mobile.core.perception

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class ScreenSource {
    ASSIST_STRUCTURE,
    SHIZUKU_UI_DUMP,
    DEMO_SIMULATION
}

/**
 * Token-minimized representation of a UI element on the active screen.
 */
@Serializable
data class ScreenNode(
    val id: String? = null,
    val cls: String? = null,
    val text: String? = null,
    val desc: String? = null,
    val center: List<Int>,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val isPassword: Boolean = false,
    val bounds: List<Int>? = null
)

@Serializable
data class ScreenSnapshot(
    val pkg: String,
    val title: String = "",
    val ts: Long,
    val extractionMs: Long,
    val source: ScreenSource,
    val nodes: List<ScreenNode>,
    val redactedCount: Int = 0,
    val blockedApp: Boolean = false,
    val screenshotPath: String? = null,
    val verifiedWindows: Boolean = false
) {
    fun toCompactJson(): String = COMPACT_JSON.encodeToString(this)

    /**
     * Ultra-compact line-based UI summary optimized for fast on-device LLM prefill and accurate coordinate tapping.
     */
    fun toCompactAgentPrompt(maxNodes: Int = 45): String = buildString {
        if (blockedApp) {
            append("[REDACTED_SENSITIVE_APP: $pkg]")
            return@buildString
        }
        appendLine("SCREEN app=$pkg title=${title.ifBlank { "-" }} (${nodes.size} nodes)")
        val filtered = nodes.filter {
            !it.text.isNullOrBlank() || !it.desc.isNullOrBlank() || it.editable || it.clickable
        }
        filtered.take(maxNodes).forEachIndexed { idx, n ->
            val label = listOfNotNull(
                n.text?.takeIf { it.isNotBlank() },
                n.desc?.takeIf { it.isNotBlank() && it != n.text }
            ).joinToString(" | ").take(96)
            val flags = buildList {
                if (n.clickable) add("tap")
                if (n.editable) add("edit")
                if (n.scrollable) add("scroll")
            }.joinToString(",")
            val c = if (n.center.size >= 2) "${n.center[0]},${n.center[1]}" else "0,0"
            append("[$idx] ${n.cls ?: "View"}")
            if (label.isNotBlank()) append(" \"$label\"")
            append(" @($c)")
            if (flags.isNotBlank()) append(" [$flags]")
            appendLine()
        }
    }.trim()

    fun toPlainReadableText(): String = buildString {
        if (blockedApp) {
            append("[REDACTED_SENSITIVE_APP: $pkg]")
            return@buildString
        }
        if (title.isNotBlank()) appendLine("Screen: $title ($pkg)")
        nodes.forEach { n ->
            val piece = listOfNotNull(
                n.text?.takeIf { it.isNotBlank() },
                n.desc?.takeIf { it.isNotBlank() && it != n.text }
            ).joinToString(" | ")
            if (piece.isNotBlank()) {
                appendLine(piece)
            }
        }
    }.trim()

    /**
     * Compact structural signature used to verify whether an agent UI action actually changed the screen.
     */
    fun structuralFingerprint(): String {
        if (blockedApp) return "BLOCKED:$pkg"
        val topLabels = nodes.take(20).joinToString("|") { n ->
            "${n.id.orEmpty()}:${n.text?.take(24).orEmpty()}:${n.desc?.take(16).orEmpty()}"
        }
        return "$pkg#$title#${nodes.size}#${topLabels.hashCode()}"
    }

    companion object {
        private val COMPACT_JSON = Json {
            encodeDefaults = false
            explicitNulls = false
            prettyPrint = false
        }

        fun fromJson(raw: String): ScreenSnapshot? = runCatching {
            COMPACT_JSON.decodeFromString<ScreenSnapshot>(raw)
        }.getOrNull()
    }
}
