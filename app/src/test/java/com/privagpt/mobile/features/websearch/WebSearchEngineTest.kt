package com.privagpt.mobile.features.websearch

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebSearchEngineTest {

    @Before
    fun resetCache() {
        WebSearchEngine.clearCache()
    }

    @Test
    fun `detectPrimaryLanguageCode chooses ar for Arabic queries and en for Latin queries`() {
        assertEquals("ar", WebSearchEngine.detectPrimaryLanguageCode("الذكاء الاصطناعي في مصر"))
        assertEquals("en", WebSearchEngine.detectPrimaryLanguageCode("Kotlin coroutines Android"))
    }

    @Test
    fun `stripHtmlTags and parseWikipediaQueryJson clean snippets and build Wikipedia URLs`() {
        val sampleWiki = """
            {
              "query": {
                "search": [
                  {
                    "title": "Kotlin (programming language)",
                    "snippet": "<span class=\"searchmatch\">Kotlin</span> is a cross-platform &amp; concise language &quot;built for JVM&quot;."
                  }
                ]
              }
            }
        """.trimIndent()

        val hits = WebSearchEngine.parseWikipediaQueryJson(sampleWiki, "en")
        assertEquals(1, hits.size)
        assertEquals("Kotlin (programming language)", hits[0].title)
        assertEquals("en.wikipedia.org", hits[0].sourceDomain)
        assertEquals("https://en.wikipedia.org/wiki/Kotlin_(programming_language)", hits[0].url)
        assertEquals("Kotlin is a cross-platform & concise language \"built for JVM\".", hits[0].snippet)
    }

    @Test
    fun `parseDuckDuckGoInstantJson parses Abstract and nested RelatedTopics`() {
        val sampleDdg = """
            {
              "Heading": "Android",
              "AbstractText": "Android is a mobile operating system based on the Linux kernel.",
              "AbstractURL": "https://en.wikipedia.org/wiki/Android_(operating_system)",
              "AbstractSource": "Wikipedia",
              "RelatedTopics": [
                {
                  "Text": "Android Studio - Official IDE for Android development.",
                  "FirstURL": "https://duckduckgo.com/Android_Studio"
                },
                {
                  "Name": "Releases",
                  "Topics": [
                    {
                      "Text": "Android 16 - Latest mobile release.",
                      "FirstURL": "https://duckduckgo.com/Android_16"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val hits = WebSearchEngine.parseDuckDuckGoInstantJson(sampleDdg)
        assertEquals(3, hits.size)
        assertEquals("Android", hits[0].title)
        assertTrue(hits.any { it.title == "Android Studio" && it.sourceDomain == "duckduckgo.com" })
        assertTrue(hits.any { it.title == "Android 16" })
    }

    @Test
    fun `searchLive caches results and serves repeat queries in 0ms with fromCache true`() = runTest {
        var fetchCalls = 0
        val fetcher: suspend (String) -> List<WebSearchHit> = { q ->
            fetchCalls++
            listOf(WebSearchHit("Result for $q", "Snippet text", "https://example.com/$q", "example.com"))
        }

        val first = WebSearchEngine.searchLive("Kotlin", customFetcher = fetcher)
        assertFalse(first.fromCache)
        assertEquals(1, fetchCalls)
        assertEquals(1, first.hits.size)

        val second = WebSearchEngine.searchLive("  kotlin  ", customFetcher = fetcher)
        assertTrue(second.fromCache)
        assertEquals(0L, second.elapsedMs)
        assertEquals(1, fetchCalls) // Served strictly from cache
    }

    @Test
    fun `searchLive falls back gracefully when network returns empty hits`() = runTest {
        val res = WebSearchEngine.searchLive("OfflineTopic") { emptyList() }
        assertTrue(res.offlineFallbackUsed)
        assertEquals(1, res.hits.size)
        assertTrue(res.hits.first().url.contains("duckduckgo.com/?q=OfflineTopic"))
    }

    @Test
    fun `buildAiSynthesisPrompt and formatMarkdownReport include citations and metadata`() {
        val hits = listOf(
            WebSearchHit("AI Overview", "Fast local inference summary", "https://example.org/ai", "example.org")
        )
        val prompt = WebSearchEngine.buildAiSynthesisPrompt("What is local AI?", hits)
        assertTrue(prompt.contains("[1] AI Overview (example.org)"))
        assertTrue(prompt.contains("What is local AI?"))

        val md = WebSearchEngine.formatMarkdownReport(
            WebSearchResponse("Local AI", hits, fromCache = true, elapsedMs = 0L),
            aiAnswer = "Local AI runs directly on-device [1]."
        )
        assertTrue(md.contains("# Web Research — Local AI"))
        assertTrue(md.contains("0ms (Cached)"))
        assertTrue(md.contains("Local AI runs directly on-device [1]."))
        assertTrue(md.contains("[AI Overview](https://example.org/ai)"))
    }

    @Test
    fun `parseDuckDuckGoLiteHtml unwraps uddg organic links strips ads and decodes snippets`() {
        val sampleHtml = """
            <div class="result">
              <a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Far.wikipedia.org%2Fwiki%2FKotlin&amp;rut=abc">لغة <b>كوتلن</b> للبرمجة</a>
              <a class="result__snippet" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Far.wikipedia.org%2Fwiki%2FKotlin">لغة برمجة حديثة لتطبيقات أندرويد &amp; الويب.</a>
            </div>
            <div class="result">
              <a rel="nofollow" class="result__a" href="https://duckduckgo.com/y.js?ad_domain=ads.example">Sponsored Ad</a>
              <div class="result__snippet">Buy now</div>
            </div>
            <div class="result">
              <a rel="nofollow" class="result__a" href="https://developer.android.com/kotlin">Android Kotlin Guide</a>
              <div class="result__snippet">Build faster Android apps.</div>
            </div>
        """.trimIndent()

        val hits = WebSearchEngine.parseDuckDuckGoLiteHtml(sampleHtml)
        assertEquals(2, hits.size)
        assertEquals("https://ar.wikipedia.org/wiki/Kotlin", hits[0].url)
        assertEquals("لغة كوتلن للبرمجة", hits[0].title)
        assertTrue(hits[0].snippet.contains("أندرويد & الويب"))
        assertEquals("developer.android.com", hits[1].sourceDomain)
        assertFalse(hits.any { it.title.contains("Sponsored") })
    }
}
