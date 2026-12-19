package com.privagpt.mobile.features.websearch

import com.privagpt.mobile.core.privacy.PrivacyFirewall
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

data class WebSearchHit(
    val title: String,
    val snippet: String,
    val url: String,
    val sourceDomain: String
)

data class WebSearchResponse(
    val query: String,
    val hits: List<WebSearchHit>,
    val fromCache: Boolean,
    val elapsedMs: Long,
    val offlineFallbackUsed: Boolean = false
)

/**
 * Lightning Live Web Search Engine:
 * - Parallel non-blocking Wikipedia + DuckDuckGo Instant Answer retrieval (4s/6s timeouts)
 * - In-memory thread-safe LRU cache (32 queries) delivering 0ms instant repeats
 * - Pure Kotlin JSON/HTML parsers & cited AI prompt builder
 */
object WebSearchEngine {

    private const val MAX_CACHE_ENTRIES = 32
    private const val USER_AGENT = "PrivaGPT-Mobile/2.0 (Android; On-Device Assistant)"

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val COLLAPSE_WS_REGEX = Regex("""\s+""")
    private val DDG_ANCHOR_CLASS_FIRST = Regex("""(?is)<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""")
    private val DDG_ANCHOR_HREF_FIRST = Regex("""(?is)<a[^>]*href="([^"]+)"[^>]*class="[^"]*result__a[^"]*"[^>]*>(.*?)</a>""")
    private val DDG_SNIPPET_REGEX = Regex("""(?is)class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</(?:a|div|span)>""")
    private val JSON_PARSER = Json { ignoreUnknownKeys = true }

    private val SPAM_CLONE_DOMAINS = setOf(
        "calendardate.com",
        "todaydateandtime.com",
        "todaytimeanddate.com",
        "todaysdatenow.com",
        "whatisthedatetoday.com",
        "datedaytoday.com",
        "todays-date.net",
        "currentdate.org"
    )

    private val AUTHORITATIVE_DOMAIN_SUFFIXES = listOf(
        "wikipedia.org",
        ".gov",
        ".edu",
        ".ac.uk",
        "reuters.com",
        "bbc.com",
        "bbc.co.uk",
        "aljazeera.net",
        "aljazeera.com",
        "apnews.com",
        "developer.android.com",
        "kotlinlang.org",
        "github.com",
        "timeanddate.com",
        "who.int",
        "un.org"
    )

    private val cacheLock = Any()
    private val lruCache = object : LinkedHashMap<String, List<WebSearchHit>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<WebSearchHit>>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    private val httpClient: OkHttpClient by lazy {
        PrivacyFirewall.buildClient("web_search", OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS))
    }

    fun detectPrimaryLanguageCode(query: String): String =
        if (query.any { it in '\u0600'..'\u06FF' }) "ar" else "en"

    fun stripHtmlTags(raw: String): String {
        val noTags = HTML_TAG_REGEX.replace(raw, " ")
        val decoded = noTags
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
        return COLLAPSE_WS_REGEX.replace(decoded, " ").trim()
    }

    fun parseWikipediaQueryJson(jsonText: String, langCode: String): List<WebSearchHit> {
        if (jsonText.isBlank()) return emptyList()
        return runCatching {
            val root = JSON_PARSER.parseToJsonElement(jsonText).jsonObject
            val arr = root["query"]?.jsonObject?.get("search")?.jsonArray ?: return emptyList()
            arr.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isEmpty()) return@mapNotNull null
                val snippet = stripHtmlTags(obj["snippet"]?.jsonPrimitive?.contentOrNull.orEmpty())
                val slug = urlEncode(title.replace(" ", "_"))
                    .replace("%28", "(")
                    .replace("%29", ")")
                WebSearchHit(
                    title = title,
                    snippet = snippet.ifBlank { "Wikipedia article about $title" },
                    url = "https://$langCode.wikipedia.org/wiki/$slug",
                    sourceDomain = "$langCode.wikipedia.org"
                )
            }
        }.getOrDefault(emptyList())
    }

    fun parseDuckDuckGoInstantJson(jsonText: String): List<WebSearchHit> {
        if (jsonText.isBlank()) return emptyList()
        return runCatching {
            val root = JSON_PARSER.parseToJsonElement(jsonText).jsonObject
            val results = mutableListOf<WebSearchHit>()

            val abstractText = stripHtmlTags(root["AbstractText"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val abstractUrl = root["AbstractURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val heading = root["Heading"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val source = root["AbstractSource"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (abstractText.isNotEmpty() && abstractUrl.isNotEmpty()) {
                results.add(
                    WebSearchHit(
                        title = heading.ifBlank { source.ifBlank { extractDomain(abstractUrl) } },
                        snippet = abstractText,
                        url = abstractUrl,
                        sourceDomain = extractDomain(abstractUrl)
                    )
                )
            }

            val related = root["RelatedTopics"]?.jsonArray
            if (related != null) {
                collectDuckDuckGoTopics(related, results, maxHits = 4)
            }
            results.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    /**
     * Parses organic web search results from DuckDuckGo HTML Lite (`html.duckduckgo.com/html/`),
     * unwrapping `uddg=` redirect targets and skipping ad links so real-world web queries return live pages.
     */
    fun parseDuckDuckGoLiteHtml(html: String): List<WebSearchHit> {
        if (html.isBlank()) return emptyList()
        val rawAnchors = DDG_ANCHOR_CLASS_FIRST.findAll(html).toList().ifEmpty {
            DDG_ANCHOR_HREF_FIRST.findAll(html).toList()
        }
        if (rawAnchors.isEmpty()) return emptyList()

        val hits = mutableListOf<WebSearchHit>()
        for (i in rawAnchors.indices) {
            if (hits.size >= 6) break
            val match = rawAnchors[i]
            val decodedHref = match.groupValues[1].replace("&amp;", "&").trim()
            val resolvedUrl = resolveDdgTargetUrl(decodedHref) ?: continue
            val title = stripHtmlTags(match.groupValues[2])
            if (title.isBlank()) continue

            val blockStart = match.range.last + 1
            val blockEnd = rawAnchors.getOrNull(i + 1)?.range?.first ?: minOf(html.length, blockStart + 1800)
            val blockSlice = if (blockEnd > blockStart) html.substring(blockStart, blockEnd) else ""
            val snippet = DDG_SNIPPET_REGEX.find(blockSlice)?.groupValues?.getOrNull(1)
                ?.let { stripHtmlTags(it) }
                .orEmpty()
                .ifBlank { "Web search result from ${extractDomain(resolvedUrl)}" }

            hits.add(
                WebSearchHit(
                    title = title,
                    snippet = snippet,
                    url = resolvedUrl,
                    sourceDomain = extractDomain(resolvedUrl)
                )
            )
        }
        return hits.distinctBy { it.url.trimEnd('/') }
    }

    private fun resolveDdgTargetUrl(rawHref: String): String? {
        if (rawHref.isBlank()) return null
        if (rawHref.contains("/y.js") || rawHref.contains("ad_domain=")) return null
        val uddgMatch = Regex("""[?&]uddg=([^&]+)""").find(rawHref)
        val unboxed = if (uddgMatch != null) {
            runCatching { URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8") }.getOrDefault("")
        } else {
            rawHref
        }
        val fixed = if (unboxed.startsWith("//")) "https:$unboxed" else unboxed
        if (!fixed.startsWith("http://") && !fixed.startsWith("https://")) return null
        if (fixed.contains("duckduckgo.com/y.js")) return null
        return fixed
    }

    private fun collectDuckDuckGoTopics(
        arr: JsonArray,
        out: MutableList<WebSearchHit>,
        maxHits: Int
    ) {
        for (item in arr) {
            if (out.size >= maxHits) break
            val obj = item as? JsonObject ?: continue
            val nestedTopics = obj["Topics"] as? JsonArray
            if (nestedTopics != null) {
                collectDuckDuckGoTopics(nestedTopics, out, maxHits)
                continue
            }
            val url = obj["FirstURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val text = stripHtmlTags(obj["Text"]?.jsonPrimitive?.contentOrNull.orEmpty())
            if (url.isNotEmpty() && text.isNotEmpty()) {
                val title = text.substringBefore(" - ").trim().take(72).ifBlank { extractDomain(url) }
                out.add(
                    WebSearchHit(
                        title = title,
                        snippet = text,
                        url = url,
                        sourceDomain = extractDomain(url)
                    )
                )
            }
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            lruCache.clear()
        }
    }

    suspend fun searchLive(
        rawQuery: String,
        customFetcher: (suspend (String) -> List<WebSearchHit>)? = null
    ): WebSearchResponse {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) {
            return WebSearchResponse(query = "", hits = emptyList(), fromCache = false, elapsedMs = 0L)
        }

        val cacheKey = clean.lowercase(Locale.ROOT)
        synchronized(cacheLock) {
            lruCache[cacheKey]
        }?.let { cached ->
            return WebSearchResponse(
                query = clean,
                hits = cached,
                fromCache = true,
                elapsedMs = 0L,
                offlineFallbackUsed = false
            )
        }

        val startNs = System.nanoTime()
        val fetched = if (customFetcher != null) {
            runCatching { customFetcher(clean) }.getOrDefault(emptyList())
        } else {
            fetchLiveParallel(clean)
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

        if (fetched.isNotEmpty()) {
            synchronized(cacheLock) {
                lruCache[cacheKey] = fetched
            }
            return WebSearchResponse(
                query = clean,
                hits = fetched,
                fromCache = false,
                elapsedMs = elapsedMs,
                offlineFallbackUsed = false
            )
        }

        val encoded = urlEncode(clean)
        val fallbackHit = WebSearchHit(
            title = "Search Web in Browser: $clean",
            snippet = "No live API snippets available (offline or no instant match). Tap Open to launch browser search.",
            url = "https://duckduckgo.com/?q=$encoded",
            sourceDomain = "duckduckgo.com"
        )
        return WebSearchResponse(
            query = clean,
            hits = listOf(fallbackHit),
            fromCache = false,
            elapsedMs = elapsedMs,
            offlineFallbackUsed = true
        )
    }

    private suspend fun fetchLiveParallel(query: String): List<WebSearchHit> = withContext(Dispatchers.IO) {
        val primaryLang = detectPrimaryLanguageCode(query)
        val encoded = urlEncode(query)

        coroutineScope {
            val wikiPrimaryDeferred = async {
                val url = "https://$primaryLang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=5&utf8=1&format=json"
                parseWikipediaQueryJson(fetchUrlText(url), primaryLang)
            }
            val wikiEnglishDeferred = if (primaryLang != "en") {
                async {
                    val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=3&utf8=1&format=json"
                    parseWikipediaQueryJson(fetchUrlText(url), "en")
                }
            } else {
                null
            }
            val ddgDeferred = async {
                val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
                parseDuckDuckGoInstantJson(fetchUrlText(url))
            }
            val ddgHtmlDeferred = async {
                val url = "https://html.duckduckgo.com/html/?q=$encoded"
                parseDuckDuckGoLiteHtml(fetchHtmlText(url))
            }

            val merged = mutableListOf<WebSearchHit>()
            merged.addAll(ddgDeferred.await())
            merged.addAll(ddgHtmlDeferred.await())
            merged.addAll(wikiPrimaryDeferred.await())
            if (wikiEnglishDeferred != null) {
                merged.addAll(wikiEnglishDeferred.await())
            }
            rankAndFilterHits(merged).take(6)
        }
    }

    internal fun rankAndFilterHits(rawHits: List<WebSearchHit>): List<WebSearchHit> {
        if (rawHits.isEmpty()) return emptyList()
        val nonSpam = rawHits.filterNot { hit ->
            val dom = hit.sourceDomain.lowercase(Locale.ROOT).removePrefix("www.")
            dom in SPAM_CLONE_DOMAINS || SPAM_CLONE_DOMAINS.any { dom.endsWith(".$it") }
        }
        val pool = nonSpam.ifEmpty { rawHits }
        val hasSubstantiveSnippets = pool.any { !it.snippet.startsWith("Web search result from ") && it.snippet.length >= 24 }
        val cleaned = if (hasSubstantiveSnippets) {
            pool.filterNot { it.snippet.startsWith("Web search result from ") }
        } else pool

        val scored = cleaned
            .distinctBy { it.url.trimEnd('/') }
            .sortedByDescending { scoreHitQuality(it) }

        val domainCounts = mutableMapOf<String, Int>()
        val diversified = mutableListOf<WebSearchHit>()
        for (hit in scored) {
            val dom = hit.sourceDomain.lowercase(Locale.ROOT).removePrefix("www.")
            val maxPerDomain = if (dom.endsWith("wikipedia.org")) 2 else 1
            val current = domainCounts.getOrDefault(dom, 0)
            if (current < maxPerDomain) {
                domainCounts[dom] = current + 1
                diversified.add(hit)
            }
        }
        return diversified.ifEmpty { scored }
    }

    private fun scoreHitQuality(hit: WebSearchHit): Int {
        val dom = hit.sourceDomain.lowercase(Locale.ROOT).removePrefix("www.")
        var score = 0
        if (AUTHORITATIVE_DOMAIN_SUFFIXES.any { dom == it || dom.endsWith(it) }) score += 40
        if (hit.url.startsWith("https://")) score += 5
        if (!hit.snippet.startsWith("Web search result from ")) score += 15
        if (hit.snippet.length >= 60) score += 10
        if (hit.snippet.any { it.isDigit() }) score += 4
        return score
    }

    private fun fetchUrlText(url: String): String = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
        }
    }.getOrDefault("")

    private fun fetchHtmlText(url: String): String = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "ar,en-US;q=0.9,en;q=0.8")
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
        }
    }.getOrDefault("")

    fun buildAiSynthesisPrompt(
        query: String,
        hits: List<WebSearchHit>,
        referenceDate: LocalDate = LocalDate.now()
    ): String {
        val filteredHits = rankAndFilterHits(hits).take(6)
        val effectiveHits = filteredHits.ifEmpty { hits.take(6) }
        val contextLines = effectiveHits.mapIndexed { idx, hit ->
            "[${idx + 1}] ${hit.title} (${hit.sourceDomain}): ${hit.snippet}"
        }.joinToString("\n")
        val dayEn = referenceDate.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return buildString {
            appendLine("Answer the user query accurately and concisely using the verified reference date and live web sources below.")
            appendLine("Rules:")
            appendLine("1. Match the user's query language.")
            appendLine("2. State every fact, date, name, or number explicitly in words/digits FIRST, then place inline citations like [1] after the statement.")
            appendLine("3. NEVER write '[1]' as a placeholder in place of an actual value (for example, NEVER write 'The date today is [1].' — always state the actual date explicitly).")
            appendLine("4. Verified current local calendar date: $referenceDate ($dayEn).")
            appendLine()
            appendLine("Query: $query")
            appendLine()
            append("Sources:\n$contextLines")
        }
    }

    fun formatMarkdownReport(response: WebSearchResponse, aiAnswer: String?): String = buildString {
        appendLine("# Web Research — ${response.query}")
        appendLine()
        appendLine("- Latency: ${response.elapsedMs}ms${if (response.fromCache) " (Cached)" else ""}")
        appendLine("- Sources: ${response.hits.size}")
        if (!aiAnswer.isNullOrBlank()) {
            appendLine()
            appendLine("## ✨ AI Summary")
            appendLine(aiAnswer.trim())
        }
        appendLine()
        appendLine("## 🔎 Retrieved Sources")
        response.hits.forEachIndexed { idx, hit ->
            appendLine("${idx + 1}. **[${hit.title}](${hit.url})** (${hit.sourceDomain})")
            appendLine("   ${hit.snippet}")
        }
    }.trim()

    private fun extractDomain(url: String): String = runCatching {
        URI(url).host?.removePrefix("www.") ?: "web"
    }.getOrDefault("web")

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
