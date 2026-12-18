package com.privagpt.mobile.features.textcypher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCypherEngineTest {

    @Test
    fun `encrypts and authenticates UTF8 Arabic text with AES-256-GCM and encodes Morse and Hex`() {
        val secretMsg = "مرحباً! الرمز السري هو 9942 🔐"
        val cipher = TextCypherEngine.encryptAesGcm(secretMsg, "Passphrase!2026").getOrThrow()
        assertTrue(cipher.startsWith("PRIVA1:"))
        assertEquals(secretMsg, TextCypherEngine.decryptAesGcm(cipher, "Passphrase!2026").getOrThrow())
        assertTrue(TextCypherEngine.decryptAesGcm(cipher, "WrongPassword").isFailure)

        val morse = TextCypherEngine.toMorse("SOS 9")
        assertEquals("... --- ... / ----.", morse)
        assertEquals("SOS 9", TextCypherEngine.fromMorse(morse))

        val hex = TextCypherEngine.toHex("ABC")
        assertEquals("41 42 43", hex)
        assertEquals("ABC", TextCypherEngine.fromHex(hex).getOrThrow())
    }
}
