package com.privagpt.mobile.features.vault

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.privagpt.mobile.core.perception.ScreenNode
import com.privagpt.mobile.core.perception.ScreenSnapshot
import com.privagpt.mobile.core.perception.ScreenSource
import com.privagpt.mobile.features.assistanttrigger.ShortcutTargetAction
import com.privagpt.mobile.features.screentranslate.canUploadScreenTranslateImage
import com.privagpt.mobile.features.superhub.SuperToolActivity
import com.privagpt.mobile.features.superhub.SuperToolId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.GeneralSecurityException

class VaultAndTrampolineSecurityTest {

    @Test
    fun vaultFailureDoesNotDeleteExistingVaultOrFallbackToPlaintext() {
        val deletedPrefs = mutableListOf<String>()
        val openedPlainPrefs = mutableListOf<String>()
        val recordingContext = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun deleteSharedPreferences(name: String?): Boolean {
                deletedPrefs.add(name.orEmpty())
                return true
            }
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
                openedPlainPrefs.add(name.orEmpty())
                throw AssertionError("Plaintext fallback SharedPreferences must never be opened: $name")
            }
        }

        val result = tryOpenEncryptedVaultPrefs(recordingContext) {
            throw GeneralSecurityException("Simulated transient Android Keystore failure")
        }

        assertTrue(result.isFailure)
        assertTrue("Vault failure must never delete existing encrypted prefs", deletedPrefs.isEmpty())
        assertTrue("Vault failure must never open plaintext fallback prefs", openedPlainPrefs.isEmpty())
    }

    @Test
    fun superToolTrampolineRejectsUnauthenticatedShortcutAndVaultDeepLink() {
        val tempDir = Files.createTempDirectory("privagpt_auth_token_test").toFile()
        try {
            val token1 = SuperToolActivity.internalAuthTokenInDir(tempDir)
            val token2 = SuperToolActivity.internalAuthTokenInDir(tempDir)
            assertTrue(token1.length >= 32)
            assertEquals(token1, token2)
            assertTrue(SuperToolActivity.tokensMatch(token1, token2))
            assertFalse(SuperToolActivity.tokensMatch("forged-token", token1))
            assertFalse(SuperToolActivity.tokensMatch("", token1))

            // Unauthenticated external caller cannot dispatch shortcuts or open ENCRYPTED_VAULT
            assertNull(
                SuperToolActivity.resolveAuthorizedShortcut(
                    rawShortcut = ShortcutTargetAction.LIVE_SUBTITLES.name,
                    hasValidAuth = false
                )
            )
            assertNull(
                SuperToolActivity.resolveAuthorizedToolId(
                    rawToolId = SuperToolId.ENCRYPTED_VAULT.id,
                    hasValidAuth = false
                )
            )

            // Allowlisted static launcher shortcuts remain accessible without internal auth
            assertEquals(
                SuperToolId.SCAM_SHIELD,
                SuperToolActivity.resolveAuthorizedToolId(
                    rawToolId = SuperToolId.SCAM_SHIELD.id,
                    hasValidAuth = false
                )
            )
            assertEquals(
                SuperToolId.CIRCLE_TO_SEARCH,
                SuperToolActivity.resolveAuthorizedToolId(
                    rawToolId = SuperToolId.CIRCLE_TO_SEARCH.id,
                    hasValidAuth = false
                )
            )

            // Authenticated internal caller can open ENCRYPTED_VAULT and dispatch shortcuts
            assertEquals(
                SuperToolId.ENCRYPTED_VAULT,
                SuperToolActivity.resolveAuthorizedToolId(
                    rawToolId = SuperToolId.ENCRYPTED_VAULT.id,
                    hasValidAuth = true
                )
            )
            assertEquals(
                ShortcutTargetAction.LIVE_SUBTITLES,
                SuperToolActivity.resolveAuthorizedShortcut(
                    rawShortcut = ShortcutTargetAction.LIVE_SUBTITLES.name,
                    hasValidAuth = true
                )
            )
            assertNotEquals(SuperToolId.ENCRYPTED_VAULT, SuperToolId.CIRCLE_TO_SEARCH)
        } finally {
            File(tempDir, "internal_activity_token").delete()
            tempDir.delete()
        }
    }

    @Test
    fun screenTranslateCloudImageFailsClosedWhenAccessibilityNullOrRedacted() {
        assertFalse(canUploadScreenTranslateImage(a11yConnected = false, snap = null, userConfirmedUnverifiedScreen = false))
        assertTrue(canUploadScreenTranslateImage(a11yConnected = false, snap = null, userConfirmedUnverifiedScreen = true))

        val snapWithRedactions = ScreenSnapshot(
            pkg = "com.example.chat",
            ts = 1_000L,
            extractionMs = 4L,
            source = ScreenSource.ASSIST_STRUCTURE,
            nodes = listOf(ScreenNode(text = "[REDACTED_SENSITIVE]", center = listOf(10, 10))),
            redactedCount = 1,
            blockedApp = false
        )
        assertFalse(canUploadScreenTranslateImage(a11yConnected = true, snap = snapWithRedactions, userConfirmedUnverifiedScreen = true))

        val blockedSnap = snapWithRedactions.copy(redactedCount = 0, blockedApp = true)
        assertFalse(canUploadScreenTranslateImage(a11yConnected = true, snap = blockedSnap, userConfirmedUnverifiedScreen = true))

        val cleanSnap = snapWithRedactions.copy(redactedCount = 0, blockedApp = false)
        assertTrue(canUploadScreenTranslateImage(a11yConnected = true, snap = cleanSnap, userConfirmedUnverifiedScreen = false))
    }
}
