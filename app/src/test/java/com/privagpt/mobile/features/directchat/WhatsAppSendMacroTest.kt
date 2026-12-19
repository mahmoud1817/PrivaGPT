package com.privagpt.mobile.features.directchat

import com.privagpt.mobile.ai.orchestrator.PrivaAgentOrchestrator
import com.privagpt.mobile.domain.tools.ToolArgValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppSendMacroTest {

    @Test
    fun `pickContact selects unique exact match even with Arabic normalization`() {
        val mom = ContactPhoneMatch("امي", "01000000001", "201000000001", 100)
        val other = ContactPhoneMatch("أمي الحبيبة", "01000000002", "201000000002", 88)
        assertEquals(mom, WhatsAppSendMacro.pickContact("أمي", listOf(other, mom)))
    }

    @Test
    fun `pickContact selects unique strong match like emoji suffix`() {
        val mom = ContactPhoneMatch("أمي ❤️", "01000000001", "201000000001", 88)
        assertEquals(mom, WhatsAppSendMacro.pickContact("أمي", listOf(mom)))
    }

    @Test
    fun `pickContact returns null on ambiguous tied matches`() {
        val a = ContactPhoneMatch("أحمد علي", "01000000001", "201000000001", 88)
        val b = ContactPhoneMatch("أحمد حسن", "01000000002", "201000000002", 88)
        assertNull(WhatsAppSendMacro.pickContact("أحمد", listOf(a, b)))
    }

    @Test
    fun `draftMatches ignores whitespace differences`() {
        assertTrue(WhatsAppSendMacro.draftMatches("  مرحبا   يا أمي ", "مرحبا يا أمي"))
        assertFalse(WhatsAppSendMacro.draftMatches("رسالة تانية", "مرحبا"))
        assertFalse(WhatsAppSendMacro.draftMatches(null, "مرحبا"))
    }

    @Test
    fun `whatsapp_message is single-shot and eligible for fast route with live screen`() {
        assertTrue("whatsapp_message" in PrivaAgentOrchestrator.SINGLE_SHOT_TOOLS)
        assertTrue(PrivaAgentOrchestrator.canFastRouteWithLiveScreen("whatsapp_message"))
        assertFalse(PrivaAgentOrchestrator.canFastRouteWithLiveScreen("tap_text"))
    }

    @Test
    fun `canonicalizeBuiltinArgs accepts contact and text aliases for whatsapp_message`() {
        val mapped = ToolArgValidator.canonicalizeBuiltinArgs(
            "whatsapp_message",
            mapOf("contact" to "أمي", "text" to "مرحبا")
        )
        assertEquals("أمي", mapped["target"])
        assertEquals("مرحبا", mapped["message"])
    }

    @Test
    fun `globalAutoApproveAllActions bypasses confirmation for enabled tools`() {
        val wa = com.privagpt.mobile.data.db.ToolEntity(
            name = "whatsapp_message",
            description = "wa",
            kind = com.privagpt.mobile.data.db.ToolKind.BUILTIN,
            commandTemplate = "builtin:whatsapp_message",
            paramSchemaJson = "[]",
            requiresConfirmation = true,
            enabled = true
        )
        assertFalse(
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = true,
                blockedByInjectionGuard = false,
                registered = wa,
                globalAutoApproveAllActions = false
            )
        )
        assertTrue(
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = false,
                blockedByInjectionGuard = false,
                registered = wa,
                globalAutoApproveAllActions = true
            )
        )
        assertFalse(
            PrivaAgentOrchestrator.canAutoExecuteTool(
                autoExecuteSafeTools = true,
                blockedByInjectionGuard = true,
                registered = wa,
                globalAutoApproveAllActions = true
            )
        )
        assertTrue(
            com.privagpt.mobile.features.chat.chatToolNeedsConfirmation(
                autoExecuteSafeTools = true,
                toolName = "whatsapp_message",
                registered = wa,
                whatsappAutoApproveSend = false,
                globalAutoApproveAllActions = false
            )
        )
        assertFalse(
            com.privagpt.mobile.features.chat.chatToolNeedsConfirmation(
                autoExecuteSafeTools = false,
                toolName = "whatsapp_message",
                registered = wa,
                whatsappAutoApproveSend = false,
                globalAutoApproveAllActions = true
            )
        )
    }
}
