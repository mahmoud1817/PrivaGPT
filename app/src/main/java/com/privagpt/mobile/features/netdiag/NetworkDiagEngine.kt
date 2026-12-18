package com.privagpt.mobile.features.netdiag

import kotlin.math.abs

data class DiagTarget(
    val id: String,
    val labelAr: String,
    val host: String,
    val port: Int = 443
)

data class PingStats(
    val minMs: Long,
    val avgMs: Long,
    val maxMs: Long,
    val jitterMs: Long,
    val lossCount: Int,
    val gradeAr: String
)

data class TargetProbeResult(
    val target: DiagTarget,
    val dnsMs: Long?,
    val stats: PingStats,
    val resolvedIp: String = ""
)

/**
 * Pure Kotlin latency statistics & AI endpoint target extractor for Network Diagnostics.
 */
object NetworkDiagEngine {

    val DEFAULT_TARGETS = listOf(
        DiagTarget("cf_dns", "☁️ Cloudflare DNS", "1.1.1.1", 443),
        DiagTarget("google_dns", "🌐 Google DNS", "8.8.8.8", 443),
        DiagTarget("gemini", "✨ Gemini API", "generativelanguage.googleapis.com", 443),
        DiagTarget("openrouter", "🔀 OpenRouter AI", "openrouter.ai", 443),
        DiagTarget("openai", "🤖 OpenAI API", "api.openai.com", 443),
        DiagTarget("groq", "⚡ Groq Whisper API", "api.groq.com", 443)
    )

    fun extractHostAndPort(rawUrl: String): Pair<String, Int>? {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return null
        val isHttp = clean.startsWith("http://", ignoreCase = true)
        val noScheme = clean.substringAfter("://", clean)
        val authority = noScheme.substringBefore('/').substringBefore('?').trim()
        if (authority.isEmpty()) return null
        val host = authority.substringBefore(':').trim()
        val port = authority.substringAfter(':', "").toIntOrNull() ?: if (isHttp) 80 else 443
        return if (host.isNotBlank()) host to port else null
    }

    fun computeStats(samplesMs: List<Long?>): PingStats {
        val valid = samplesMs.filterNotNull().filter { it >= 0L }
        val loss = samplesMs.size - valid.size
        if (valid.isEmpty()) {
            return PingStats(0L, 0L, 0L, 0L, loss, "غير متصل ❌")
        }
        val min = valid.min()
        val max = valid.max()
        val avg = valid.sum() / valid.size
        val jitter = if (valid.size < 2) 0L else {
            var diffSum = 0L
            for (i in 1 until valid.size) diffSum += abs(valid[i] - valid[i - 1])
            diffSum / (valid.size - 1)
        }
        val grade = when {
            avg <= 90L && jitter <= 30L -> "ممتاز ⚡"
            avg <= 220L -> "جيد ✅"
            avg <= 450L -> "متوسط ⚠️"
            else -> "بطيء 🐢"
        }
        return PingStats(
            minMs = min,
            avgMs = avg,
            maxMs = max,
            jitterMs = jitter,
            lossCount = loss,
            gradeAr = grade
        )
    }
}
