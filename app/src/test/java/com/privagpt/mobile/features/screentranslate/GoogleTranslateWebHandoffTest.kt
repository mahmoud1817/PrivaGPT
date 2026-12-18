package com.privagpt.mobile.features.screentranslate

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleTranslateWebHandoffTest {
    @Test
    fun approvedUnicodeTextAndLanguagePairRoundTripWithoutNewFields() {
        val text = "مرحبا + 你好\n日本語 # &sl=de 😀"
        val url = URI(googleTranslateWebUrl(text, "ar", "zh"))
        assertEquals("https", url.scheme)
        assertEquals("translate.google.com", url.host)
        assertEquals(mapOf("sl" to "ar", "tl" to "zh-CN", "text" to text, "op" to "translate"), query(url))
    }

    @Test
    fun unrecognizedCodesCannotInjectQueryParameters() {
        val url = URI(googleTranslateWebUrl("Hello", "&source=es", "https://example.invalid/"))
        assertEquals(mapOf("sl" to "auto", "tl" to "en", "text" to "Hello", "op" to "translate"), query(url))
    }

    private fun query(url: URI): Map<String, String> =
        url.rawQuery.split('&').associate { field ->
            val pair = field.split('=', limit = 2)
            pair[0] to URLDecoder.decode(pair[1], "UTF-8")
        }
}
