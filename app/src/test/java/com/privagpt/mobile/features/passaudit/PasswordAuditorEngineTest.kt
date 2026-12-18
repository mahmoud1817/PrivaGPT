package com.privagpt.mobile.features.passaudit

import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordAuditorEngineTest {

    @Test
    fun `detects weak dictionary sequence passwords vs strong generated passphrases`() {
        val weak = PasswordAuditorEngine.audit("password1234")
        assertTrue(weak.score0To100 < 40)
        assertTrue(weak.warningsAr.any { it.contains("شائعة") || it.contains("تسلسل") })

        val generated = PasswordAuditorEngine.generatePassphrase(wordCount = 5)
        val strong = PasswordAuditorEngine.audit(generated)
        assertTrue("Generated passphrase $generated should score strongly, got ${strong.score0To100}", strong.score0To100 >= 75)
        assertTrue(strong.entropyBits >= 60.0)
    }
}
