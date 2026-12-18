package com.privagpt.mobile.features.apitester

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiHttpTesterEngineTest {

    @Test
    fun `parses multiline cURL commands rebuilds clean cURL and formats JSON body`() {
        val curl = """
            curl -X POST https://api.example.com/v1/items \
              -H "Authorization: Bearer tok_123" \
              -H "Content-Type: application/json" \
              -d '{"name":"PrivaGPT","count":2}'
        """.trimIndent()
        val parsed = ApiHttpTesterEngine.parseCurlCommand(curl)
        assertEquals("POST", parsed.method)
        assertEquals("https://api.example.com/v1/items", parsed.url)
        assertEquals("Bearer tok_123", parsed.headers["Authorization"])
        assertEquals("""{"name":"PrivaGPT","count":2}""", parsed.body)

        val rebuilt = ApiHttpTesterEngine.toCurlCommand(parsed.method, parsed.url, parsed.headers, parsed.body)
        assertTrue(rebuilt.contains("-X POST"))
        assertTrue(ApiHttpTesterEngine.prettyBodyIfJson(parsed.body).contains("\n"))
    }
}
