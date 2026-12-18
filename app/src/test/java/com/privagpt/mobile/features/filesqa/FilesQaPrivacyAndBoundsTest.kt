package com.privagpt.mobile.features.filesqa

import com.privagpt.mobile.core.security.EndpointOriginPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilesQaPrivacyAndBoundsTest {

    @Test
    fun offlineModeDoesNotAutoPickUnselectedDiscoveredModel() {
        assertEquals("", resolveFilesQaLocalModelPath(roleModelPath = "", selectedLocalModelPath = ""))
        assertEquals(
            "/models/selected.gguf",
            resolveFilesQaLocalModelPath(roleModelPath = "", selectedLocalModelPath = "/models/selected.gguf")
        )
        assertEquals(
            "/models/files-role.gguf",
            resolveFilesQaLocalModelPath(roleModelPath = "/models/files-role.gguf", selectedLocalModelPath = "/models/selected.gguf")
        )
    }

    @Test
    fun onlineModeRequiresApprovedDestinationAndPinsOriginAndModel() {
        val baseUrl = "https://api.openai.com/v1"
        val origin = EndpointOriginPolicy.normalizeOrigin(baseUrl)

        val firewallDecision = FilesQaOnlinePolicy.evaluate(
            firewallBlocked = true,
            baseUrl = baseUrl,
            roleModel = "gpt-4o-mini",
            fallbackModel = "gpt-4o",
            approvedTarget = origin to "gpt-4o-mini",
            question = "summarize",
            selectedDocIds = setOf(1L)
        )
        assertEquals(FilesQaOnlineDecision.FirewallBlocked, firewallDecision)

        val unapproved = FilesQaOnlinePolicy.evaluate(
            firewallBlocked = false,
            baseUrl = baseUrl,
            roleModel = "gpt-4o-mini",
            fallbackModel = "gpt-4o",
            approvedTarget = null,
            question = "summarize",
            selectedDocIds = setOf(1L)
        )
        assertTrue(unapproved is FilesQaOnlineDecision.NeedsApproval)
        val target = (unapproved as FilesQaOnlineDecision.NeedsApproval).target
        assertEquals(origin, target.origin)
        assertEquals("gpt-4o-mini", target.model)

        // Changing model invalidates prior approval
        val modelChanged = FilesQaOnlinePolicy.evaluate(
            firewallBlocked = false,
            baseUrl = baseUrl,
            roleModel = "gpt-4.1-mini",
            fallbackModel = "gpt-4o",
            approvedTarget = origin to "gpt-4o-mini",
            question = "summarize",
            selectedDocIds = setOf(1L)
        )
        assertTrue(modelChanged is FilesQaOnlineDecision.NeedsApproval)

        // Matching (origin, model) approval returns pinned baseUrl and model
        val allowed = FilesQaOnlinePolicy.evaluate(
            firewallBlocked = false,
            baseUrl = baseUrl,
            roleModel = "gpt-4o-mini",
            fallbackModel = "gpt-4o",
            approvedTarget = origin to "gpt-4o-mini",
            question = "summarize",
            selectedDocIds = setOf(1L)
        )
        assertEquals(
            FilesQaOnlineDecision.Allowed(
                expectedCloudBaseUrl = baseUrl,
                expectedCloudModel = "gpt-4o-mini"
            ),
            allowed
        )
    }

    @Test
    fun documentPreviewTruncatesCleanlyAt48kChars() {
        val exact = "a".repeat(FilesQaController.MAX_PREVIEW_CHARS)
        assertEquals(exact, truncateDocumentPreview(exact, isArabic = false))

        val huge = "b".repeat(FilesQaController.MAX_PREVIEW_CHARS + 5_000)
        val truncatedEn = truncateDocumentPreview(huge, isArabic = false)
        assertTrue(truncatedEn.startsWith("b".repeat(FilesQaController.MAX_PREVIEW_CHARS) + "\n\n---\n"))
        assertTrue(truncatedEn.contains("48,000"))

        val truncatedAr = truncateDocumentPreview(huge, isArabic = true)
        assertTrue(truncatedAr.startsWith("b".repeat(FilesQaController.MAX_PREVIEW_CHARS) + "\n\n---\n"))
        assertTrue(truncatedAr.contains("٤٨٬٠٠٠"))
    }
}
