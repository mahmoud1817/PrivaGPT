package com.privagpt.mobile.features.chat

import com.privagpt.mobile.ai.common.ToolCallParser
import com.privagpt.mobile.ai.common.ToolCallRequest
import com.privagpt.mobile.domain.tools.ToolArgValidator
import org.junit.Assert.*
import org.junit.Test

class ChatUserHandoffTest {
    @Test fun telegramPreservesPayloadAndNeverAcceptsSchedule() {
        assertEquals("hey", ChatUserHandoff.telegramSavedDraft("open telegram and send \"hey\" in saved messages"))
        assertNull(ChatUserHandoff.telegramSavedDraft("open telegram and send \"hey\" in saved messages after 2 minutes"))
        assertNull(ChatUserHandoff.telegramSavedDraft("open telegram and send \"hey\" to a different user"))
    }

    @Test fun whatsappKeepsOriginalRecipientRatherThanTransliterating() {
        assertEquals("أمي" to "hey", ChatUserHandoff.whatsappDraft("open whatsapp and send \"hey\" to أمي"))
        assertNull(ChatUserHandoff.whatsappDraft("open whatsapp and send \"hey\" to أمي after 2 minutes"))
    }

    @Test fun launchAliasIsNarrowAndConflictingTargetsFailClosed() {
        assertEquals(mapOf("packageName" to "gemini"), ToolArgValidator.canonicalizeBuiltinArgs("launch_app", mapOf("package_name" to "gemini")))
        assertFalse(ToolArgValidator.canonicalizeBuiltinArgs("launch_app", mapOf("packageName" to "wrong", "package_name" to "gemini")).containsKey("packageName"))
        assertEquals(mapOf("package_name" to "gemini"), ToolArgValidator.canonicalizeBuiltinArgs("unknown", mapOf("package_name" to "gemini")))
    }

    @Test fun executableJsonIsRemovedButOrdinaryJsonIsKept() {
        val text = "Opening.\n\n\u0060\u0060\u0060json\n{\"tool\":\"launch_app\",\"args\":{\"packageName\":\"gemini\"}}\n\u0060\u0060\u0060\n\n{\"sample\":true}"
        val visible = ToolCallParser.removeToolJsonFromReply(text, listOf(ToolCallRequest("launch_app")))
        assertTrue(visible.startsWith("Opening."))
        assertTrue(visible.contains("{\"sample\":true}"))
        assertFalse(visible.contains("launch_app"))
    }
}
