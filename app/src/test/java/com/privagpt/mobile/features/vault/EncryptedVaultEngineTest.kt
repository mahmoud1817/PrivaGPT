package com.privagpt.mobile.features.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedVaultEngineTest {

    @Test
    fun `masks secrets generates strong passwords and serializes vault safely`() {
        assertEquals("sk-••••••999", EncryptedVaultEngine.maskSecret("sk-proj-abc123999"))
        assertEquals("••••••", EncryptedVaultEngine.maskSecret("1234"))

        val pass = EncryptedVaultEngine.generateStrongPassword(length = 20, includeSymbols = true)
        assertEquals(20, pass.length)
        assertTrue(pass.any { it.isUpperCase() })
        assertTrue(pass.any { it.isDigit() })
        assertTrue(pass.any { !it.isLetterOrDigit() })

        val entries = listOf(
            VaultEntry("1", "Groq Key", "gsk_secret", VaultCategory.API_KEY, 10L),
            VaultEntry("2", "Home Wi-Fi", "wifi_pass", VaultCategory.WIFI, 20L)
        )
        val decoded = EncryptedVaultEngine.decodeList(EncryptedVaultEngine.encodeList(entries))
        assertEquals(2, decoded.size)
        val filtered = EncryptedVaultEngine.filter(decoded, "groq", VaultCategory.API_KEY)
        assertEquals(1, filtered.size)
    }
}
