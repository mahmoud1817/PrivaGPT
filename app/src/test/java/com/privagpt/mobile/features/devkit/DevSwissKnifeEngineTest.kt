package com.privagpt.mobile.features.devkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class DevSwissKnifeEngineTest {

    @Test
    fun `formats JSON decodes JWT hashes SHA256 and tests regex cleanly`() {
        val pretty = DevSwissKnifeEngine.prettyJson("""{"a":1,"b":"ok"}""").getOrThrow()
        assertTrue(pretty.contains("\n"))
        assertEquals("""{"a":1,"b":"ok"}""", DevSwissKnifeEngine.minifyJson(pretty).getOrThrow())

        val header = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"alg":"HS256"}""".toByteArray())
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"mahmoud","exp":1700000000}""".toByteArray())
        val jwt = DevSwissKnifeEngine.decodeJwt("$header.$payload.sig").getOrThrow()
        assertTrue(jwt.headerPretty.contains("HS256"))
        assertTrue(jwt.payloadPretty.contains("mahmoud"))
        assertEquals("2023-11-14T22:13:20Z", jwt.expiresIso)

        val b64 = DevSwissKnifeEngine.encodeBase64("PrivaGPT")
        assertEquals("PrivaGPT", DevSwissKnifeEngine.decodeBase64(b64).getOrThrow())

        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", DevSwissKnifeEngine.hashHex("SHA-256", "hello"))
        assertEquals(listOf("2026", "4040"), DevSwissKnifeEngine.testRegex("""\b\d{4}\b""", "Year 2026 code 4040").getOrThrow())
    }
}
